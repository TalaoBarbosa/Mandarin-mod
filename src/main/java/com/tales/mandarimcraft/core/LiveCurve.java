package com.tales.mandarimcraft.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A linha do tom desenhada enquanto a pessoa fala, para ela ver na hora se a voz está subindo, reta ou caindo.
 *
 * É a mesma medida que vai ser julgada no fim, nas mesmas caixinhas do resultado: uma por sílaba, com o molde do tom
 * atrás. A altura também não depende de calibração: a voz começa na altura em que o molde da 1ª sílaba começa, e daí em
 * diante tudo é em relação a isso (nas gravações de nativos fica a 1 semitom da altura do julgamento). Quando o pinyin
 * está escondido não há molde nem divisão em sílabas, que entregariam a resposta: a linha é uma só, a partir do meio.
 *
 * Quem varia pouco a voz desenharia sempre uma linha quase reta: ela vem no tamanho das últimas falas (veja learn).
 *
 * Uma thread atualiza (a do microfone); qualquer uma lê view().
 */
public final class LiveCurve {
    /** quadros (de 10 ms) que enchem a caixa de uma sílaba; se ela durar mais, a linha encolhe para caber */
    static final int NOMINAL = 28;
    /** na linha única: a folga entre as sílabas, e o máximo que uma pausa ocupa */
    private static final int BETWEEN = 8, PAUSE = 12;
    /** a altura de partida: pula os 40 ms em que a voz ainda se ajeita e usa os 80 ms seguintes */
    private static final int SETTLE = 4, ANCHOR = 8;
    /** voz mais fraca que isto em relação à mais forte até agora (eco, fim de sopro) não entra na linha */
    private static final double FAINT = 0.05;
    /** para onde a voz vai: olha os últimos quadros, e muda de ideia a partir de tantos semitons em 0,1 s */
    private static final int SLOPE = 10;
    private static final double TURN = 1.2, STAY = 0.7;
    /** numa consoante sem voz, ou entre duas sílabas, a seta espera este tanto antes de sumir: senão ela pisca */
    private static final int HOLD = 20;

    public enum Dir { NONE, UP, FLAT, DOWN }

    /** um traço contínuo: x de 0 a 1 na largura da caixa, y em semitons acima ou abaixo da linha do meio */
    public record Stroke(float[] x, float[] y) {}

    /**
     * O que desenhar: os traços de cada caixa, a caixa em que a pessoa está (-1 = ainda não falou) e para onde a voz vai
     * agora (NONE = em silêncio).
     */
    public record View(List<List<Stroke>> boxes, int box, Dir dir) {
        public static final View EMPTY = new View(List.of(), -1, Dir.NONE);
        /** a ponta da linha, onde a voz está agora: {x, y}, ou null */
        public float[] tip() {
            if (box < 0 || box >= boxes.size() || boxes.get(box).isEmpty()) return null;
            Stroke s = boxes.get(box).get(boxes.get(box).size() - 1);
            return new float[]{s.x[s.x.length - 1], s.y[s.y.length - 1]};
        }
    }

    /** quanto a pessoa varia a voz (veja ToneCheck.Result.size), pelas últimas falas: não há o que calibrar */
    private static volatile double voice = 1;

    /** uma fala foi julgada: a próxima linha já sai no tamanho dela */
    public static void learn(ToneCheck.Result r) { if (r.size() > 0) voice += (r.size() - voice) / 2; }

    /** as sílabas com molde; vazio = linha única */
    private final List<Pinyin.Syl> syls;
    /** quadros que a linha única ocupa antes de começar a encolher */
    private final int width;
    /** a altura (semitons) em que a voz começa */
    private final double first;
    private final double size = voice;
    private final double[] scale;
    private Dir dir = Dir.NONE;
    private volatile View view = View.EMPTY;

    private LiveCurve(List<Pinyin.Syl> syls, double first, int width) {
        this.syls = syls; this.first = first; this.width = width;
        scale = new double[Math.max(1, syls.size())];
        Arrays.fill(scale, NOMINAL);
    }

    /** uma caixa por sílaba, sobre os moldes: quando a pessoa já está vendo o pinyin com os tons */
    public static LiveCurve overMoulds(List<Pinyin.Syl> syls, int[] exp) {
        int t = exp.length == 0 ? 0 : exp[0] == 0 ? 2 : exp[0];   // livre (3º antes de 3º) sai como 2º
        double y = 0;
        if (t >= 1 && t <= 4) for (int i = 0; i < ANCHOR; i++) y += ToneCheck.shape(t, ToneCheck.pos(0, syls.size()), (SETTLE + i) / (double) NOMINAL) / ANCHOR;
        return new LiveCurve(List.copyOf(syls), y, 0);
    }

    /** uma linha só, sem molde: não entrega nada da resposta. syllables = quantas se espera, só para a escala */
    public static LiveCurve free(int syllables) { return new LiveCurve(List.of(), 0, Math.max(1, syllables) * (NOMINAL + BETWEEN)); }

    public View view() { return view; }
    public boolean moulds() { return !syls.isEmpty(); }

