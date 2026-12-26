package com.tales.mandarimcraft.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Confere se cada sílaba saiu no tom esperado, pela curva da voz: mede cada uma, passa para o juiz (ToneModel) e
 * transforma o que ele ouviu em cor, desenho e explicação.
 *
 * Não depende de quão agudo ou grave a pessoa falou (nem de calibração): no jogo a mesma pessoa fala uma palavra
 * gritando e a seguinte baixinho, e a altura média muda mais de uma oitava de uma tentativa para a outra. O que vale é a
 * forma da curva de cada sílaba e a altura dela em relação às outras da mesma palavra.
 *
 * Quem mexer aqui, ou nos números de tons.txt, roda NativosTest e TonsDeNativosTest: pegar mais erro quase sempre recusa
 * mais gente que falou certo, e perder o item falando certo é o pior.
 */
public final class ToneCheck {
    private ToneCheck() {}

    /** NONE = não conferido (neutro, livre) ou sem voz para medir; BAD = errado; ROUGH = aceito, mas não saiu limpo; GOOD = certo */
    public enum Grade { NONE, BAD, ROUGH, GOOD }

    /**
     * Uma sílaba.
     * curve = a voz, em semitons acima ou abaixo do registro da palavra, já no tamanho dos moldes (veja size; vazia se não deu
     * para medir, ou se o 3º tom saiu rouco de tão fundo);
     * rival = o outro tom que chegou mais perto (0 = nenhum, a voz reta), e doubt = quanto: até 0, o pedido explica melhor
     * a voz; 1 é o limite para passar;
     * height = quanto a sílaba ficou acima (+) ou abaixo (−) de onde devia, em relação às outras sílabas.
     */
    public record SylResult(Pinyin.Syl syl, int expected, Grade grade, String why, double[] curve, int rival, double doubt, double height) {
        public boolean ok() { return grade != Grade.BAD; }
        /** conferida (tom 1 a 4) mas sem voz bastante para medir */
        public boolean unmeasured() { return expected >= 1 && expected <= 4 && grade == Grade.NONE; }
        public boolean checked() { return expected >= 1 && expected <= 4; }
        /** a queixa é da altura em relação às outras sílabas: 1 = alta demais, -1 = baixa demais; 0 = não é isso */
        public int offHeight() { return !why.endsWith(NEIGHBOURS) ? 0 : height > 0 ? 1 : -1; }
    }

    private static final String NEIGHBOURS = " perto das outras sílabas";
    /** a sílaba leve (tom neutro) saiu mais aguda que a anterior: não reprova, mas vale o aviso */
    static final String LIGHT_HIGH = "alta para uma sílaba leve";

    /**
     * voiced = quantos quadros (de 10 ms) com voz há no trecho da palavra: ruído que o reconhecedor tomou por palavra não tem nenhum;
     * checked / measured = quantas sílabas têm tom para conferir, e em quantas deu para medir a voz;
     * size = quanto a pessoa varia a voz: 1 = tanto quanto os moldes, 0,6 = bem menos (0 = não deu para saber).
     */
    public record Result(boolean ok, List<SylResult> syls, double medianHz, int voiced, int checked, int measured, double size) {
        /** errou, mas por muito pouco em todas as sílabas erradas */
        boolean near() { return !ok && syls.stream().allMatch(s -> s.ok() || s.doubt() < NEAR); }

        public String summary() {
            StringBuilder b = new StringBuilder();
            for (SylResult s : syls) {
                if (b.length() > 0) b.append("  ");
                b.append(Pinyin.mark(s.syl().base(), s.syl().tone()));
                b.append(switch (s.grade()) {
                    case BAD -> " ✗ " + s.why();
                    case ROUGH -> " ✓ raspando (" + s.why() + ")";
                    case GOOD -> " ✓";
                    case NONE -> s.unmeasured() ? " ? sem medida" : "";
                });
            }
            return b.toString();
        }

