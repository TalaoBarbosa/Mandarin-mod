package com.tales.mandarimcraft.core;

import java.util.List;

/**
 * O desenho dos tons: a caixinha de uma sílaba com o molde do tom e, por cima, a voz. Só pinta retângulos (Ink), então
 * é o mesmo no quadro do desafio, na faixa por cima das telas e nas imagens de conferência fora do jogo.
 *
 * A linha pontilhada do meio é a altura da fala; o que passa do alcance da caixa encosta na borda.
 */
public final class ToneArt {
    private ToneArt() {}

    /** pinta de (x1, y1) até antes de (x2, y2), em ARGB; é o DrawContext.fill do Minecraft */
    @FunctionalInterface public interface Ink { void fill(int x1, int y1, int x2, int y2, int argb); }

    /** range = quantos semitons cabem para cima e para baixo do meio */
    public record Box(int x, int y, int w, int h, int range) {}

    /** a caixa de uma sílaba; e a caixa da linha única, em que a voz começa no meio e pode ir longe para os dois lados */
    private static final int RANGE = 9;
    static final int RANGE_FREE = 13;

    public static final int LIVE = 0xFF55FFFF, MOULD = 0xFF8E8E8E;
    private static final int BACK = 0xA0000000, EDGE = 0x38FFFFFF, EDGE_NOW = 0xB0FFFFFF, MIDDLE = 0x38FFFFFF, BAND = 0x30FFFFFF, HEAD = 0xFFFFFFFF;
    /** folga entre a borda da caixa e o desenho */
    private static final int IN = 3;

    /** semitons em relação à altura da fala → linha da caixa (em cima = agudo) */
    private static int row(Box b, double st) {
        double v = Math.max(-b.range, Math.min(b.range, st));
        return b.y + IN + (int) Math.round((b.range - v) / (2.0 * b.range) * (b.h - 2 * IN - 1));
    }
    private static int col(Box b, double t) { return b.x + IN + (int) Math.round(Math.max(0, Math.min(1, t)) * (b.w - 2 * IN - 1)); }

    /** a caixa vazia; now = é a sílaba que a pessoa está dizendo */
    public static void box(Ink g, Box b, boolean now) {
        g.fill(b.x, b.y, b.x + b.w, b.y + b.h, BACK);
        int e = now ? EDGE_NOW : EDGE;
        g.fill(b.x, b.y, b.x + b.w, b.y + 1, e); g.fill(b.x, b.y + b.h - 1, b.x + b.w, b.y + b.h, e);
        g.fill(b.x, b.y + 1, b.x + 1, b.y + b.h - 1, e); g.fill(b.x + b.w - 1, b.y + 1, b.x + b.w, b.y + b.h - 1, e);
        int mid = row(b, 0);
        for (int x = b.x + IN; x < b.x + b.w - IN; x += 3) g.fill(x, mid, x + 1, mid + 1, MIDDLE);
    }

    /** o molde do tom: a curva dos nativos, com uma faixa clara em volta (não precisa acertar em cima da linha) */
    public static void mould(Ink g, Box b, int tone, int pos) {
        if (tone < 1 || tone > 4) return;   // livre ou neutro: qualquer jeito vale
        int prev = -1;
        for (int x = b.x + IN; x < b.x + b.w - IN; x++) {
            int y = row(b, ToneCheck.shape(tone, pos, (x - b.x - IN) / (double) (b.w - 2 * IN - 1)));
            if (prev < 0) prev = y;
            int top = Math.min(prev, y), bottom = Math.max(prev, y) + 1;
            g.fill(x, Math.max(b.y + 1, top - 3), x + 1, Math.min(b.y + b.h - 1, bottom + 3), BAND);
            g.fill(x, top, x + 1, bottom, MOULD);
            prev = y;
        }
    }

