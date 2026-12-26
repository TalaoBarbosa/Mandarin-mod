package com.tales.mandarimcraft.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Onde começa e acaba cada sílaba, pela voz. Quem está aprendendo fala "gōng zuò… tái", com pausas de tamanhos
 * diferentes: dividir o tempo em partes iguais (como era antes) punha duas sílabas numa só e deixava a outra com 0,05 s
 * de voz, e o mod dizia "não subiu" para um 2º tom que ele nem tinha olhado.
 *
 * Procura os cortes de menor custo (programação dinâmica). Custa cortar no meio de um som contínuo: pouco se a sílaba
 * seguinte começa com m, n, l, r, w, y ou vogal (a voz nem para), bastante se começa com consoante surda, e menos onde o
 * volume afunda. Custa deixar uma pausa dentro de uma sílaba (menos no 3º tom, em que a voz falha no fundo). E custa uma
 * sílaba com voz muito mais comprida ou mais curta que as outras: conta o tempo com voz, a pausa não conta.
 */
public final class Syllables {
    private Syllables() {}

    static final double DUR = 1.0, SONORANT = 0.5, CONSONANT = 1.8, LOUD = 1.0, PAUSE = 3.0, HINT = 0.12, HINT_MAX = 1.5;
    /** deixar um trecho de voz de fora da palavra (ele falou outra coisa antes ou depois); um pedacinho de voz custa menos */
    static final double LEFT_OUT = 2.0, LEFT_OUT_SHORT = 0.5;
    /** sem voz mas com som (a voz rachando no fundo do 3º tom e no fim do 4º): não é pausa de verdade, custa esta parte */
    static final double CREAK = 0.5;
    /** uma pausa deste tamanho (em quadros de 10 ms) já é pausa inteira; até MINI não é pausa, é falha da medida */
    static final int FULL_PAUSE = 10, MINI = 2;
    /** ao vivo ainda não se sabe o ritmo da pessoa: quadros com voz de uma sílaba comum */
    static final double LIVE_UNIT = 24;
    /** na dúvida (até isto de custo a mais) já é a sílaba seguinte: tarde demais, o começo dela saía na caixa de trás e pulava */
    static final double LIVE_MORE = 0.6;
    /** a sílaba neutra dura mais ou menos isto das outras */
    static final double NEUTRAL = 0.65;
    /** menos quadros com voz que isto não é uma sílaba */
    static final int MIN = 5;

    /**
     * o trecho com voz de cada sílaba, [começo, fim) em quadros (vazio se não sobrou voz para ela), e o custo da divisão;
     * creaky = a última saiu rouca ou sussurrada: há som, mas quase nada com altura que se meça
     */
    public record Split(int[][] syl, double cost, boolean creaky) {
        Split(int[][] syl, double cost) { this(syl, cost, false); }
    }

    /**
     * O 3º tom no fim da palavra costuma ir tão fundo que a voz racha: é o jeito certo, e acontece com 1 em cada 5
     * nativos. A sílaba leve do fim (o 子 de 绳子) às vezes sai só sussurrada. Sobra som sem altura; quem só olha a voz não vê
     * sílaba ali, e a anterior era cortada em duas. Vale se depois da voz há tantos quadros com som (TAIL_LOUD do volume mais
     * alto) e algum bem mais forte (TAIL_PEAK).
     */
    static final int TAIL = 12;
    static final double TAIL_LOUD = 0.12, TAIL_PEAK = 0.2, CREAKY = 0.5;

    /** depois do fim da voz (end) ainda há bastante som rouco? from = o começo da palavra; to = até onde o reconhecedor a ouviu (-1 = não sabe) */
    static boolean creakyTail(double[] f, double[] rms, int from, int end, int to) {
        double max = 0, peak = 0;
        for (int i = from; i < end; i++) max = Math.max(max, rms[i]);
        int c = 0;
        for (int i = end, still = 0; i < f.length && f[i] <= 0 && (i < to || still <= FULL_PAUSE); i++) {   // fora da palavra, depois de um silêncio, já é a respiração
            if (rms[i] < TAIL_LOUD * max) { still++; continue; }
            c++; still = 0;
            if (i > end + 2) peak = Math.max(peak, rms[i]);
        }
        return c >= TAIL && peak >= TAIL_PEAK * max;
    }

    /** os trechos com voz, [começo, fim), separados por pausas maiores que MINI */
    static List<int[]> runs(double[] f) {
        List<int[]> r = new ArrayList<>();
        int s = -1, last = -1;
        for (int i = 0; i < f.length; i++) if (f[i] > 0) {
            if (s < 0) s = i;
            else if (i - last > MINI + 1) { r.add(new int[]{s, last + 1}); s = i; }
            last = i;
        }
        if (s >= 0) r.add(new int[]{s, last + 1});
        return r;
    }

