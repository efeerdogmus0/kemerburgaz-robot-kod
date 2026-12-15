"""Robota Kod At: onbotjava klasöründeki .java dosyalarını Control Hub'a yükler ve derler.

Kablo gerekmez. Bilgisayarı robotun Wi-Fi ağına bağla, "Robota Kod At.bat" ile aç,
sayfadaki düğmeye bas. (USB çalışırsa adres 127.0.0.1 seçilir, adb yönlendirmesi yapılır.)

Nasıl çalışır: OnBot Java'nın kendi kayıt API'si kullanılır (http://ROBOT:8080/java/file/save),
yani robottaki OnBot Java editörüne elle kaydetmekle aynıdır. Sonra derleme başlatılır,
hatalar gösterilir, başarılıysa PC Kontrol sayfası (8091) yeni kodu yüklesin diye yeniden başlatılır.

Sadece Python standart kütüphanesi kullanır; internet gerekmez.
"""
import hashlib
import http.server
import json
import os
import re
import subprocess
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import webbrowser

KOK = os.path.dirname(os.path.abspath(__file__))
KAYNAK = os.path.join(KOK, "onbotjava")
DURUM_DOSYASI = os.path.join(KOK, ".robota-kod-at-durum.json")
ROBOT_YOLU = "/src/org/firstinspires/ftc/teamcode/"
ADB = os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk", "platform-tools", "adb.exe")
PORT = 8765
WIFI_ADRES = "192.168.43.1"
# Sayfada görünür: hangi sürümün çalıştığı anlaşılsın (bu dosyanın son değişme zamanı).
SURUM = time.strftime("%d.%m %H:%M", time.localtime(os.path.getmtime(os.path.abspath(__file__))))

kilit = threading.Lock()
is_durumu = {"calisiyor": False, "kayit": [], "sonuc": ""}


def log(metin):
    with kilit:
        is_durumu["kayit"].append(time.strftime("%H:%M:%S ") + metin)


def dosyalar():
    return sorted(f for f in os.listdir(KAYNAK) if f.endswith(".java"))


def ozet(yol):
    with open(yol, "rb") as f:
        return hashlib.sha1(f.read()).hexdigest()


def son_yuklenen():
    try:
        with open(DURUM_DOSYASI, encoding="utf-8") as f:
            return json.load(f)
    except (OSError, ValueError):
        return {}


def son_yuklenen_kaydet(d):
    with open(DURUM_DOSYASI, "w", encoding="utf-8") as f:
        json.dump(d, f, indent=1)


def dosya_listesi():
    eski = son_yuklenen()
    liste = []
    for f in dosyalar():
        yol = os.path.join(KAYNAK, f)
        liste.append({
            "ad": f,
            "degisti": eski.get(f) != ozet(yol),
            "zaman": time.strftime("%d.%m %H:%M", time.localtime(os.path.getmtime(yol))),
        })
    return liste


def istek(url, veri=None, sure=10):
    req = urllib.request.Request(url, data=veri)
    if veri is not None:
        req.add_header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
    with urllib.request.urlopen(req, timeout=sure) as r:
        return r.status, r.read().decode("utf-8", "replace")


def usb_hazirla():
    """USB ile: adb yönlendirmesi kurar."""
    if not os.path.exists(ADB):
        raise RuntimeError("adb bulunamadi: " + ADB)
    for p in ("8080", "8091"):
        subprocess.run([ADB, "forward", "tcp:" + p, "tcp:" + p], capture_output=True, timeout=10)