    /** a voz de uma sílaba já julgada, enchendo a caixa */
    public static void voice(Ink g, Box b, double[] st, int argb) {
        if (st.length < 2) return;
        int prev = -1;
        for (int x = b.x + IN; x < b.x + b.w - IN; x++) {
            double p = (x - b.x - IN) / (double) (b.w - 2 * IN - 1) * (st.length - 1);
            int a = Math.min(st.length - 2, (int) p), y = row(b, st[a] + (st[a + 1] - st[a]) * (p - a));
            line(g, b, x, prev < 0 ? y : prev, y, argb);
            prev = y;
        }
    }

    /** a voz enquanto a pessoa fala; tip = onde ela está agora (null = calada, ou está em outra caixa) */
    public static void live(Ink g, Box b, List<LiveCurve.Stroke> strokes, float[] tip) {
        for (LiveCurve.Stroke s : strokes) {
            int px = -1, py = 0;
            for (int i = 0; i < s.x().length; i++) {
                int x = col(b, s.x()[i]), y = row(b, s.y()[i]);
                if (px < 0) line(g, b, x, y, y, LIVE);
                // liga os dois pontos coluna a coluna; pontos na mesma coluna (a linha encolheu) viram um traço em pé
                else if (x == px) line(g, b, x, py, y, LIVE);
                else for (int c = px + 1, from = py; c <= x; c++) { int to = py + Math.round((y - py) * (c - px) / (float) (x - px)); line(g, b, c, from, to, LIVE); from = to; }
                px = x; py = y;
            }
        }
        if (tip != null) {
            int x = col(b, tip[0]), y = row(b, tip[1]);
            g.fill(x - 1, y - 1, x + 2, y + 3, HEAD);
        }
    }

    /** um trecho de linha de 2 de grossura, sem sair da caixa */
    private static void line(Ink g, Box b, int x, int from, int to, int argb) {
        g.fill(x, Math.max(b.y + 1, Math.min(from, to)), x + 1, Math.min(b.y + b.h - 1, Math.max(from, to) + 2), argb);
    }

    /** as caixas de n sílabas, lado a lado; n = 0: a da linha única, sem moldes. w = a largura de uma caixa (veja width) */
    public static Box[] boxes(int n, int x, int y, int w, int h) {
        if (n == 0) return new Box[]{new Box(x, y, w, h, RANGE_FREE)};
        Box[] out = new Box[n];
        for (int i = 0; i < n; i++) out[i] = new Box(x + i * (w + GAP), y, w, h, RANGE);
        return out;
    }

    /** quanto n caixas de largura w ocupam */
    public static int total(int n, int w) { return n <= 1 ? w : n * (w + GAP) - GAP; }

    /** a largura de uma caixa para n delas caberem em room: grandes quando são poucas */
    public static int width(int n, int room) {
        if (n == 0) return Math.min(room, room > 180 ? 128 : 90);
        int fit = (room + GAP) / n - GAP;
        return Math.max(18, Math.min(fit, room > 180 ? 57 : 34));   // três de 57 acabam onde acaba a barra do tempo
    }

    private static final int GAP = 5;

    // ------------------------------------------------------------ setas

    private static final String[] RISE = {"  #####", "     ##", "    # #", "   #  #", "  #   #", " #     ", "#      "}, FLAT = {"       ", "    #  ", "     # ", "#######", "     # ", "    #  ", "       "};
    public static final int ARROW = 7;

    /** para onde a voz vai: uma seta de 7 × 7 (a de descida é a de subida de cabeça para baixo) */
    public static void arrow(Ink g, int x, int y, LiveCurve.Dir dir, int argb) {
        if (dir == LiveCurve.Dir.NONE) return;
        String[] a = dir == LiveCurve.Dir.FLAT ? FLAT : RISE;
        for (int r = 0; r < ARROW; r++) {
            String row = a[dir == LiveCurve.Dir.DOWN ? ARROW - 1 - r : r];
            for (int c = 0; c < ARROW; c++) if (row.charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, argb);
        }
    }
}
