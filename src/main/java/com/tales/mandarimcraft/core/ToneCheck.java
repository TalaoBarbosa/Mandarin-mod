package com.tales.mandarimcraft.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Confere se cada sílaba saiu no tom esperado, pela curva da voz.
 *
 * Não depende de quão agudo ou grave a pessoa falou (nem de calibração): no jogo a mesma pessoa fala uma palavra
 * gritando e a seguinte baixinho, e a altura média muda mais de uma oitava de uma tentativa para a outra. O que vale é
 *  - a FORMA da curva de cada sílaba (reta, sobe, desce e sobe, cai), comparada com moldes medidos em gravações de
 *    nativos, cada molde colocado na altura que melhor encaixa;
 *  - a ALTURA de cada sílaba em relação às outras da mesma palavra: o "registro" da fala sai das sílabas cuja forma
 *    bate com o tom pedido (as âncoras), e as regras de altura são aplicadas em volta dele, descontando que a voz de
 *    qualquer pessoa desce um pouco ao longo da frase.
 * Palavra de uma sílaba só tem forma: vale o molde que encaixa melhor.
 *
 * Medido com 7.700 palavras ditas por nativos (pesando os tons das palavras do mod): 96% das certas passam, e 79% das
 * trocas de um tom são pegas; as mesmas vozes a 125 Hz, 96% e 77%. Com as 115 pronúncias que vêm no mod, 98 a 99% passam
 * (voz normal, baixa ou com pausas) e 85% das trocas são pegas. Quem mexer aqui roda NativosTest e TonsDeNativosTest: uma
 * regra que pega mais erro quase sempre recusa mais gente que falou certo, e perder o item falando certo é o pior.
 */
public final class ToneCheck {
    private ToneCheck() {}

    public static final class Feats {
        public double head, tail, mn, mx, rng, imn, imx, rise, fall, dip, level;
        /** queda medida no contorno inteiro (sem cortar o começo vozeado): ajuda no 4º tom depois de m, n, l, w… */
        public double fallFull, imxFull;
        public int n;
        /** a curva alisada da sílaba inteira, em semitons em relação à referência da conta (para desenhar) */
        public double[] curve;
    }

    /** NONE = não conferido (neutro, livre) ou sem voz para medir; BAD = errado; ROUGH = aceito, mas não saiu limpo; GOOD = certo */
    public enum Grade { NONE, BAD, ROUGH, GOOD }

    /**
     * Uma sílaba.
     * curve = a voz, em semitons acima ou abaixo do registro da palavra (vazia se não deu para medir, ou se o 3º tom saiu
     * rouco de tão fundo);
     * shape = quanto a curva foge do molde do tom pedido (desvio em semitons, com o molde na melhor altura);
     * rival / rivalShape = o outro tom cujo molde encaixa melhor, e quanto foge dele;
     * height = quanto a sílaba ficou acima (+) ou abaixo (−) de onde devia, em relação às outras sílabas.
     */
    public record SylResult(Pinyin.Syl syl, int expected, Grade grade, String why, double[] curve, double shape, int rival, double rivalShape, double height) {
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
     * checked / measured = quantas sílabas têm tom para conferir, e em quantas deu para medir a voz.
     */
    public record Result(boolean ok, List<SylResult> syls, double medianHz, int voiced, int checked, int measured) {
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
            for (SylResult s : syls) {
                if (!s.checked()) continue;
                if (b.length() > 0) b.append("; ");
                b.append(Pinyin.mark(s.syl().base(), s.syl().tone()));
                if (s.unmeasured() || s.curve().length == 0) { b.append(s.unmeasured() ? " sem medida" : " rouca"); continue; }
                b.append(String.format(java.util.Locale.ROOT, " forma %.1f (tom %d: %.1f) altura %+.1f, %d pontos, de %+.1f a %+.1f",
                        s.shape(), s.rival(), s.rivalShape(), s.height(), s.curve().length, s.curve()[0], s.curve()[s.curve().length - 1]));
            }
            return b.toString();
        }
    }

    static double st(double hz, double ref) { return 12 * Math.log(hz / ref) / Math.log(2); }

    // ------------------------------------------------------------ moldes