        /** os números de cada sílaba conferida, para o log */
        public String detail() {
            StringBuilder b = new StringBuilder();
            if (size > 0) b.append(String.format(java.util.Locale.ROOT, "voz ×%.2f", size));
            for (SylResult s : syls) {
                if (!s.checked()) continue;
                if (b.length() > 0) b.append("; ");
                b.append(Pinyin.mark(s.syl().base(), s.syl().tone()));
                if (s.unmeasured() || s.curve().length == 0) { b.append(s.unmeasured() ? " sem medida" : " rouca"); continue; }
                b.append(String.format(java.util.Locale.ROOT, " %s a %.0f%% do limite, altura %+.1f, %d pontos, de %+.1f a %+.1f",
                        s.rival() == 0 ? "reta" : "tom " + s.rival(), 100 * Math.max(0, s.doubt()), s.height(), s.curve().length, s.curve()[0], s.curve()[s.curve().length - 1]));
            }
            return b.toString();
        }
    }

    static double st(double hz, double ref) { return 12 * Math.log(hz / ref) / Math.log(2); }

    // ------------------------------------------------------------ moldes

    /** pontos de cada curva */
    static final int P = ToneModel.P;
    /**
     * O desenho de cada tom, em semitons em relação ao registro da palavra: a curva típica de uma nativa que fala devagar e
     * com cuidado (a mediana de 11 mil sílabas dela, já desenhadas por este código: a voz de quem acerta cai em cima). É o
     * alvo que se mostra; quem julga é o ToneModel, que sabe quanto cada tom muda ao lado dos outros.
     * MOLD[tom][posição][ponto], posição 0 = palavra de uma sílaba, 1 = última sílaba, 2 = sílaba do meio.
     */
    static final double[][][] MOLD = {
            {},
            {{4.4, 4.2, 4.1, 3.9, 3.9, 3.8, 3.8, 3.7, 3.8}, {4.6, 4.2, 4.0, 4.0, 4.0, 3.9, 3.9, 3.9, 4.0}, {4.6, 4.2, 4.1, 4.1, 4.1, 4.2, 4.3, 4.2, 3.8}},
            {{-1.9, -3.5, -4.0, -4.0, -3.6, -2.7, -0.8, 1.3, 3.1}, {-2.3, -3.8, -4.1, -4.0, -3.6, -2.7, -1.1, 0.4, 1.4}, {-2.0, -3.3, -3.6, -3.4, -2.7, -1.5, 0.2, 1.6, 1.9}},
            {{-0.8, -3.0, -4.7, -5.6, -6.1, -6.0, -5.1, -2.6, -0.6}, {-2.6, -4.0, -4.6, -4.9, -5.2, -5.2, -5.0, -4.6, -3.8}, {-0.5, -1.7, -2.6, -3.6, -4.3, -4.8, -5.0, -5.0, -5.0}},
            {{6.0, 5.5, 5.0, 3.8, 2.0, -0.1, -2.2, -3.5, -3.9}, {5.0, 4.3, 3.5, 2.4, 0.9, -0.6, -1.9, -2.6, -2.9}, {6.4, 5.7, 4.9, 3.5, 1.4, -0.7, -2.3, -3.1, -3.7}},
    };

    /** posição da sílaba k numa palavra de n: 0 = sozinha, 1 = a última, 2 = no meio */
    public static int pos(int k, int n) { return n == 1 ? 0 : k == n - 1 ? 1 : 2; }

    /**
     * O molde de um tom para desenhar ao lado da voz do jogador, em semitons em relação ao registro da palavra
     * (t de 0 a 1 ao longo da sílaba). 0 (livre) e 5 (neutro) não têm molde: devolve NaN.
     */
    public static double shape(int tone, int pos, double t) {
        if (tone < 1 || tone > 4) return Double.NaN;
        double x = Math.max(0, Math.min(1, t)) * (P - 1);
        int a = Math.min(P - 2, (int) x);
        double[] m = MOLD[tone][pos];
        return m[a] + (m[a + 1] - m[a]) * (x - a);
    }

    static double[] resample(double[] c, int p) {
        double[] o = new double[p];
        for (int i = 0; i < p; i++) {
            double x = i / (double) (p - 1) * (c.length - 1);
            int a = (int) x;
            o[i] = a + 1 < c.length ? c[a] + (c[a + 1] - c[a]) * (x - a) : c[c.length - 1];
        }
        return o;
    }

    /** a altura em que o molde do tom encaixa melhor na curva */
    private static double height(double[] curve, int tone, int pos) { return mean(resample(curve, P)) - mean(MOLD[tone][pos]); }
    private static double mean(double[] a) { return Arrays.stream(a).average().orElse(0); }