def yukle(adres, hepsi, secili):
    try:
        if adres in ("127.0.0.1", "localhost"):
            log("USB: adb yonlendirmesi kuruluyor...")
            usb_hazirla()
        taban = "http://%s:8080" % adres
        log("Robota baglaniliyor: " + taban)
        try:
            istek(taban + "/", sure=4)
        except Exception as e:
            raise RuntimeError("Robota ulasilamadi (%s). Bilgisayar robotun Wi-Fi agina bagli mi, robot acik mi?" % e)

        eski = son_yuklenen()
        if secili:
            gidecek = [f for f in dosyalar() if f in secili]
        elif hepsi:
            gidecek = dosyalar()
        else:
            gidecek = [f for f in dosyalar() if eski.get(f) != ozet(os.path.join(KAYNAK, f))]
        if not gidecek:
            log("Degisen dosya yok; yine de derleniyor.")

        for f in gidecek:
            yol = os.path.join(KAYNAK, f)
            with open(yol, encoding="utf-8") as fh:
                icerik = fh.read()
            # Ham UTF-8 gönderilir; yalnız form ayraçları kaçırılır (tam %-kodlama Türkçe harfleri bozuyor).
            kacik = icerik.replace("%", "%25").replace("&", "%26").replace("+", "%2B").replace("=", "%3D")
            url = taban + "/java/file/save?f=" + urllib.parse.quote(ROBOT_YOLU + f)
            durum, _ = istek(url, ("data=" + kacik).encode("utf-8"), sure=15)
            if durum != 200:
                raise RuntimeError("%s yuklenemedi (HTTP %s)" % (f, durum))
            eski[f] = ozet(yol)
            log("Yuklendi: " + f)
        son_yuklenen_kaydet(eski)

        log("Derleniyor (Build)... 10-60 sn surebilir")
        istek(taban + "/java/build/start", sure=15)
        _, hatalar = istek(taban + "/java/build/wait", sure=240)
        _, durum = istek(taban + "/java/build/status", sure=15)
        basarili = '"successful": true' in durum or '"successful":true' in durum
        if not basarili:
            log("DERLEME HATASI:")
            for satir in (hatalar or durum).strip().splitlines():
                log("   " + satir)
            is_durumu["sonuc"] = "hata"
            return
        log("Derleme BASARILI.")

        try:
            istek("http://%s:8091/restart" % adres, sure=5)
            log("PC Kontrol sayfasi yeni kodla yeniden baslatildi.")
        except Exception:
            log("(PC Kontrol sayfasi yeniden baslatilamadi; robot yeni acildiysa sorun degil.)")
        log("BITTI. Driver Station'da OpMode'u yeniden sec (calisan OpMode eski kodla devam eder).")
        is_durumu["sonuc"] = "tamam"
    except Exception as e:
        log("HATA: %s" % e)
        is_durumu["sonuc"] = "hata"
    finally:
        is_durumu["calisiyor"] = False


# Robottaki kayıtlar (PC Kontrol sunucusu, 8091): (liste yolu, dosya yolu, bilgisayardaki klasör)
KAYITLAR = [
    ("akimlar", "akim", "akim_kayitlari"),   # AkimKaydi: motor / hub akımları (sigorta incelemesi)
    ("kayitlar", "kayit", "mac_kayitlari"),  # MacKaydi: konum, shooter, atışlar
]
GUVENLI_AD = re.compile(r"^[A-Za-z0-9_\-][A-Za-z0-9_.\-]{0,79}\.csv$")


