package org.firstinspires.ftc.teamcode;

/**
 * Otomatik PID ayarı için deneme-yanılma araması (internet / bilgisayar gerekmez, robotta çalışır).
 *
 * Yöntem: logaritmik koordinat araması. Her katsayı sırayla "x adım" ve "/ adım" denenir;
 * maliyeti (robotta ölçülen kötülük puanı) belirgin şekilde düşüren değişiklik kalır. Bir turda
 * hiçbir katsayı iyileşmezse adım küçültülür (karekökü alınır). Adım ADIM_SONU'nun altına
 * inince ya da deneme hakkı bitince arama durur.
 *
 * Gürültü: robotta aynı katsayı iki denemede biraz farklı sonuç verir. Bu yüzden yeni değer ancak
 * maliyeti KAZANMA_PAYI kadar düşürürse kabul edilir. Arama sonunda en iyi değerler ve
 * başlangıç değerleri birkaç kez daha karşılaştırılır (OtoArama.karsilastir).
 */
public class OtoArama {

    /** Bir katsayı seti için robotta deneme yapar, maliyeti döndürür (küçük = iyi). NaN = durduruldu. */
    public interface Deneme {
        double maliyet(double[] katsayilar);
    }

    /** Yeni değer ancak maliyet bu oranın altına inerse kabul edilir (%4 iyileşme). */
    public static final double KAZANMA_PAYI = 0.96;
    /** Adım bu çarpanın altına inince arama biter. */
    public static final double ADIM_SONU = 1.08;

    public final String[] adlar;
    public final double[] enAz, enCok;
    private final double[] adim;
    public double[] enIyi;
    public double enIyiMaliyet = Double.NaN;
    public int denemeSayisi;
    public final int denemeHakki;
    public boolean durduruldu;
    public String son = "";
    private final StringBuilder gunluk = new StringBuilder();

    /**
     * @param baslangic    başlangıç katsayıları (robottaki mevcut değerler); 0 olamaz (log arama)
     * @param ilkAdim      her katsayı için ilk çarpan (ör. 1.6 = %60 artır / azalt)
     */
    public OtoArama(String[] adlar, double[] baslangic, double[] enAz, double[] enCok,
                    double[] ilkAdim, int denemeHakki) {
        this.adlar = adlar;
        this.enAz = enAz;
        this.enCok = enCok;
        this.adim = ilkAdim.clone();
        this.denemeHakki = denemeHakki;
        enIyi = baslangic.clone();
        for (int i = 0; i < enIyi.length; i++) {
            enIyi[i] = sinirla(i, enIyi[i]);
        }
    }

    private double sinirla(int i, double v) {
        return Math.max(enAz[i], Math.min(enCok[i], v));
    }

    /** Aramayı yürütür (bloklar). Bittiğinde enIyi / enIyiMaliyet sonucu verir. */
    public void calistir(Deneme d) {
        enIyiMaliyet = dene(d, enIyi, "baslangic");
        if (Double.isNaN(enIyiMaliyet)) {
            durduruldu = true;
            return;
        }
        while (denemeSayisi < denemeHakki) {
            boolean iyilesti = false;
            for (int i = 0; i < enIyi.length && denemeSayisi < denemeHakki; i++) {
                if (adim[i] < ADIM_SONU) continue;
                for (int yon = 1; yon >= -1 && denemeSayisi < denemeHakki; yon -= 2) {
                    double[] aday = enIyi.clone();
                    aday[i] = sinirla(i, enIyi[i] * Math.pow(adim[i], yon));
                    if (aday[i] == enIyi[i]) continue;   // sınırda
                    double m = dene(d, aday, adlar[i] + (yon > 0 ? " x" : " /") + String.format("%.2f", adim[i]));
                    if (Double.isNaN(m)) {
                        durduruldu = true;
                        return;
                    }
                    if (m < enIyiMaliyet * KAZANMA_PAYI) {
                        enIyi = aday;
                        enIyiMaliyet = m;
                        iyilesti = true;
                        // Aynı yönde bir adım daha (desen hareketi): iyi giden yönü sürdür.
                        while (denemeSayisi < denemeHakki) {
                            double[] ileri = enIyi.clone();
                            ileri[i] = sinirla(i, enIyi[i] * Math.pow(adim[i], yon));
                            if (ileri[i] == enIyi[i]) break;
                            double m2 = dene(d, ileri, adlar[i] + (yon > 0 ? " x" : " /") + String.format("%.2f", adim[i]) + " tekrar");
                            if (Double.isNaN(m2)) {
                                durduruldu = true;
                                return;
                            }
                            if (m2 < enIyiMaliyet * KAZANMA_PAYI) {
                                enIyi = ileri;
                                enIyiMaliyet = m2;
                            } else {
                                break;
                            }
                        }
                        break;   // bu katsayının diğer yönünü deneme
                    }
                }
            }
            if (!iyilesti) {
                boolean hepsiBitti = true;
                for (int i = 0; i < adim.length; i++) {
                    adim[i] = Math.sqrt(adim[i]);
                    if (adim[i] >= ADIM_SONU) hepsiBitti = false;
                }
                if (hepsiBitti) break;
            }
        }
    }

    private double dene(Deneme d, double[] k, String not) {
        denemeSayisi++;
        double m = d.maliyet(k);
        son = String.format("#%d %s: %s -> %s", denemeSayisi, not, metin(k),
                Double.isNaN(m) ? "durdu" : String.format("%.3f", m));
        gunluk.append(son).append('\n');
        return m;
    }

    public String metin(double[] k) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < k.length; i++) {
            sb.append(i == 0 ? "" : "  ").append(adlar[i]).append('=').append(String.format("%.5g", k[i]));
        }
        return sb.toString();
    }

    /** Son birkaç denemenin satırları (ekranda göstermek için). */
    public String sonSatirlar(int n) {
        String[] s = gunluk.toString().split("\n");
        StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, s.length - n); i < s.length; i++) {
            if (s[i].length() > 0) sb.append(s[i]).append('\n');
        }
        return sb.toString();
    }

    public String gunluk() {
        return gunluk.toString();
    }

    /**
     * Son karar: eski ve yeni katsayılar sırayla tekrar tekrar denenir (eski, yeni, eski, yeni...),
     * ortalamaları karşılaştırılır. Yeni, eskiden en az %4 iyiyse true. Durdurulursa NaN içerir.
     * @return {eskiOrtalama, yeniOrtalama}
     */
    public static double[] karsilastir(Deneme d, double[] eski, double[] yeni, int tekrar) {
        double se = 0, sy = 0;
        for (int i = 0; i < tekrar; i++) {
            double a = d.maliyet(eski);
            if (Double.isNaN(a)) return new double[]{Double.NaN, Double.NaN};
            double b = d.maliyet(yeni);
            if (Double.isNaN(b)) return new double[]{Double.NaN, Double.NaN};
            se += a;
            sy += b;
        }
        return new double[]{se / tekrar, sy / tekrar};
    }
}