    static double median(double[] v) {
        double[] a = v.clone();
        Arrays.sort(a);
        return a.length % 2 == 1 ? a[a.length / 2] : (a[a.length / 2 - 1] + a[a.length / 2]) / 2;
    }

    /** o que saiu no lugar do tom e */
    private static String heard(int e, int tone) {
        return switch (tone) {
            case ToneModel.FLAT -> switch (e) { case 2 -> "não subiu"; case 4 -> "não caiu"; default -> "não ficou baixo"; };
            case 1 -> e == 3 ? "ficou alto e reto (como 1º tom)" : "ficou reto (como 1º tom)";
            case 2 -> "subiu (como 2º tom)";
            case 3 -> e == 4 ? "começou baixo (como 3º tom)" : "ficou baixo (como 3º tom)";
            default -> e == 3 ? "caiu do alto (como 4º tom)" : "caiu (como 4º tom)";
        };
    }

    /** passou, mas outro tom gastou mais que isto da folga dele: "raspando" */
    static final double ROUGH = 0.25;
    /** não passou, mas o outro tom só gastou isto da folga dele: foi por pouco */
    private static final double NEAR = 1.25;
    /**
     * A voz desce sozinha ao longo da frase: tantos semitons por sílaba em volta do meio dela, até DECLINE_MAX no total.
     * Descontado no desenho, para o mesmo tom aparecer na mesma altura em todas as sílabas.
     */
    static final double DECLINE = 1.2, DECLINE_MAX = 3.6;
    /** depois de um 1º ou de um 4º tom a sílaba leve sai bem mais grave: se saiu tantos semitons mais aguda, vale o aviso */
    static final double LIGHT_ABOVE = 2;
    static final int LIGHT_POINTS = 4;

    /** quanto a sílaba k de n fica, naturalmente, acima (+) ou abaixo (−) do registro da frase */
    static double decline(int k, int n) { return n < 2 ? 0 : Math.min(DECLINE, DECLINE_MAX / (n - 1)) * ((n - 1) / 2.0 - k); }

    /** sílaba emendada na vizinha: esta parte de cada ponta é a passagem de um tom para o outro, não conta */
    static final double TRIM_IN = 0.12, TRIM_OUT = 0.05;
    /** voz abaixo desta fração do volume mais alto da sílaba (o fiapo do fim) não tem altura em que se confie */
    static final double OWN_FLOOR = 0.12;
    /** com menos pontos (de 10 ms) que isto a sílaba fica sem medida */
    static final int MIN_POINTS = 8;

    /** divide onde há salto > 4 semitons entre quadros vizinhos e fica com o maior pedaço */
    static double[] longestRun(double[] c) {
        if (c.length == 0) return c;
        int bestS = 0, bestL = 1, s = 0;
        for (int i = 1; i <= c.length; i++) {
            if (i == c.length || Math.abs(c[i] - c[i - 1]) > 4.0) {
                if (i - s > bestL) { bestL = i - s; bestS = s; }
                s = i;
            }
        }
        return Arrays.copyOfRange(c, bestS, bestS + bestL);
    }

    static double[] smooth(double[] c) {
        if (c.length < 5) return c;
        double[] out = new double[c.length], w = new double[5];
        for (int i = 0; i < c.length; i++) {
            for (int k = -2; k <= 2; k++) w[k + 2] = c[Math.min(c.length - 1, Math.max(0, i + k))];
            double[] s = w.clone(); Arrays.sort(s); out[i] = s[2];
        }
        return out;
    }