def kayitlari_indir(adres):
    """Robottaki akım ve maç kayıtlarını proje klasörüne indirir (yalnız yeni / değişenler)."""
    try:
        if adres in ("127.0.0.1", "localhost"):
            log("USB: adb yonlendirmesi kuruluyor...")
            usb_hazirla()
        taban = None
        for port in (8091, 8092):
            try:
                istek("http://%s:%d/state" % (adres, port), sure=4)
                taban = "http://%s:%d" % (adres, port)
                break
            except Exception:
                pass
        if taban is None:
            raise RuntimeError("PC Kontrol sunucusuna (8091) ulasilamadi. Robot acik mi, bilgisayar robotun Wi-Fi'sinde mi?")
        log("Robot: " + taban)
        for liste_yolu, dosya_yolu, klasor in KAYITLAR:
            hedef = os.path.join(KOK, klasor)
            os.makedirs(hedef, exist_ok=True)
            try:
                _, govde = istek(taban + "/" + liste_yolu, sure=15)
            except urllib.error.HTTPError as e:
                if e.code == 404:
                    log("%s: robottaki kod bunu bilmiyor (once kodu at + derle)." % klasor)
                    continue
                raise
            d = json.loads(govde.lstrip("﻿"))
            dosyalar_ = d.get("dosyalar", [])
            yeni = 0
            for f in dosyalar_:
                ad = f.get("ad", "")
                if not GUVENLI_AD.match(ad):
                    continue
                yol = os.path.join(hedef, ad)
                if os.path.exists(yol) and os.path.getsize(yol) == f.get("boyut"):
                    continue
                _, icerik = istek(taban + "/" + dosya_yolu + "?ad=" + urllib.parse.quote(ad), sure=120)
                with open(yol, "w", encoding="utf-8", newline="") as fh:
                    fh.write(icerik)
                yeni += 1
                log("   indirildi: %s/%s" % (klasor, ad))
            if d.get("ozet"):
                with open(os.path.join(hedef, "ozet.csv"), "w", encoding="utf-8", newline="") as fh:
                    fh.write(d["ozet"])
            log("%s: robotta %d dosya, %d yeni/degismis indirildi -> %s" % (klasor, len(dosyalar_), yeni, hedef))
        log("BITTI. Claude'a 'kayitlari indirdim' demen yeterli; dosyalar proje klasorunde.")
        is_durumu["sonuc"] = "tamam"
    except Exception as e:
        log("HATA: %s" % e)
        is_durumu["sonuc"] = "hata"
    finally:
        is_durumu["calisiyor"] = False


