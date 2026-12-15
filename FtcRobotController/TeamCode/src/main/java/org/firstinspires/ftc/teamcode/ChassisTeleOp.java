package org.firstinspires.ftc.teamcode;

import com.qualcomm.robotcore.eventloop.opmode.OpMode;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;

/**
 * Standart mecanum sürüş (gamepad1).
 *
 *   Sol çubuk      : ileri / geri / sağa / sola
 *   Sağ çubuk (X)  : dönüş
 *   Sağ tetik      : hassas mod (bastıkça yavaşlar)
 *   Sol bumper     : turbo (tam hız), basılı tutulur
 *   Y / üçgen      : saha merkezli <-> robot merkezli sürüş
 *   Options / Start: açıyı sıfırla (robotun baktığı yön yeni "ileri" olur)
 */
@TeleOp(name = "Sase Surus", group = "Drive")
public class ChassisTeleOp extends OpMode {

    /** Normal sürüş hızı. Bu şase çok hızlı (5:1 + 104 mm teker), o yüzden 1.0 değil. */
    private static final double NORMAL_SPEED = 0.7;
    private static final double TURBO_SPEED = 1.0;
    /** Sağ tetik sonuna kadar basılıyken hız. */
    private static final double PRECISION_SPEED = 0.25;
    /** Dönüş, ilerlemeye göre daha yavaş olsun ki robot kontrol edilebilsin. */
    private static final double TURN_SCALE = 0.7;
    private static final double DEADZONE = 0.05;

    private Chassis chassis;
    private boolean fieldCentric = true;

    @Override
    public void init() {
        chassis = new Chassis(hardwareMap);
        telemetry.addLine("Hazir. Otonomdan gelen konum ve aci korunuyor.");
        telemetry.addLine("Aci yanlissa: robotu surucuden uzaga cevir, Options'a bas.");
    }

    @Override
    public void init_loop() {
        chassis.update();
        telemetry.addData("Pinpoint", chassis.pinpoint.getDeviceStatus());
        telemetry.addData("Aci (derece)", "%.1f", chassis.getHeadingDeg());
    }

    @Override
    public void loop() {
        chassis.update();

        if (gamepad1.optionsWasPressed() || gamepad1.startWasPressed()) {
            chassis.resetHeading();
        }
        if (gamepad1.yWasPressed()) {
            fieldCentric = !fieldCentric;
        }

        double forward = shape(-gamepad1.left_stick_y);
        double strafe = shape(gamepad1.left_stick_x);
        double turn = shape(gamepad1.right_stick_x) * TURN_SCALE;

        double speed = gamepad1.left_bumper ? TURBO_SPEED : NORMAL_SPEED;
        // Sağ tetik: 0 -> seçili hız, 1 -> hassas hız
        speed += (PRECISION_SPEED - speed) * gamepad1.right_trigger;

        forward *= speed;
        strafe *= speed;
        turn *= speed;

        // Pinpoint hazır değilse saha merkezli sürüş yanlış yöne götürür: robot merkezliye düş.
        boolean useField = fieldCentric && chassis.isPinpointReady();
        if (useField) {
            chassis.driveFieldCentric(forward, strafe, turn);
        } else {
            chassis.driveRobotCentric(forward, strafe, turn);
        }

        telemetry.addData("Mod", useField ? "SAHA merkezli" : "ROBOT merkezli");
        telemetry.addData("Hiz", "%.0f%%", speed * 100);
        telemetry.addData("Konum (mm)", "X %.0f  Y %.0f", chassis.getX(), chassis.getY());
        telemetry.addData("Aci (derece)", "%.1f", chassis.getHeadingDeg());
        telemetry.addData("Pinpoint", chassis.pinpoint.getDeviceStatus());
        telemetry.addData("Enkoder LF/RF", "%d / %d",
                chassis.leftFront.getCurrentPosition(), chassis.rightFront.getCurrentPosition());
        telemetry.addData("Enkoder LB/RB", "%d / %d",
                chassis.leftBack.getCurrentPosition(), chassis.rightBack.getCurrentPosition());
    }

    @Override
    public void stop() {
        chassis.stop();
    }

    /** Ölü bölge + kare alma: çubuğun ortasında hassas, ucunda tam güç. */
    private static double shape(double value) {
        if (Math.abs(value) < DEADZONE) {
            return 0;
        }
        return value * Math.abs(value);
    }
}
