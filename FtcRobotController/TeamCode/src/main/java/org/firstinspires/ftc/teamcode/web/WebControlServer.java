package org.firstinspires.ftc.teamcode.web;

import android.content.Context;

import com.qualcomm.ftccommon.FtcEventLoop;
import com.qualcomm.ftccommon.configuration.RobotConfigFile;
import com.qualcomm.ftccommon.configuration.RobotConfigFileManager;
import com.qualcomm.robotcore.eventloop.opmode.OpMode;
import com.qualcomm.robotcore.eventloop.opmode.OpModeManagerImpl;
import com.qualcomm.robotcore.util.RobotLog;

import org.firstinspires.ftc.ftccommon.external.OnCreateEventLoop;
import org.firstinspires.ftc.robotcore.internal.opmode.OpModeMeta;
import org.firstinspires.ftc.robotcore.internal.opmode.RegisteredOpModes;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Gamepad ve Driver Station olmadan, bilgisayarın tarayıcısından robotu kullanmak için
 * küçük bir web sunucusu. Robot uygulaması açılınca kendiliğinden başlar.
 *
 *   Adres: http://192.168.43.1:8090   (bilgisayar Control Hub Wi-Fi'ına bağlıyken)
 *
 * Sayfadan OpMode seçip INIT / START / STOP yapılır; "Klavye Surus" OpMode'u çalışırken
 * klavye tuşları robotu sürer.
 *
 * GÜVENLİK: Sayfa 300 ms boyunca komut göndermezse (sekme kapandı, Wi-Fi koptu, bilgisayar
 * dondu) robot kendiliğinden durur.
 *
 * YARIŞMADA: Maçlarda robot Driver Station + gamepad ile kullanılmalı. Turnuvaya giderken
 * ENABLED'ı false yap.
 */
public final class WebControlServer {

    public static final boolean ENABLED = true;
    public static final int PORT = 8090;
    /** Bu kadar süre komut gelmezse sürüş komutu sıfırlanır. */
    public static final long COMMAND_TIMEOUT_MS = 300;

    private static volatile OpModeManagerImpl opModeManager;
    private static volatile boolean running = false;

    // Tarayıcıdan gelen son sürüş komutu
    private static volatile double cmdForward, cmdStrafe, cmdTurn;
    private static volatile boolean cmdFast, cmdSlow, cmdFieldCentric = true, cmdResetHeading;
    private static volatile long lastCommandTime = 0;

    // OpMode'un tarayıcıya gösterdiği satırlar
    private static volatile String status = "";

    private WebControlServer() {
    }

    /** Robot uygulamasının olay döngüsü oluşturulunca SDK bu metodu çağırır. */
    @OnCreateEventLoop
    public static void start(Context context, FtcEventLoop eventLoop) {
        opModeManager = eventLoop.getOpModeManager();
        if (!ENABLED || running) {
            return;
        }
        running = true;
        Thread thread = new Thread(WebControlServer::serve, "WebControlServer");
        thread.setDaemon(true);
        thread.start();
    }

    // ------------------------------------------------------------------
    // OpMode'un kullandığı arayüz
    // ------------------------------------------------------------------

    /** Komut taze mi? Değilse sürüş sıfır kabul edilmeli. */
    public static boolean isCommandFresh() {
        return System.currentTimeMillis() - lastCommandTime < COMMAND_TIMEOUT_MS;
    }

    public static double forward() {
        return isCommandFresh() ? cmdForward : 0;
    }

    public static double strafe() {
        return isCommandFresh() ? cmdStrafe : 0;
    }

    public static double turn() {
        return isCommandFresh() ? cmdTurn : 0;
    }

    public static boolean fast() {
        return isCommandFresh() && cmdFast;
    }

    public static boolean slow() {
        return isCommandFresh() && cmdSlow;
    }

    public static boolean fieldCentric() {
        return cmdFieldCentric;
    }

    /** Açı sıfırlama isteği bir kez okunur, sonra silinir. */
    public static boolean consumeResetHeading() {
        boolean value = cmdResetHeading;
        cmdResetHeading = false;
        return value;
    }

    /** OpMode her döngüde tarayıcıda görünecek metni buraya yazar. */
    public static void setStatus(String text) {
        status = text;
    }

    // ------------------------------------------------------------------
    // HTTP sunucusu
    // ------------------------------------------------------------------

