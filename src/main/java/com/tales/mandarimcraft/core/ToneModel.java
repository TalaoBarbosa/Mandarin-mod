package com.tales.mandarimcraft.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * O juiz de tons: de todas as sequências de tons possíveis, qual explica melhor a voz?
 *
 * Os nativos não dizem o 2º tom sempre igual: depois de um 1º ele começa alto, depois de um 4º começa lá embaixo, e antes
 * de outra sílaba quase não termina de subir. Aqui está a curva que 217 pessoas fazem em cada um desses casos, e quanto
 * cada uma foge dela (tons.txt; quem mede é ferramentas/tons/treina.py, e lá está explicado o modelo). Cada sequência é
 * comparada com a voz inteira de uma vez, na altura de fala em que ela encaixa melhor: por isso não há calibração, e a
 * altura de uma sílaba conta em relação às outras.
 *
 * Um tom diferente do pedido só ganha se explicar a voz melhor por mais que a folga dele. Assim, na dúvida, vale o pedido.
 */
final class ToneModel {
    private ToneModel() {}

    /** pontos de cada curva */
    static final int P = 9;
    /** o "tom" de quem não faz tom nenhum: a voz reta, em qualquer altura */
    static final int FLAT = 0;
    /** o 3º tom no meio da palavra é mesmo baixo e quase reto: nele só conta como reta a voz que ficou do meio para cima, em volta desta altura */
    private static final int HIGH_FLAT = 6;
    private static final double HIGH = 1.5;
    /** a sílaba leve que ficou acima da de trás não prova nada sobre ela: é assim que erra quem está aprendendo */
    private static final int HIGH_LIGHT = 7;
    /** quem exagera todos os tons: se a voz varia mais que isto (semitons), ela toda encolhe até caber */
    private static final double WIDEST = 13;
    /** a palavra de uma sílaba sai sempre igual: metade da folga basta. Frase com mais de LONG tem mais onde escorregar: cada sílaba a mais soma um quarto */
    private static final double ALONE = 0.5, EACH_MORE = 0.25;
    private static final int LONG = 4;
    /** a pausa até a sílaba do lado: emendada até 30 ms, curta até 120 ms, comprida */
    private static final int JOINED = 3, SHORT = 12;
    /** as alturas de fala a experimentar, em semitons em volta da mediana da voz */
    private static final double REACH = 12, STEP = 0.25;

    /** as curvas de que as outras são a soma; e, para cada tom e os casos acima, o inverso da covariância, a soma dele e o tamanho dela */
    private static final double[][] CURVES;
    private static final double[][][] INV = new double[8][][];
    private static final double[] WEIGHT = new double[8], SPREAD = new double[8];
    /** SLACK[pedido][ouvido] */
    private static final double[][] SLACK;

    static {
        try (InputStream in = ToneModel.class.getResourceAsStream("/mandarimcraft/tons.txt"); BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            CURVES = table(r, "curvas");
            for (int t = 0, n = size(r, "jeito"); t < n; t++) {
                SPREAD[t] = numbers(r)[0]; INV[t] = new double[P][];
                for (int i = 0; i < P; i++) { INV[t][i] = numbers(r); WEIGHT[t] += Arrays.stream(INV[t][i]).sum(); }
            }
            SLACK = table(r, "folgas");
        } catch (IOException e) { throw new ExceptionInInitializerError(e); }
    }

    private static int size(BufferedReader r, String title) throws IOException {
        String l = r.readLine();
        while (l.startsWith("#")) l = r.readLine();
        if (!l.startsWith(title + " ")) throw new IOException("tons.txt: esperava " + title + ", veio " + l);
        return Integer.parseInt(l.substring(title.length() + 1));
    }
    private static double[] numbers(BufferedReader r) throws IOException { return Arrays.stream(r.readLine().split(" ")).mapToDouble(Double::parseDouble).toArray(); }
    private static double[][] table(BufferedReader r, String title) throws IOException {
        double[][] t = new double[size(r, title)][];
        for (int i = 0; i < t.length; i++) t[i] = numbers(r);
        return t;
    }

    /**
     * Uma sílaba. tone = o tom escrito (5 = leve); asked = o que tem de sair (0 = qualquer um); sonorant = começa com som
     * vozeado; curve = P pontos da voz em semitons (null = sem medida); length = quadros com voz; pause = quadros até a próxima.
     */
    record Syl(int tone, int asked, boolean sonorant, double[] curve, int length, int pause) {
        boolean checked() { return tone != 5 && asked >= 1 && asked <= 4; }
    }

    /**
     * heard = o tom que a voz fez (o pedido, se passou; FLAT = nenhum);
     * rival = o outro tom que chegou mais perto, e doubt = quanto da folga ele gastou (até 0 = o pedido explica melhor; 1 = o limite);
     * height = quanto a sílaba ficou acima (+) ou abaixo (−) de onde o tom pedido estaria; onlyHeight = o desenho estava certo, o erro é esse.
     */
    record Heard(int heard, int rival, double doubt, double height, boolean onlyHeight) {}