    /** pontos de cada molde */
    static final int P = 9;
    /**
     * A curva média de cada tom nas gravações de nativos, em semitons em relação ao registro da palavra:
     * MOLD[tom][posição][ponto], posição 0 = palavra de uma sílaba, 1 = última sílaba, 2 = sílaba do meio.
     * O 2º tom começa baixo e só sobe na segunda metade; o 3º desce e sobe; o 4º do fim da palavra cai menos.
     */
    static final double[][][] MOLD = {
            {},
            {{4.3, 4.1, 4.0, 4.0, 4.0, 4.0, 3.8, 3.7, 3.9}, {3.9, 4.0, 4.0, 4.0, 4.0, 3.9, 3.9, 4.0, 4.1}, {2.8, 2.6, 2.6, 2.5, 2.5, 2.5, 2.4, 2.2, 2.0}},
            {{-4.0, -4.3, -4.4, -4.1, -3.4, -1.9, 0.4, 2.4, 3.6}, {-2.7, -3.7, -3.9, -3.7, -3.2, -2.0, -0.5, 1.3, 2.6}, {-2.8, -3.0, -2.9, -2.6, -2.0, -1.1, 0.3, 1.9, 3.1}},
            {{-2.5, -3.9, -4.7, -5.4, -5.9, -5.6, -4.2, -1.4, 0.0}, {-2.4, -3.8, -5.0, -5.4, -5.5, -5.0, -3.8, -1.9, -0.8}, {-1.9, -3.0, -3.9, -4.5, -5.0, -4.8, -4.0, -2.8, -2.2}},
            {{4.2, 3.9, 3.4, 2.4, 1.5, 0.2, -0.9, -1.4, -1.9}, {2.4, 2.3, 2.5, 2.4, 2.0, 1.3, 0.3, -0.6, -1.4}, {4.8, 4.3, 3.6, 2.7, 1.3, 0.1, -1.2, -2.1, -2.7}},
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

    /** encaixa o molde do tom na curva (P pontos): devolve {a altura que melhor encaixa, o desvio que sobra} */
    static double[] fit(double[] c, int tone, int pos) {
        double[] m = MOLD[tone][pos];
        double off = 0;
        for (int i = 0; i < P; i++) off += c[i] - m[i];
        off /= P;
        double s = 0;
        for (int i = 0; i < P; i++) { double x = c[i] - m[i] - off; s += x * x; }
        return new double[]{off, Math.sqrt(s / P)};
    }

    static double median(double[] v) {
        double[] a = v.clone();
        Arrays.sort(a);
        return a.length % 2 == 1 ? a[a.length / 2] : (a[a.length / 2 - 1] + a[a.length / 2]) / 2;
    }

    private static String like(int tone) {
        return switch (tone) {
            case 1 -> "ficou reto (como 1º tom)";
            case 2 -> "subiu (como 2º tom)";
            case 3 -> "desceu e subiu (como 3º tom)";
            default -> "caiu (como 4º tom)";
        };
    }

    /** palavra de uma sílaba: o molde pedido pode fugir da curva até isto a mais que o melhor dos outros três */
    static final double SINGLE_MARGIN = 0.6;
    /**
     * 4º tom que cai pouco: o molde reto do 1º pode encaixar melhor, mas se a curva foge do molde do 4º menos que isto ela
     * caiu, e no desenho está em cima dele: vale. Voz reta foge dele 2 semitons ou mais.
     */
    static final double FALLS = 1.7;
    /**
     * 2º tom sozinho: nos nativos a voz desce um pouco antes de subir, e o molde do 3º pode encaixar melhor (era assim em 1
     * de cada 4). Mas o 2º acaba bem mais agudo do que começou, e o 3º só volta para perto do começo: se acabou tantos
     * semitons acima, a folga para o molde do 3º é maior.
     */
    static final double ENDS_ABOVE = 2.5, SECOND_MARGIN = 1.3;
    /** com outras sílabas: uma sílaba cuja forma está até isto do melhor molde serve de âncora do registro */
    static final double ANCHOR_MARGIN = 0.8;
    /** com outras sílabas: passou nas regras, mas outro molde encaixa melhor por mais que isto: não vale */
    static final double VETO = 2.0;
    /** as regras de altura (fits) foram ajustadas com a referência um pouco acima do registro */
    static final double UP = 1.0;
    /** passou, mas outro molde encaixa melhor por mais que isto: "raspando" */
    static final double ROUGH_MARGIN = 0.3;
    /**
     * com outras sílabas: a sílaba pode ficar até isto (semitons) acima ou abaixo de onde devia em relação às outras.
     * Entre 3,5 e 5 os mesmos nativos passam; com 3,5 mais trocas são pegas.
     */
    static final double HEIGHT_MAX = 3.5;
    /** passou, mas ficou mais que isto fora da altura: "raspando" */
    static final double ROUGH_HEIGHT = 2.5;
    /** o 2º tom que começa baixo só é tomado por 3º se outro molde encaixa melhor por mais que isto: depois de um 1º ou de um 4º tom ele começa baixo mesmo */
    static final double LOW_SECOND = 1.0;
    /** 3º tom no meio da palavra é baixo e quase reto: se está mesmo baixo (média abaixo disto), a forma não o deixa "raspando" */
    static final double DEEP = -2.5;
    /**
     * A voz desce sozinha ao longo da frase: tantos semitons por sílaba em volta do meio dela, até DECLINE_MAX no total.
     * Sem descontar isso, mais da metade das palavras de 4 sílabas ditas por nativos era recusada.
     */
    static final double DECLINE = 1.2, DECLINE_MAX = 3.6;
    /**
     * Uma sílaba com tom e, depois, uma neutra (木头): sozinha, a primeira não tem com que comparar a altura, mas a neutra
     * mostra. Depois de um 3º tom ela sai mais aguda; se saiu tantos semitons mais grave, o 3º não ficou baixo. Depois de
     * um 1º ou 4º ela sai bem mais grave.
     */
    static final double LIGHT_BELOW = 4, LIGHT_ABOVE = 2;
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

    public static Feats feats(double[] segHz, double ref, String base) {
        if (segHz.length < 5) return null;
        Feats F0 = new Feats();
        double[] c = new double[segHz.length];
        for (int i = 0; i < c.length; i++) c[i] = st(segHz[i], ref);
        c = longestRun(c);
        if (c.length < 5) return null;
        c = smooth(c);
        F0.curve = c;
        {
            int nn = c.length, qq = Math.max(2, nn / 5), im = 0;
            for (int i = 0; i < Math.max(2, (int) (nn * 0.6)); i++) if (c[i] > c[im]) im = i;
            F0.fallFull = c[im] - mean(c, nn - qq, nn); F0.imxFull = (double) im / (nn - 1);
        }
        double a = Pinyin.sonorantStart(base) ? 0.25 : 0.1;
        double[] core = Arrays.copyOfRange(c, (int) (c.length * a), c.length);
        if (core.length < 4) core = c;
        int n = core.length, q = Math.max(2, n / 5);
        Feats F = F0;
        F.n = n;
        F.head = mean(core, 0, q); F.tail = mean(core, n - q, n);
        int imn = 0, imx = 0;
        for (int i = 1; i < n; i++) { if (core[i] < core[imn]) imn = i; if (core[i] > core[imx]) imx = i; }
        F.mn = core[imn]; F.mx = core[imx]; F.rng = F.mx - F.mn;
        F.imn = (double) imn / (n - 1); F.imx = (double) imx / (n - 1);
        double minEarly = Double.MAX_VALUE, maxEarly = -Double.MAX_VALUE;
        for (int i = 0; i < Math.max(2, (int) (n * 0.7)); i++) minEarly = Math.min(minEarly, core[i]);
        for (int i = 0; i < Math.max(2, (int) (n * 0.6)); i++) maxEarly = Math.max(maxEarly, core[i]);
        F.rise = F.tail - minEarly; F.fall = maxEarly - F.tail;
        F.dip = Math.min(F.head, F.tail) - F.mn;
        F.level = mean(core, 0, n);
        return F;
    }

    /** a voz acaba bem mais aguda do que começou? */
    private static boolean endsAbove(double[] c) { double[] r = resample(c, P); return r[P - 1] - Math.max(r[0], r[1]) >= ENDS_ABOVE; }

    static double mean(double[] a, int s, int e) { double t = 0; for (int i = s; i < e; i++) t += a[i]; return t / Math.max(1, e - s); }

    /**
     * A sílaba é compatível com o tom e? null = sim; senão, o que saiu.
     * @param fin última sílaba da palavra
     * @param nextNeutral a próxima sílaba é neutra (石头, 绳子): aí o 2º tom continua subindo nela e pode começar baixo
     * @param gap quanto o molde pedido encaixa pior que o melhor dos outros (negativo = é o que melhor encaixa)
     * @param tol maior que 1 deixa mais leniente
     */
    static String fits(int e, Feats F, boolean fin, boolean nextNeutral, double gap, double tol) {
        if (e == 0 || e == 5 || F == null) return null;
        double m = tol * (fin ? 1.0 : 1.35);
        double lv = F.level, rise = F.rise, fall = F.fall, dip = F.dip, imn = F.imn, imx = F.imx, mn = F.mn, rng = F.rng, head = F.head, tail = F.tail;
        switch (e) {
            case 1 -> {
                if (rise > 3.0 * m && imx > 0.6) return "subiu (como 2º tom)";
                if (fall > 4.0 * m && imn > 0.6) return "caiu (como 4º tom)";
                if (dip > 3.0 * m) return "afundou (como 3º tom)";
                if (lv < -3.5 * tol) return "ficou baixo";
                return null;
            }
            case 2 -> {
                if (mn < -5.5 * tol && imn > 0.25 && imn < 0.8 && dip > 1.5 * m) return "afundou (como 3º tom)";
                if (!nextNeutral && gap > LOW_SECOND * tol && tail < -1.5 * tol && lv < -2.5 * tol) return "ficou baixo (como 3º tom)";
                if (rise >= 1.5 / m && imx > 0.5) return null;
                if (fall > 2.5 * m && imx < 0.4) return "caiu (como 4º tom)";
                return fin ? "não subiu" : null;
            }
            case 3 -> {
                if (mn <= -5.0 / tol && imn > 0.15) return null;  // um ponto bem baixo (e não só no começo) define o 3º tom
                if (rise >= 2.5 * m && imx > 0.6 && tail >= -0.5 && dip < 1.5) return "subiu (como 2º tom)";
                if (lv <= -2.5 / tol || mn <= -4.0 / tol || (dip >= 1.5 / m && imn >= 0.15 && imn <= 0.85)) return null;
                if (fall > 2.5 * m && imx < 0.4 && head > 1.0) return "caiu do alto (como 4º tom)";
                if (rng < 2.5 && lv > 0.5) return "ficou alto e reto (como 1º tom)";
                return fin ? "não ficou baixo" : null;
            }
            case 4 -> {
                if (fall >= 1.5 / m && imx < 0.6) return null;
                if (F.fallFull >= 2.0 / m && F.imxFull < 0.6) return null;
                if (rise > 1.5 * m && imx > 0.6) return "subiu (como 2º tom)";
                if (head - tail >= 1.0 / m || fall >= 1.0 / m) return null;
                return "não caiu";
            }
            default -> { return null; }
        }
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
            for (int i = 0; i < n; i++) res.add(new SylResult(syls.get(i), exp[i], Grade.NONE, "", new double[0], 0, 0, 0, 0));
            return new Result(true, res, med, 0, checked, 0);
        }

        // 1) a curva de cada sílaba (em semitons sobre a mediana da fala) e como cada molde encaixa nela
        double[][] seg = new double[n][], curve = new double[n][];
        double[] off = new double[n], mine = new double[n], rivalFit = new double[n];
        int[] rival = new int[n];
        boolean[] has = new boolean[n];
        int measured = 0;
        for (int k = 0; k < n; k++) {
            int s = cuts[k][0], e = cuts[k][1], L = e - s;
            // emendada na sílaba do lado: a ponta é a passagem de um tom para o outro, não conta
            int s2 = s + (k > 0 && s - cuts[k - 1][1] <= 1 ? (int) (L * TRIM_IN) : 0), e2 = e - (k < n - 1 && cuts[k + 1][0] - e <= 1 ? (int) (L * TRIM_OUT) : 0);
            double loud = 0;
            for (int i = s; i < e; i++) loud = Math.max(loud, rms[i]);
            int cnt = 0;
            double[] c0 = new double[Math.max(0, e2 - s2)];
            for (int i = s2; i < e2; i++) if (f[i] > 0 && rms[i] >= OWN_FLOOR * loud) c0[cnt++] = f[i];
            seg[k] = Arrays.copyOf(c0, cnt);
            Feats F = cnt < MIN_POINTS ? null : feats(seg[k], med, syls.get(k).base());
            curve[k] = F == null ? new double[0] : F.curve;
            if (F == null || exp[k] < 1 || exp[k] > 4) continue;
            double[] c = resample(F.curve, P);
            rivalFit[k] = Double.MAX_VALUE;
            for (int t = 1; t <= 4; t++) {
                double[] ft = fit(c, t, pos(k, n));
                if (t == exp[k]) { off[k] = ft[0] - decline(k, n); mine[k] = ft[1]; }
                else if (ft[1] < rivalFit[k]) { rivalFit[k] = ft[1]; rival[k] = t; }
            }
            if (creaky && k == n - 1) continue;
            has[k] = true; measured++;
        }

        // 2) o registro da fala: a altura que põe os moldes das âncoras em cima das curvas delas
        int anchors = 0;
        double[] votes = new double[measured];
        for (int k = 0, i = 0; k < n; k++) if (has[k] && mine[k] - rivalFit[k] <= ANCHOR_MARGIN * tol) { votes[i++] = off[k]; anchors++; }
        if (anchors == 0) for (int k = 0, i = 0; k < n; k++) if (has[k]) { votes[i++] = off[k]; anchors++; }   // nenhuma forma bate: vale a de todas
        double reg = anchors == 0 ? 0 : median(Arrays.copyOf(votes, anchors));
        double ref = med * Math.pow(2, (reg + UP) / 12);

        // 3) o veredito de cada sílaba
        boolean all = true;
        int lightHigh = -1;
        for (int k = 0; k < n; k++) {
            double[] c = curve[k].clone();
            double at = reg + decline(k, n);
            for (int i = 0; i < c.length; i++) c[i] -= at;   // para desenhar: em relação ao registro da palavra
            // o 3º tom que racha no fundo está certo, mesmo sem dar para medir
            if (creaky && k == n - 1 && exp[k] == 3) { res.add(new SylResult(syls.get(k), exp[k], Grade.GOOD, "", c, 0, 0, 0, 0)); measured++; continue; }
            if (!has[k]) { res.add(new SylResult(syls.get(k), exp[k], k == lightHigh ? Grade.ROUGH : Grade.NONE, k == lightHigh ? LIGHT_HIGH : "", c, 0, 0, 0, 0)); continue; }
            double gap = mine[k] - rivalFit[k];
            String why;
            Feats F = feats(seg[k], ref * Math.pow(2, decline(k, n) / 12), syls.get(k).base());
            boolean light = k + 1 < n && syls.get(k + 1).tone() == 5;
            if (n == 1) why = gap > (exp[k] == 2 && rival[k] == 3 && endsAbove(c) ? SECOND_MARGIN : SINGLE_MARGIN) * tol && !(exp[k] == 4 && mine[k] <= FALLS * tol) ? like(rival[k]) : null;
            else {
                why = fits(exp[k], F, k == n - 1, light, gap, tol);
                if (why == null && gap > VETO * tol) why = like(rival[k]);
                double up = off[k] - reg;
                // exagerar para o lado certo não é erro: 1º tom bem alto, 4º que cai de bem alto, 3º bem fundo
                boolean over = up > 0 ? exp[k] == 1 || exp[k] == 4 : exp[k] == 3;
                if (why == null && measured >= 2 && !over && Math.abs(up) > HEIGHT_MAX * tol) why = (up < 0 ? "ficou baixo" : "ficou alto") + NEIGHBOURS;
            }
            // 3º tom no fim: a voz desceu e rachou lá embaixo. O que se mede é só a descida, e parecia um 4º
            if (why != null && why.startsWith("caiu") && exp[k] == 3 && n > 1 && k == n - 1 && Syllables.creakyTail(f, rms, cuts[0][0], cuts[k][1])) why = null;
            // uma sílaba só para conferir, e a leve logo depois: a altura dela diz onde ficou a primeira
            double step = light && measured == 1 && seg[k + 1].length >= LIGHT_POINTS ? st(Pitch.median(seg[k + 1]), Pitch.median(seg[k])) : 0;
            if (why == null && exp[k] == 3 && step < -LIGHT_BELOW * tol) why = "não ficou baixo";
            double h = off[k] - reg;
            boolean roughShape = gap > ROUGH_MARGIN && !(n > 1 && exp[k] == 3 && F.level <= DEEP), roughHeight = n > 1 && measured >= 2 && Math.abs(h) > ROUGH_HEIGHT;
            Grade g = why != null ? Grade.BAD : roughShape || roughHeight ? Grade.ROUGH : Grade.GOOD;
            if (g == Grade.ROUGH) why = roughShape ? "quase " + like(rival[k]) : (h < 0 ? "um pouco baixo" : "um pouco alto") + NEIGHBOURS;
            res.add(new SylResult(syls.get(k), exp[k], g, why == null ? "" : why, c, mine[k], rival[k], rivalFit[k], off[k] - reg));
            if (g == Grade.BAD) all = false;
            else if ((exp[k] == 1 || exp[k] == 4) && step > LIGHT_ABOVE * tol) lightHigh = k + 1;
        }
        return new Result(all, res, med, voiced, checked, measured);
    }
}