    /** quantos trechos de voz separados há na fala; pedacinhos curtos ou bem mais fracos que o resto (eco, ruído) não contam */
    public static int voices(double[] f, double[] rms) {
        double max = 0;
        for (int i = 0; i < f.length; i++) if (f[i] > 0) max = Math.max(max, rms[i]);
        int c = 0;
        for (int[] r : runs(f)) {
            double p = 0;
            for (int i = r[0]; i < r[1]; i++) p = Math.max(p, rms[i]);
            if (r[1] - r[0] >= MIN && p >= 0.1 * max) c++;
        }
        return c;
    }

    /**
     * Acha a palavra na gravação e divide em sílabas. from/to (em quadros; -1 = não sabe) é onde o reconhecedor diz que ela
     * está. Ele erra quando a pessoa faz pausas: ouve "黑曜石" só na primeira sílaba e outras palavras no resto. Então o
     * trecho pode crescer para os lados quando isso explica melhor a voz.
     * @param hint começo de cada sílaba segundo o reconhecedor, em quadros (NaN = não sabe); pode ser null
     */
    public static Split find(double[] f, double[] rms, int from, int to, List<Pinyin.Syl> syls, double[] hint) {
        List<int[]> runs = runs(f);
        int n = syls.size(), m = runs.size();
        if (n == 0 || m == 0) return new Split(new int[n][2], 0);
        // os trechos com voz que o reconhecedor deu para a palavra (encostou já conta)
        int lo = -1, hi = -1;
        if (from < 0 || to <= from) { lo = 0; hi = m - 1; }
        else for (int r = 0; r < m; r++) if (runs.get(r)[1] > from && runs.get(r)[0] < to) { if (lo < 0) lo = r; hi = r; }
        if (lo < 0) return new Split(new int[n][2], 0);
        boolean faint = n > 1 && (syls.get(n - 1).tone() == 3 || syls.get(n - 1).tone() == 5);
        Split best = null;
        for (int i = lo; i >= 0; i--) {
            for (int j = hi; j < m; j++) {
                int a = runs.get(i)[0], b = runs.get(j)[1];
                Split s = split(f, rms, a, b, syls, hint);
                double out = 0;
                for (int r = 0; r < m; r++) if (r < i || r > j) out += runs.get(r)[1] - runs.get(r)[0] >= 10 ? LEFT_OUT : LEFT_OUT_SHORT;
                if (best == null || s.cost + out < best.cost) best = new Split(s.syl, s.cost + out);
                // a voz toda é das outras sílabas, e a última é o som rouco que vem depois (se ela começa sem voz: em nǎi a voz continua)
                if (!faint || Pinyin.sonorantStart(syls.get(n - 1).base()) || !creakyTail(f, rms, a, b, to)) continue;
                s = split(f, rms, a, b, syls.subList(0, n - 1), null);
                if (s.cost + out + CREAKY >= best.cost) continue;
                int[][] all = Arrays.copyOf(s.syl, n);
                all[n - 1] = new int[]{b, b};
                best = new Split(all, s.cost + out + CREAKY, true);
            }
        }
        if (!faint || best.creaky) return best;
        // sobrou um fiapo de voz antes de rachar
        int[] last = best.syl[n - 1]; int voiced = 0;
        for (int i = last[0]; i < last[1]; i++) if (f[i] > 0) voiced++;
        return new Split(best.syl, best.cost, voiced > 0 && voiced < ToneCheck.MIN_POINTS && creakyTail(f, rms, best.syl[0][0], last[1], to));
    }

    /** divide [a, b) em n sílabas */
    public static Split split(double[] f, double[] rms, int a, int b, List<Pinyin.Syl> syls, double[] hint) {
        if (syls.isEmpty() || b <= a) return new Split(new int[syls.size()][2], 0);
        Costs c = new Costs(f, rms, a, b);
        double weights = 0;
        for (Pinyin.Syl s : syls) weights += weight(s);
        Path p = new Path(c, syls, Math.max(1, c.voiced[c.len] / weights), hint, false);
        return new Split(p.back(syls.size()), p.best[syls.size()][c.len]);
    }

    /**
     * Enquanto a pessoa fala: as sílabas até agora (de 1 até todas; a última pode estar no meio). O ritmo dela ainda não
     * se sabe, então vale um ritmo comum (LIVE_UNIT), e a última sílaba pode estar curta de graça.
     */
    public static int[][] soFar(double[] f, double[] rms, int a, int b, List<Pinyin.Syl> syls) {
        if (syls.isEmpty() || b <= a) return new int[0][];
        Costs c = new Costs(f, rms, a, b);
        if (c.voiced[c.len] == 0) return new int[0][];
        Path p = new Path(c, syls, LIVE_UNIT, null, true);
        int k = 1;
        for (int i = 2; i <= syls.size(); i++) if (p.best[i][c.len] < p.best[k][c.len] + LIVE_MORE) k = i;
        return p.back(k);
    }