    /** se a fala varia demais, quanto encolher a voz (1 = nada) */
    static double shrink(double[][] curves) {
        double[] v = Arrays.stream(curves).filter(c -> c != null).flatMapToDouble(Arrays::stream).sorted().toArray();
        if (v.length == 0) return 1;
        double r = v[(int) Math.round(0.95 * (v.length - 1))] - v[(int) Math.round(0.05 * (v.length - 1))];
        return r > WIDEST ? WIDEST / r : 1;
    }

    /** o que saiu em cada sílaba; null nas que não são conferidas ou não têm medida. tol maior que 1 = mais folga */
    static Heard[] judge(Syl[] s, double tol) {
        int n = s.length;
        double loose = tol * (n == 1 ? ALONE : 1 + EACH_MORE * Math.max(0, n - LONG));
        Heard[] out = new Heard[n];
        if (Arrays.stream(s).noneMatch(x -> x.curve != null)) return out;
        int[] said = best(s, loose);
        double reg = register(s, said);
        for (int k = 0; k < n; k++) {
            if (!s[k].checked() || s[k].curve == null) continue;
            // com as outras sílabas como saíram: quanto cada tom explica esta melhor que o pedido
            int e = s[k].asked, rival = e; double doubt = Double.NEGATIVE_INFINITY;
            int[] other = said.clone(); other[k] = e;
            double score = score(s, other);
            for (int t = 0; t <= 4; t++) {
                if (t == e || e == 1 && t == FLAT) continue;
                other[k] = t;
                double d = (score(s, other) - score) / (SLACK[e][t] * loose);
                if (d > doubt) { doubt = d; rival = t; }
            }
            int as = said[k] == e ? rival : said[k];
            double[] mine = term(s, k, said, e), his = term(s, k, said, as);
            // com a altura livre, o pedido encaixa tão bem quanto o ouvido: o que está errado é só a altura
            boolean only = n > 1 && mine[0] - mine[1] * mine[1] / mine[2] <= his[0] - his[1] * his[1] / his[2];
            out[k] = new Heard(said[k], rival, doubt, mine[1] / mine[2] - reg, only);
        }
        return out;
    }

    /** a melhor sequência (programação dinâmica), para cada altura que a fala pode ter. A sílaba sem medida fica no tom pedido */
    private static int[] best(Syl[] s, double loose) {
        int n = s.length;
        int[][] may = new int[n + 1][];
        for (int k = 0; k < n; k++) may[k] = s[k].tone == 5 ? new int[]{5} : !s[k].checked() ? new int[]{1, 2, 3, 4} : s[k].curve == null ? new int[]{s[k].asked} : new int[]{FLAT, 1, 2, 3, 4};
        may[n] = new int[]{0};
        // o que a sílaba k custa com o tom i, depois do tom p e antes do tom j: a − 2bh + wh², h = a altura da fala
        double[][][][][] cost = new double[n][][][][];
        int[] t = new int[n];
        for (int k = 0; k < n; k++) {
            int[] before = k == 0 ? may[n] : may[k - 1];
            cost[k] = new double[before.length][may[k].length][may[k + 1].length][];
            for (int p = 0; p < before.length; p++) for (int i = 0; i < may[k].length; i++) for (int j = 0; j < may[k + 1].length; j++) {
                if (k > 0) t[k - 1] = before[p];
                if (k + 1 < n) t[k + 1] = may[k + 1][j];
                double[] c = term(s, k, t, may[k][i]);
                if (s[k].checked() && may[k][i] != s[k].asked) c[0] += 2 * loose * SLACK[s[k].asked][may[k][i]];
                cost[k][p][i][j] = c;
            }
        }
        double top = Double.POSITIVE_INFINITY;
        int[] out = new int[n];
        for (double h = -REACH; h <= REACH; h += STEP) {
            double[][] sum = {new double[may[0].length]};   // sum[p][i] = o menor custo até a sílaba de trás, com ela em p e esta em i
            int[][][] from = new int[n][][];
            for (int k = 0; k < n; k++) {
                double[][] next = new double[may[k].length][may[k + 1].length];
                from[k] = new int[may[k].length][may[k + 1].length];
                for (int i = 0; i < next.length; i++) for (int j = 0; j < next[i].length; j++) {
                    next[i][j] = Double.POSITIVE_INFINITY;
                    for (int p = 0; p < sum.length; p++) {
                        double[] c = cost[k][p][i][j];
                        double v = sum[p][i] + c[0] - 2 * c[1] * h + c[2] * h * h;
                        if (v < next[i][j]) { next[i][j] = v; from[k][i][j] = p; }
                    }
                }
                sum = next;
            }
            int i = 0;
            for (int x = 1; x < sum.length; x++) if (sum[x][0] < sum[i][0]) i = x;
            if (sum[i][0] >= top) continue;
            top = sum[i][0];
            for (int k = n - 1, j = 0; k >= 0; k--) { out[k] = may[k][i]; int p = from[k][i][j]; j = i; i = p; }
        }
        return out;
    }