    /**
     * Confere os tons de uma palavra falada.
     * @param f a altura da voz (Hz por quadro de 10 ms, 0 onde não há voz; veja Pitch.clean); @param rms o volume de cada quadro
     * @param fromSec,toSec onde a palavra está, segundo o reconhecedor (-1 = não sabe)
     * @param sylSecs começo e fim de cada sílaba, quando ele separa caractere por caractere; null = não sabe
     * @param exp o tom esperado de cada sílaba (veja Pinyin.expected e Counting.expected)
     * @param tol 1 = rígido; maior deixa mais leniente
     */
    public static Result check(double[] f, double[] rms, double fromSec, double toSec, double[][] sylSecs, List<Pinyin.Syl> syls, int[] exp, double tol) {
        int n = syls.size(), checked = 0;
        for (int e : exp) if (e >= 1 && e <= 4) checked++;
        double med = Pitch.median(f);
        List<SylResult> res = new ArrayList<>();
        int[][] cuts = null;
        boolean creaky = false;
        int voiced = 0;
        if (n > 0 && med > 0) {
            double[] hint = null;
            if (sylSecs != null && sylSecs.length == n) { hint = new double[n]; for (int k = 0; k < n; k++) hint[k] = sylSecs[k][0] * 100; }
            Syllables.Split s = Syllables.find(f, rms, fromSec >= 0 ? (int) Math.floor(fromSec * 100) - 5 : -1, toSec > 0 ? (int) Math.ceil(toSec * 100) + 5 : -1, syls, hint);
            cuts = s.syl(); creaky = s.creaky();
            for (int[] c : cuts) for (int i = c[0]; i < c[1]; i++) if (f[i] > 0) voiced++;
        }
        if (voiced == 0) {   // nenhuma voz no trecho: nada foi conferido (quem chama decide o que fazer com isso)
            for (int i = 0; i < n; i++) res.add(new SylResult(syls.get(i), exp[i], Grade.NONE, "", new double[0], 0, 0, 0));
            return new Result(true, res, med, 0, checked, 0, 0);
        }

        // 1) a curva de cada sílaba, em semitons sobre a mediana da fala
        double[][] seg = new double[n][], curve = new double[n][], points = new double[n][];
        int measured = 0;
        for (int k = 0; k < n; k++) {
            int s = cuts[k][0], e = cuts[k][1], L = e - s;
            // emendada na sílaba do lado: a ponta é a passagem de um tom para o outro, não conta
            int s2 = s + (k > 0 && s - cuts[k - 1][1] <= 1 ? (int) (L * TRIM_IN) : 0), e2 = e - (k < n - 1 && cuts[k + 1][0] - e <= 1 ? (int) (L * TRIM_OUT) : 0);
            double loud = 0;
            for (int i = s; i < e; i++) loud = Math.max(loud, rms[i]);
            int cnt = 0;
            double[] c = new double[Math.max(0, e2 - s2)];
            for (int i = s2; i < e2; i++) if (f[i] > 0 && rms[i] >= OWN_FLOOR * loud) c[cnt++] = st(f[i], med);
            seg[k] = Arrays.copyOf(c, cnt);
            curve[k] = longestRun(seg[k]);
            if (cnt < MIN_POINTS || curve[k].length < 5) { curve[k] = new double[0]; continue; }
            curve[k] = smooth(curve[k]);
            if (creaky && k == n - 1) continue;
            points[k] = resample(curve[k], P);
            if (exp[k] >= 1 && exp[k] <= 4) measured++;
        }

        // 2) o que o juiz ouviu
        ToneModel.Syl[] in = new ToneModel.Syl[n];
        for (int k = 0; k < n; k++) {
            in[k] = new ToneModel.Syl(syls.get(k).tone(), exp[k], Pinyin.sonorantStart(syls.get(k).base()), points[k], curve[k].length, k + 1 < n ? cuts[k + 1][0] - cuts[k][1] : 0);
        }
        ToneModel.Heard[] heard = ToneModel.judge(in, tol);

        // 3) onde desenhar: no tamanho dos moldes, e na altura em que as sílabas certas (ou todas, se nenhuma está) caem em cima deles
        double size = size(curve, heard);
        if (size > 0) for (double[] c : curve) for (int i = 0; i < c.length; i++) c[i] /= size;
        double reg = register(curve, exp, heard, 0);
        if (Double.isNaN(reg)) reg = register(curve, exp, heard, size > 0 ? size : 1);
        if (Double.isNaN(reg)) reg = 0;

        // 4) a cor e a explicação de cada uma
        boolean all = true;
        int lightHigh = -1;
        for (int k = 0; k < n; k++) {
            double[] c = curve[k];
            double at = reg + decline(k, n);
            for (int i = 0; i < c.length; i++) c[i] -= at;
            Pinyin.Syl syl = syls.get(k);
            int e = exp[k];
            // o 3º tom que racha no fundo está certo, mesmo sem dar para medir
            if (creaky && k == n - 1 && e == 3) { res.add(new SylResult(syl, e, Grade.GOOD, "", c, 0, 0, 0)); measured++; continue; }
            ToneModel.Heard h = heard[k];
            if (h == null) { res.add(new SylResult(syl, e, k == lightHigh ? Grade.ROUGH : Grade.NONE, k == lightHigh ? LIGHT_HIGH : "", c, 0, 0, 0)); continue; }
            // 3º tom no fim: a voz desceu e rachou lá embaixo. O que se mede é só a descida, e parece um 4º
            boolean cracked = e == 3 && h.heard() == 4 && n > 1 && k == n - 1 && Syllables.creakyTail(f, rms, cuts[0][0], cuts[k][1], -1);
            Grade g = h.heard() != e && !cracked ? Grade.BAD : h.doubt() > ROUGH && !cracked ? Grade.ROUGH : Grade.GOOD;
            String why = g == Grade.GOOD ? "" : h.onlyHeight() ? (h.height() < 0 ? "ficou baixo" : "ficou alto") + NEIGHBOURS : heard(e, g == Grade.BAD ? h.heard() : h.rival());
            res.add(new SylResult(syl, e, g, g == Grade.ROUGH ? "quase: " + why : why, c, g == Grade.BAD ? h.heard() : h.rival(), h.doubt(), h.height()));
            if (g == Grade.BAD) all = false;
            // a sílaba leve logo depois
            else if ((e == 1 || e == 4) && k + 1 < n && syls.get(k + 1).tone() == 5 && seg[k + 1].length >= LIGHT_POINTS && median(seg[k + 1]) - median(seg[k]) > LIGHT_ABOVE * tol) lightHigh = k + 1;
        }
        return new Result(all, res, med, voiced, checked, measured, size);
    }