    /** as contas que não dependem de onde se corta */
    private static final class Costs {
        final double[] f, rms;
        final int a, b, len;
        /** quadros com voz antes de i; o 1º quadro com voz a partir de i */
        final int[] voiced, next;
        /** custo das pausas que já terminaram antes de i */
        final double[] pauses;

        Costs(double[] f, double[] rms, int a, int b) {
            this.f = f; this.rms = rms; this.a = a; this.b = b; len = b - a;
            voiced = new int[len + 1]; next = new int[len + 1]; pauses = new double[len + 1];
            double max = 0, low = 0;
            for (int i = a; i < b; i++) max = Math.max(max, rms[i]);
            int gap = 0;
            for (int i = 0; i < len; i++) {
                boolean voice = f[a + i] > 0;
                voiced[i + 1] = voiced[i] + (voice ? 1 : 0);
                pauses[i + 1] = pauses[i];
                if (!voice) { low = gap++ == 0 ? rms[a + i] : Math.min(low, rms[a + i]); continue; }
                // o ponto mais fraco da pausa: em silêncio (menos de 5% do volume) ela vale inteira; com som (mais de 20%), só CREAK
                if (gap > MINI && voiced[i] > 0) pauses[i + 1] += PAUSE * Math.min(1, gap / (double) FULL_PAUSE) * Math.max(CREAK, Math.min(1, 1 - (1 - CREAK) * (low / max - 0.05) / 0.15));
                gap = 0;
            }
            next[len] = len;
            for (int i = len - 1; i >= 0; i--) next[i] = f[a + i] > 0 ? i : next[i + 1];
        }

        /** o custo de a sílaba s começar no quadro i */
        double cut(int i, Pinyin.Syl s, double hint) {
            double c = Double.isNaN(hint) ? 0 : Math.min(HINT_MAX, HINT * Math.abs(i - hint));
            if (i >= b || f[i] <= 0 || f[i - 1] <= 0) return c;   // numa pausa: de graça
            double max = 0;
            for (int k = Math.max(a, i - 12); k < Math.min(b, i + 12); k++) max = Math.max(max, rms[k]);
            return c + (Pinyin.sonorantStart(s.base()) ? SONORANT : CONSONANT) + LOUD * (max <= 0 ? 0 : rms[i] / max);
        }
    }

    /** a programação dinâmica: best[k][i] = menor custo das k primeiras sílabas ocupando os i primeiros quadros */
    private static final class Path {
        final Costs c;
        final double[][] best;
        final int[][] from;

        Path(Costs c, List<Pinyin.Syl> syls, double unit, double[] hint, boolean live) {
            this.c = c;
            int n = syls.size(), len = c.len;
            best = new double[n + 1][len + 1]; from = new int[n + 1][len + 1];
            for (double[] r : best) Arrays.fill(r, Double.MAX_VALUE);
            best[0][0] = 0;
            double[] dur = new double[c.voiced[len] + 1];
            for (int k = 1; k <= n; k++) {
                Pinyin.Syl s = syls.get(k - 1);
                double pause = s.tone() == 3 ? 0.4 : 1;
                for (int v = 0; v < dur.length; v++) dur[v] = duration(v, unit * weight(s));
                for (int i = k == n ? len : 1; i <= len; i++) {
                    boolean last = i == len && (live || k == n);
                    double cut = last ? 0 : c.cut(c.a + i, syls.get(k), hint == null ? Double.NaN : hint[k]);
                    for (int j = 0; j < i; j++) {
                        if (best[k - 1][j] == Double.MAX_VALUE) continue;
                        int v = c.voiced[i] - c.voiced[j];
                        // ao vivo, a sílaba que ele está dizendo agora ainda pode crescer: estar curta não custa
                        double d = live && last && v < unit * weight(s) ? v < 2 ? 1 : 0 : dur[v];
                        // a pausa antes do 1º quadro com voz é a passagem entre as sílabas: não conta
                        double inside = c.next[j] < i ? c.pauses[i] - c.pauses[c.next[j] + 1] : 0;
                        double t = best[k - 1][j] + cut + d + inside * pause;
                        if (t < best[k][i]) { best[k][i] = t; from[k][i] = j; }
                    }
                }
            }
        }

        /** o trecho com voz de cada uma das k primeiras sílabas, com elas ocupando tudo */
        int[][] back(int k) {
            int[][] out = new int[k][2];
            for (int end = c.len; k >= 1; k--) {
                int st = from[k][end], s = c.a + st, e = c.a + end;
                while (s < e && c.f[s] <= 0) s++;
                while (e > s && c.f[e - 1] <= 0) e--;
                out[k - 1][0] = s; out[k - 1][1] = e;
                end = st;
            }
            return out;
        }
    }

    private static double weight(Pinyin.Syl s) { return s.tone() == 5 ? NEUTRAL : 1; }

    private static double duration(int voiced, double want) {
        if (voiced < MIN) return 6 + (MIN - voiced);
        double r = Math.log(voiced / want);
        return DUR * r * r;
    }
}