    private static double[] total(Syl[] s, int[] t) {
        double[] sum = new double[3];
        for (int k = 0; k < s.length; k++) { double[] c = term(s, k, t, t[k]); for (int i = 0; i < 3; i++) sum[i] += c[i]; }
        return sum;
    }
    /** a nota de uma sequência, na altura de fala em que ela encaixa melhor */
    private static double score(Syl[] s, int[] t) { double[] c = total(s, t); return -0.5 * (c[0] - c[1] * c[1] / c[2]); }
    private static double register(Syl[] s, int[] t) { double[] c = total(s, t); return c[1] / c[2]; }

    /** quanto a voz da sílaba k foge do tom x, com os vizinhos nos tons t: {a, b, w} */
    private static double[] term(Syl[] s, int k, int[] t, int x) {
        double[] c = s[k].curve;
        if (c == null) return new double[3];
        double[] m = curve(s, k, x, k == 0 ? 0 : near(s[k - 1], t[k - 1]), k == s.length - 1 ? 0 : near(s[k + 1], t[k + 1]));
        if (x == FLAT && s[k].asked == 3) x = HIGH_FLAT;
        if (x == 5 && k > 0 && s[k - 1].curve != null && Arrays.stream(c).sum() > Arrays.stream(s[k - 1].curve).sum()) x = HIGH_LIGHT;
        double[] fit = fit(c, m, x);
        if (x != 3 || k == 0 || k < s.length - 1) return fit;
        // no fim da palavra o 3º tom tem dois jeitos: só baixo, ou descendo e subindo inteiro, como dito sozinho. Vale o que tiver mais a forma da voz
        double[] whole = curve(new Syl[]{s[k]}, 0, 3, 0, 0);
        double up = (Arrays.stream(m).sum() - Arrays.stream(whole).sum()) / P;
        for (int i = 0; i < P; i++) whole[i] += up;
        double[] other = fit(c, whole, x);
        return other[0] - other[1] * other[1] / other[2] < fit[0] - fit[1] * fit[1] / fit[2] ? other : fit;
    }
    /** quanto a voz c foge da curva m, do jeito que se foge do tom x */
    private static double[] fit(double[] c, double[] m, int x) {
        double a = SPREAD[x], b = 0;
        for (int i = 0; i < P; i++) {
            double y = 0;
            for (int j = 0; j < P; j++) y += INV[x][i][j] * (c[j] - m[j]);
            a += y * (c[i] - m[i]); b += y;
        }
        return new double[]{a, b, WEIGHT[x]};
    }
    /** do lado de uma sílaba que saiu reta, vale o tom que se queria nela */
    private static int near(Syl s, int t) { return t != FLAT ? t : s.asked != 0 ? s.asked : s.tone; }

    /** a curva dos nativos para o tom t entre p e q (0 = não há sílaba daquele lado). As linhas são as de treina.py */
    private static double[] curve(Syl[] s, int k, int t, int p, int q) {
        double[] m = new double[P];
        int n = s.length;
        if (t == FLAT) { for (int i = 0; i < P; i++) m[i] = (s[k].asked == 3 ? HIGH : 0) - 0.6 * i / (P - 1); return m; }   // desce um tiquinho
        add(m, 4 * (t - 1) + (n == 1 ? 0 : k == n - 1 ? 1 : k == 0 ? 2 : 3), 1);
        int g1 = p == 0 ? 0 : gap(s[k - 1].pause), g2 = q == 0 ? 0 : gap(s[k].pause);
        if (p > 0) add(m, 20 + 3 * (p - 1) + g1, 1);
        if (q > 0) add(m, 35 + 3 * (q - 1) + g2, 1);
        if (q > 0 && g2 < 2) add(m, 50 + 5 * (t - 1) + q - 1, 1);
        if (p > 0 && g1 < 2) add(m, 75 + 5 * (t - 1) + p - 1, 1);
        add(m, 100, (n - 1) / 2.0 - k);
        add(m, 100 + t, Math.max(-1.2, Math.min(1.2, Math.log(Math.max(5, s[k].length) / 20.0))));
        if (s[k].sonorant) add(m, 106 + 6 * (t - 1) + p, 1);
        return m;
    }
    private static int gap(int pause) { return pause <= JOINED ? 0 : pause <= SHORT ? 1 : 2; }
    private static void add(double[] m, int row, double times) { for (int i = 0; i < P; i++) m[i] += times * CURVES[row][i]; }
}