    /** a linha estica ou encolhe no máximo até aqui */
    static final double SMALLEST = 0.55, LARGEST = 1.7;
    /** a favor do tamanho dos moldes (em semitons²): quem se mexeu pouco diz pouco sobre isso */
    private static final double PRIOR = 25;

    /**
     * Quanto a pessoa varia a voz, em relação aos moldes dos tons que ela fez; 0 = não deu para saber. Uns falam quase reto e
     * outros exageram, e o tom é o mesmo: sem isto a linha de quem varia pouco passava longe do molde, e o mod dizia "certo".
     * Só o 1º tom, que não se mexe, não diz nada.
     */
    private static double size(double[][] curve, ToneModel.Heard[] heard) {
        if (Arrays.stream(heard).noneMatch(h -> h != null && h.heard() > 1)) return 0;
        int n = curve.length, c = 0;
        double[] x = new double[n * P], y = new double[n * P];
        for (int k = 0; k < n; k++) {
            if (heard[k] == null || heard[k].heard() == ToneModel.FLAT) continue;
            double[] v = resample(curve[k], P);
            for (int i = 0; i < P; i++) { x[c] = MOLD[heard[k].heard()][pos(k, n)][i] + decline(k, n); y[c++] = v[i]; }
        }
        // quanto uma se espalha sobre quanto a outra se espalha; pela inclinação, uma voz certa de forma diferente saía "pequena" e a linha voava
        double mx = mean(Arrays.copyOf(x, c)), my = mean(Arrays.copyOf(y, c)), xx = PRIOR, yy = PRIOR;
        for (int i = 0; i < c; i++) { xx += (x[i] - mx) * (x[i] - mx); yy += (y[i] - my) * (y[i] - my); }
        return Math.max(SMALLEST, Math.min(LARGEST, Math.sqrt(yy / xx)));
    }

    /**
     * A altura do registro que põe as curvas em cima dos moldes; NaN = nenhuma sílaba serve. size = 0: só pelas certas. Senão,
     * por todas, descontando o quanto cada uma ficou alta ou baixa: a que está errada não pode cair em cima do molde dela.
     */
    private static double register(double[][] curve, int[] exp, ToneModel.Heard[] heard, double size) {
        int n = exp.length;
        double[] v = new double[n]; int c = 0;
        for (int k = 0; k < n; k++) {
            if (heard[k] == null || size == 0 && heard[k].heard() != exp[k]) continue;
            v[c++] = height(curve[k], exp[k], pos(k, n)) - decline(k, n) - (size == 0 || n == 1 ? 0 : heard[k].height() / size);
        }
        return c == 0 ? Double.NaN : median(Arrays.copyOf(v, c));
    }
}