    private static void serve() {
        while (true) {
            try (ServerSocket server = new ServerSocket(PORT)) {
                RobotLog.ii("WebControlServer", "http://192.168.43.1:%d adresinde calisiyor", PORT);
                while (true) {
                    Socket socket = server.accept();
                    Thread t = new Thread(() -> handle(socket), "WebControlClient");
                    t.setDaemon(true);
                    t.start();
                }
            } catch (IOException e) {
                RobotLog.ee("WebControlServer", e, "Sunucu hatasi, 2 sn sonra yeniden denenecek");
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    private static void handle(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(2000);
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String requestLine = in.readLine();
            if (requestLine == null) {
                return;
            }
            // Başlıkları atla
            String line;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                // yoksay
            }

            String[] parts = requestLine.split(" ");
            String target = parts.length > 1 ? parts[1] : "/";
            String path = target;
            Map<String, String> query = new HashMap<>();
            int q = target.indexOf('?');
            if (q >= 0) {
                path = target.substring(0, q);
                for (String pair : target.substring(q + 1).split("&")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) {
                        query.put(URLDecoder.decode(pair.substring(0, eq), "UTF-8"),
                                URLDecoder.decode(pair.substring(eq + 1), "UTF-8"));
                    }
                }
            }

            switch (path) {
                case "/":
                    send(s, "text/html; charset=utf-8", WebControlPage.HTML);
                    break;
                case "/drive":
                    handleDrive(query);
                    send(s, "application/json; charset=utf-8", stateJson());
                    break;
                case "/opmode":
                    String error = handleOpMode(query);
                    send(s, "application/json; charset=utf-8",
                            error == null ? stateJson() : "{\"error\":" + json(error) + "}");
                    break;
                case "/state":
                    send(s, "application/json; charset=utf-8", stateJson());
                    break;
                case "/config":
                    send(s, "application/json; charset=utf-8", handleConfig(query));
                    break;
                default:
                    sendRaw(s, "404 Not Found", "text/plain", "bulunamadi");
            }
        } catch (Exception e) {
            RobotLog.ww("WebControlServer", "istek hatasi: %s", e.toString());
        }
    }

    private static void handleDrive(Map<String, String> q) {
        cmdForward = clamp(parse(q.get("f")));
        cmdStrafe = clamp(parse(q.get("s")));
        cmdTurn = clamp(parse(q.get("t")));
        cmdFast = "1".equals(q.get("fast"));
        cmdSlow = "1".equals(q.get("slow"));
        if (q.containsKey("field")) {
            cmdFieldCentric = "1".equals(q.get("field"));
        }
        if ("1".equals(q.get("reset"))) {
            cmdResetHeading = true;
        }
        lastCommandTime = System.currentTimeMillis();
    }

    /** @return hata mesajı ya da başarılıysa null */
    private static String handleOpMode(Map<String, String> q) {
        OpModeManagerImpl manager = opModeManager;
        if (manager == null) {
            return "Robot hazir degil";
        }
        String action = q.get("action");
        if ("init".equals(action)) {
            String name = q.get("name");
            if (name == null || name.isEmpty()) {
                return "OpMode secilmedi";
            }
            manager.initOpMode(name);
        } else if ("start".equals(action)) {
            manager.startActiveOpMode();
        } else if ("stop".equals(action)) {
            OpMode active = manager.getActiveOpMode();
            if (active != null) {
                active.requestOpModeStop();
            }
            cmdForward = cmdStrafe = cmdTurn = 0;
        } else {
            return "Bilinmeyen islem";
        }
        return null;
    }

    /**
     * Konfigürasyon dosyaları (/sdcard/FIRST/*.xml).
     *   /config                       -> dosyaları ve aktif olanı listeler
     *   /config?activate=DosyaAdi     -> o dosyayı aktif yapar (robot uygulaması yeniden
     *                                    başlayınca geçerli olur)
     */
    private static String handleConfig(Map<String, String> q) {
        RobotConfigFileManager manager = new RobotConfigFileManager();
        String activate = q.get("activate");
        if (activate != null && !activate.isEmpty()) {
            boolean found = false;
            for (RobotConfigFile file : manager.getXMLFiles()) {
                if (file.getName().equals(activate)) {
                    manager.setActiveConfig(file);
                    found = true;
                    break;
                }
            }
            if (!found) {
                return "{\"error\":" + json("Dosya bulunamadi: " + activate) + "}";
            }
        }
        StringBuilder sb = new StringBuilder("{\"files\":[");
        boolean first = true;
        for (RobotConfigFile file : manager.getXMLFiles()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(json(file.getName()));
        }
        sb.append("],\"active\":").append(json(manager.getActiveConfig().getName())).append('}');
        return sb.toString();
    }

    private static String stateJson() {
        StringBuilder sb = new StringBuilder("{\"opModes\":[");
        boolean first = true;
        for (OpModeMeta meta : RegisteredOpModes.getInstance().getOpModes()) {
            if (OpModeMeta.isSystemName(meta.name)) {
                continue;
            }
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append("{\"name\":").append(json(meta.name))
                    .append(",\"flavor\":").append(json(String.valueOf(meta.flavor)))
                    .append('}');
        }
        OpModeManagerImpl manager = opModeManager;
        String active = manager == null ? "" : manager.getActiveOpModeName();
        String state = manager == null ? "" : String.valueOf(manager.getRobotState());
        sb.append("],\"active\":").append(json(active))
                .append(",\"robotState\":").append(json(state))
                .append(",\"status\":").append(json(status))
                .append('}');
        return sb.toString();
    }

    private static void send(Socket s, String contentType, String body) throws IOException {
        sendRaw(s, "200 OK", contentType, body);
    }

    private static void sendRaw(Socket s, String code, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String header = "HTTP/1.1 " + code + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(header.getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.flush();
    }

    private static double parse(String value) {
        if (value == null) {
            return 0;
        }
        try {
            double d = Double.parseDouble(value);
            return Double.isNaN(d) ? 0 : d;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double clamp(double v) {
        return Math.max(-1, Math.min(1, v));
    }

    private static String json(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}