    /** a gravação cresceu: redesenha */
    public void update(Recording rec) {
        int start = rec.speechStart();
        if (start < 0) return;
        Pitch.Track t = rec.track();
        double[] f = Pitch.clean(t);
        double loud = 0;
        for (int i = start; i < f.length; i++) loud = Math.max(loud, t.rms[i]);
        int from = -1, to = 0;
        for (int i = 0; i < f.length; i++) {
            if (i < start || t.rms[i] < FAINT * loud) f[i] = 0;
            if (f[i] > 0) { if (from < 0) from = i; to = i + 1; }
        }
        if (from < 0) return;
        double ref = reference(f, from, to);
        dir = direction(f, to);
        List<List<Stroke>> boxes = new ArrayList<>();
        if (syls.isEmpty()) boxes.add(single(f, from, to, ref));
        else {
            int[][] s = Syllables.soFar(f, t.rms, from, to, syls);
            boolean done = f.length - to > PAUSE;   // calou: a última também se ajeita na caixa
            for (int k = 0; k < s.length; k++) {
                int len = Math.max(1, s[k][1] - s[k][0] - 1);
                // a sílaba que terminou enche a caixa, como no resultado; vai até lá aos poucos, para não dar um pulo
                double want = k < s.length - 1 || done ? Math.max(len, 6) : Math.max(NOMINAL, len);
                scale[k] = Math.max(len, scale[k] + (want - scale[k]) * 0.3);
                // como no resultado, desconta que a voz desce um pouco de uma sílaba para a outra
                double at = ref * Math.pow(2, size * (ToneCheck.decline(k, syls.size()) - ToneCheck.decline(0, syls.size())) / 12);
                boxes.add(strokes(f, s[k][0], s[k][1], s[k][0], scale[k], at));
            }
        }
        view = new View(boxes, boxes.size() - 1, dir);
    }

    /** a frequência (Hz) da linha do meio: a que põe o começo da voz na altura em que o molde começa */
    private double reference(double[] f, int from, int to) {
        double[] v = new double[ANCHOR]; int n = 0, seen = 0;
        for (int i = from; i < to && n < ANCHOR; i++) if (f[i] > 0 && seen++ >= SETTLE) v[n++] = f[i];
        if (n == 0) for (int i = from; i < to && n < ANCHOR; i++) if (f[i] > 0) v[n++] = f[i];
        return ToneCheck.median(Arrays.copyOf(v, n)) * Math.pow(2, -first * size / 12);
    }

    /** a linha única: o tempo corre de verdade, só as pausas compridas encolhem */
    private List<Stroke> single(double[] f, int from, int to, double ref) {
        double[] at = new double[to - from];
        double x = 0; int gap = 0;
        for (int i = from; i < to; i++) {
            gap = f[i] > 0 ? 0 : gap + 1;
            at[i - from] = x;
            if (gap <= PAUSE) x++;
        }
        double w = Math.max(width, x);
        List<Stroke> out = strokes(f, from, to, from, 1, ref);
        int k = 0;
        for (int[] r : pieces(f, from, to)) { Stroke s = out.get(k++); for (int i = r[0]; i < r[1]; i++) s.x[i - r[0]] = (float) (at[i - from] / w); }
        fit(out);
        return out;
    }

    /** sem molde a altura de partida é só um chute: se a voz passar da borda da caixa, a linha inteira anda junto (e encolhe, se nem assim couber) */
    private static void fit(List<Stroke> strokes) {
        float lo = 0, hi = 0;
        for (Stroke s : strokes) for (float y : s.y) { lo = Math.min(lo, y); hi = Math.max(hi, y); }
        float k = Math.min(1, (ToneArt.HIGHEST_FREE - ToneArt.LOWEST_FREE) / Math.max(1, hi - lo)), up = Math.max(0, ToneArt.LOWEST_FREE - lo * k) - Math.max(0, hi * k - ToneArt.HIGHEST_FREE);
        if (k == 1 && up == 0) return;
        for (Stroke s : strokes) for (int i = 0; i < s.y.length; i++) s.y[i] = s.y[i] * k + up;
    }

    /** os trechos contínuos; uma falha de um ou dois quadros não quebra a linha */
    private static List<int[]> pieces(double[] f, int from, int to) {
        double[] g = Arrays.copyOfRange(f, from, to);
        List<int[]> r = Syllables.runs(g);
        for (int[] q : r) { q[0] += from; q[1] += from; }
        return r;
    }

    private List<Stroke> strokes(double[] f, int from, int to, int zero, double width, double ref) {
        List<Stroke> out = new ArrayList<>();
        for (int[] r : pieces(f, from, to)) {
            double[] y = new double[r[1] - r[0]];
            double last = 0;
            for (int i = r[0]; i < r[1]; i++) { if (f[i] > 0) last = ToneCheck.st(f[i], ref) / size; y[i - r[0]] = last; }
            y = ToneCheck.smooth(y);
            float[] fx = new float[y.length], fy = new float[y.length];
            for (int i = 0; i < y.length; i++) { fx[i] = (float) Math.min(1, (r[0] + i - zero) / width); fy[i] = (float) y[i]; }
            out.add(new Stroke(fx, fy));
        }
        return out;
    }

    /** subindo, reta ou caindo: a inclinação dos últimos 0,1 s com voz */
    private Dir direction(double[] f, int to) {
        if (f.length - to > HOLD) return Dir.NONE;   // calou
        if (f.length - to > 6) return dir;
        double sx = 0, sy = 0, sxx = 0, sxy = 0; int n = 0;
        for (int i = Math.max(0, to - SLOPE); i < to; i++) if (f[i] > 0) { double y = ToneCheck.st(f[i], 100); sx += i; sy += y; sxx += (double) i * i; sxy += i * y; n++; }
        if (n < 6) return dir == Dir.NONE ? Dir.NONE : dir;
        double per100ms = 10 * (n * sxy - sx * sy) / (n * sxx - sx * sx) / size;
        double up = dir == Dir.UP ? STAY : TURN, down = dir == Dir.DOWN ? STAY : TURN;
        return per100ms > up ? Dir.UP : per100ms < -down ? Dir.DOWN : Dir.FLAT;
    }
}