SAYFA = r"""<!doctype html><html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Robota Kod At</title>
<style>
body{font-family:Segoe UI,Arial,sans-serif;background:#f4f5f7;color:#1d2330;margin:0;padding:16px}
.kap{max-width:900px;margin:auto}
h1{font-size:22px;margin:0 0 4px}
.alt{color:#5a6372;margin:0 0 16px;font-size:14px}
.kutu{background:#fff;border:1px solid #dde1e7;border-radius:10px;padding:14px;margin-bottom:14px}
label{font-size:14px;margin-right:14px}
button{font-size:16px;padding:10px 18px;border-radius:8px;border:1px solid #b9c0cb;background:#fff;cursor:pointer;margin:4px 8px 4px 0}
button.ana{background:#1f6feb;color:#fff;border-color:#1f6feb;font-weight:600}
button:disabled{opacity:.5;cursor:default}
table{width:100%;border-collapse:collapse;font-size:14px}
td{padding:4px 6px;border-bottom:1px solid #eef0f3}
.deg{color:#b35900;font-weight:600}
pre{background:#11151c;color:#d8dee9;padding:12px;border-radius:8px;min-height:120px;max-height:380px;overflow:auto;font-size:13px;white-space:pre-wrap}
.tamam{color:#137333;font-weight:700}.hata{color:#c5221f;font-weight:700}
</style></head><body><div class="kap">
<h1>Robota Kod At <span style="font-size:13px;font-weight:400;color:#5a6372">surum {SURUM}</span></h1>
<p class="alt">Bilgisayari robotun Wi-Fi agina bagla, sonra "Degisenleri At" bas. Internet gerekmez.</p>
<div class="kutu">
 <label><input type="radio" name="adr" value="192.168.43.1" checked> Wi-Fi (192.168.43.1)</label>
 <label><input type="radio" name="adr" value="127.0.0.1"> USB kablo</label>
 <span id="bag"></span>
 <div style="margin-top:10px">
  <button class="ana" onclick="at(false)">Degisenleri At + Derle</button>
  <button onclick="at(true)">Hepsini At + Derle</button>
  <button onclick="seciliAt()">Secilileri At</button>
  <span id="sonuc"></span>
 </div>
 <div style="margin-top:6px">
  <button onclick="indir()">Robottan Kayitlari Indir</button>
  <button onclick="fetch('/klasor')">Kayit Klasorunu Ac</button>
  <span class="alt">Akim ve mac kayitlarini proje klasorune (akim_kayitlari, mac_kayitlari) indirir.</span>
 </div>
</div>
<div class="kutu"><pre id="kayit">Hazir.</pre></div>
<div class="kutu"><table id="liste"></table></div>
</div>
<script>
function adres(){return document.querySelector('input[name=adr]:checked').value}
async function liste(){
 const r=await fetch('/liste');const d=await r.json();
 document.getElementById('liste').innerHTML=d.map(f=>
  `<tr><td><input type=checkbox class=sec value="${f.ad}"></td><td>${f.ad}</td><td>${f.zaman}</td><td class="${f.degisti?'deg':''}">${f.degisti?'degisti':'robotta ayni'}</td></tr>`).join('');
}
async function bag(){
 try{const r=await fetch('/bag?adres='+adres());const d=await r.json();
  document.getElementById('bag').innerHTML=d.var?'<span class=tamam>robot bagli</span>':'<span class=hata>robot yok</span>';}catch(e){}
}
async function baslat(q){
 const r=await fetch('/yukle?adres='+adres()+q);const d=await r.json();
 if(!d.ok){alert(d.mesaj);return}
 document.querySelectorAll('button').forEach(b=>b.disabled=true);
 document.getElementById('sonuc').textContent='';izle();
}
function at(hepsi){baslat(hepsi?'&hepsi=1':'')}
async function indir(){
 const r=await fetch('/indir?adres='+adres());const d=await r.json();
 if(!d.ok){alert(d.mesaj);return}
 document.querySelectorAll('button').forEach(b=>b.disabled=true);
 document.getElementById('sonuc').textContent='';izle();
}
function seciliAt(){
 const s=[...document.querySelectorAll('.sec:checked')].map(x=>x.value);
 if(!s.length){alert('Listeden dosya sec');return}
 baslat('&secili='+encodeURIComponent(s.join(',')));
}
async function izle(){
 const r=await fetch('/durum');const d=await r.json();
 const k=document.getElementById('kayit');k.textContent=d.kayit.join('\n')||'...';k.scrollTop=1e9;
 if(d.calisiyor){setTimeout(izle,500);return}
 document.querySelectorAll('button').forEach(b=>b.disabled=false);
 document.getElementById('sonuc').innerHTML=d.sonuc=='tamam'?'<span class=tamam>TAMAM</span>':d.sonuc=='hata'?'<span class=hata>HATA - kayda bak</span>':'';
 liste();
}
document.querySelectorAll('input[name=adr]').forEach(x=>x.onchange=bag);
liste();bag();setInterval(bag,3000);setInterval(()=>{if(!document.querySelector('button').disabled)liste()},5000);
</script></body></html>"""


class Sayfa(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def gonder(self, kod, govde, tur="application/json; charset=utf-8"):
        b = govde.encode("utf-8")
        self.send_response(kod)
        self.send_header("Content-Type", tur)
        self.send_header("Content-Length", str(len(b)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = {k: v[0] for k, v in urllib.parse.parse_qs(u.query).items()}
        if u.path == "/":
            self.gonder(200, SAYFA.replace("{SURUM}", SURUM), "text/html; charset=utf-8")
        elif u.path == "/liste":
            self.gonder(200, json.dumps(dosya_listesi()))
        elif u.path == "/durum":
            with kilit:
                self.gonder(200, json.dumps(is_durumu))
        elif u.path == "/bag":
            adres = q.get("adres", WIFI_ADRES)
            var = False
            if adres not in ("127.0.0.1", "localhost") or is_durumu["calisiyor"]:
                try:
                    istek("http://%s:8080/" % adres, sure=1.5)
                    var = True
                except Exception:
                    pass
            else:
                try:
                    r = subprocess.run([ADB, "devices"], capture_output=True, text=True, timeout=5)
                    var = any(s.endswith("\tdevice") for s in r.stdout.splitlines())
                except Exception:
                    pass
            self.gonder(200, json.dumps({"var": var}))
        elif u.path == "/yukle":
            if is_durumu["calisiyor"]:
                self.gonder(200, json.dumps({"ok": False, "mesaj": "Zaten yukleniyor"}))
                return
            adres = q.get("adres", WIFI_ADRES)
            if adres not in (WIFI_ADRES, "127.0.0.1"):
                self.gonder(400, json.dumps({"ok": False, "mesaj": "gecersiz adres"}))
                return
            secili = [s for s in q.get("secili", "").split(",") if s]
            with kilit:
                is_durumu.update(calisiyor=True, kayit=[], sonuc="")
            threading.Thread(target=yukle, args=(adres, q.get("hepsi") == "1", secili), daemon=True).start()
            self.gonder(200, json.dumps({"ok": True}))
        elif u.path == "/indir":
            if is_durumu["calisiyor"]:
                self.gonder(200, json.dumps({"ok": False, "mesaj": "Baska bir is suruyor"}))
                return
            adres = q.get("adres", WIFI_ADRES)
            if adres not in (WIFI_ADRES, "127.0.0.1"):
                self.gonder(400, json.dumps({"ok": False, "mesaj": "gecersiz adres"}))
                return
            with kilit:
                is_durumu.update(calisiyor=True, kayit=[], sonuc="")
            threading.Thread(target=kayitlari_indir, args=(adres,), daemon=True).start()
            self.gonder(200, json.dumps({"ok": True}))
        elif u.path == "/kapat":
            # Yeni açılan program eskisini kapatır (aynı port).
            self.gonder(200, "{}")
            threading.Thread(target=self.server.shutdown, daemon=True).start()
        elif u.path == "/klasor":
            yol = os.path.join(KOK, "akim_kayitlari")
            os.makedirs(yol, exist_ok=True)
            try:
                os.startfile(yol)
            except Exception:
                pass
            self.gonder(200, "{}")
        else:
            self.gonder(404, "{}")


class Sunucu(http.server.ThreadingHTTPServer):
    # Windows'ta SO_REUSEADDR, port doluyken de ikinci programın açılmasına izin veriyor;
    # o zaman tarayıcı eski (arkada açık kalmış) programın eski sayfasını gösteriyordu.
    allow_reuse_address = False


def main():
    try:
        sunucu = Sunucu(("127.0.0.1", PORT), Sayfa)
    except OSError:
        # Port dolu: eski bir "Robota Kod At" penceresi açık kalmış. Kapanmasını iste.
        try:
            istek("http://127.0.0.1:%d/kapat" % PORT, sure=3)
            time.sleep(1.5)
            sunucu = Sunucu(("127.0.0.1", PORT), Sayfa)
            print("Arkada acik kalan eski 'Robota Kod At' kapatildi.")
        except Exception:
            print("HATA: %d portu dolu. Arkada eski bir 'Robota Kod At' penceresi acik kalmis." % PORT)
            print("Gorev cubugundaki siyah 'Robota Kod At' penceresini kapatip bunu yeniden ac.")
            return
    url = "http://127.0.0.1:%d" % PORT
    print("Robota Kod At calisiyor: " + url + "   (surum " + SURUM + ")")
    print("Kapatmak icin bu pencereyi kapat.")
    webbrowser.open(url)
    try:
        sunucu.serve_forever()
    finally:
        sunucu.server_close()
    print("Kapandi (yeni acilan 'Robota Kod At' devraldi).")


if __name__ == "__main__":
    main()
