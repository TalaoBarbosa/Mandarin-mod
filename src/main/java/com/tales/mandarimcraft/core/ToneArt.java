package com.tales.mandarimcraft.core;

import java.util.List;

/**
 * O desenho dos tons, como num caderno de caligrafia chinês (描红): a pauta, o traço vermelho claro do tom pedido e, por
 * cima dele, a voz em tinta. Só pinta retângulos (Ink), então é o mesmo na folha do desafio, na tira por cima das telas e
 * nas imagens de conferência fora do jogo.
 *
 * Um traço é um retângulo em pé por coluna de pixels, que entra e sai fino, como o do pincel. A linha tracejada do meio é
 * mais ou menos a altura da fala; o que passa do alcance da caixa encosta na borda.
 */
public final class ToneArt {
    private ToneArt() {}

    /** pinta de (x1, y1) até antes de (x2, y2), em ARGB; é o DrawContext.fill do Minecraft */
    @FunctionalInterface public interface Ink { void fill(int x1, int y1, int x2, int y2, int argb); }

    /** o lugar de uma sílaba na pauta. middle = a altura (em semitons) da linha do meio, e range = quantos semitons cabem para cima e para baixo dela */
    public record Box(int x, int y, int w, int h, double middle, double range) {}

    /** os moldes vão mais fundo (3º tom) do que sobem: o meio da pauta fica um pouco abaixo da altura da fala */
    private static final double MIDDLE = -0.6, RANGE = 8.3;
    /** na linha única o 0 é a altura em que a voz começou. Ela cai mais longe do que sobe: um 4º tom e depois um neutro, por exemplo */
    static final int LOWEST_FREE = -17, HIGHEST_FREE = 9;

    private static final int RULE = 0xFFDDAE90, GUIDE = 0xFFDD8A72;
    /** as falhas do traço de uma sílaba que não saiu limpa: pinta tantas colunas e pula duas (0 = sem falhas). Assim o resultado não depende só da cor */
    public static final int SOLID = 0, ROUGH = 8, BAD = 4;
    private static final int GAP = 2;

    // ------------------------------------------------------------ onde fica cada coisa

    /** semitons → a linha de pixels do meio do traço (em cima = agudo) */
    private static int row(Box b, double st) {
        double v = Math.max(-1, Math.min(1, (st - b.middle) / b.range));
        return (int) Math.floor(b.y + b.h / 2 - v * (b.h / 2 - margin(b)) + 0.5);
    }
    /** da borda até o meio do traço mais fundo. Na linha única sobra um fio de papel entre os dois: encostada na borda, uma voz que caiu parece um tom reto */
    private static int margin(Box b) { return b.range <= RANGE || b.h < 20 ? 2 : b.h < 40 ? 4 : 5; }
    /** folga entre a divisa e o traço */
    private static int in(Box b) { return b.w > 40 ? 4 : 3; }
    private static int col(Box b, double t) { return b.x + in(b) + (int) Math.round(Math.max(0, Math.min(1, t)) * (b.w - 2 * in(b))); }
    private static int columns(Box b) { return b.w - 2 * in(b) + 1; }

    /** as caixas lado a lado, sem folga; sem larguras: a caixa única da linha sem moldes, da largura w */
    public static Box[] boxes(int[] widths, int x, int y, int w, int h) {
        if (widths.length == 0) return new Box[]{new Box(x, y, w, h, (HIGHEST_FREE + LOWEST_FREE) / 2.0, (HIGHEST_FREE - LOWEST_FREE) / 2.0)};
        Box[] out = new Box[widths.length];
        for (int i = 0; i < out.length; x += widths[i++]) out[i] = new Box(x, y, widths[i], h, MIDDLE, RANGE);
        return out;
    }

    // ------------------------------------------------------------ a pauta e os traços

    public static void staff(Ink g, Box[] boxes) {
        Box a = boxes[0], z = boxes[boxes.length - 1];
        int right = z.x + z.w, bottom = a.y + a.h, mid = a.y + a.h / 2;
        g.fill(a.x, a.y, right, a.y + 1, RULE); g.fill(a.x, bottom - 1, right, bottom, RULE);
        for (Box b : boxes) g.fill(b.x, a.y + 1, b.x + 1, bottom - 1, RULE);
        g.fill(right - 1, a.y + 1, right, bottom - 1, RULE);
        if (a.h >= 20) for (int x = a.x + 2; x < right - 2; x += 4) g.fill(x, mid, x + 2, mid + 1, RULE);   // na pauta da tira, só atrapalha
    }

    /** o traço claro do tom pedido: a curva dos nativos */
    public static void guide(Ink g, Box b, int tone, int pos) {
        if (tone < 1 || tone > 4) return;   // livre ou neutro: qualquer jeito vale
        int n = columns(b), body = Math.max(5, Math.min(13, b.h / 4 + 1)) | 1, u = Math.max(1, body / 7);
        for (int i = 0; i < n; i++) {
            int y = row(b, ToneCheck.shape(tone, pos, i / (double) (n - 1))), left = n - 1 - i;
            int h = i < u ? body * 4 / 7 : i < 2 * u ? body * 6 / 7 : left < 2 * u ? body * 3 / 7 : left < 5 * u ? body * 5 / 7 : body;
            column(g, b, b.x + in(b) + i, y - h / 2, y - h / 2 + h, GUIDE);
        }
    }

    /** a voz de uma sílaba já julgada, de uma ponta à outra da caixa; cuts = SOLID, ROUGH ou BAD */
    public static void voice(Ink g, Box b, double[] st, int argb, int cuts) {
        if (st.length < 2) return;
        int[] y = new int[columns(b)];
        for (int i = 0; i < y.length; i++) {
            double p = i / (double) (y.length - 1) * (st.length - 1);
            int a = Math.min(st.length - 2, (int) p);
            y[i] = row(b, st[a] + (st[a + 1] - st[a]) * (p - a));
        }
        stroke(g, b, b.x + in(b), y, argb, cuts);
    }

    /** a voz enquanto a pessoa fala */
    public static void live(Ink g, Box b, List<LiveCurve.Stroke> strokes, int argb) {
        for (LiveCurve.Stroke s : strokes) {
            int from = col(b, s.x()[0]), last = s.x().length - 1;
            int[] y = new int[col(b, s.x()[last]) - from + 1];
            // coluna a coluna, entre os dois pontos vizinhos; de vários na mesma coluna (a linha encolheu) vale o último
            for (int c = 0, i = 0; c < y.length; c++) {
                while (i < last && col(b, s.x()[i + 1]) <= from + c) i++;
                int x = col(b, s.x()[i]), next = i == last ? x : col(b, s.x()[i + 1]);
                double k = next == x ? 0 : (from + c - x) / (double) (next - x);
                y[c] = row(b, s.y()[i] + (i == last ? 0 : (s.y()[i + 1] - s.y()[i]) * k));
            }
            stroke(g, b, from, y, argb, SOLID);
        }
    }

    /** onde está a ponta do pincel: a coluna e a linha do último ponto da voz */
    public static int[] tip(Box b, float[] tip) { return new int[]{col(b, tip[0]), row(b, tip[1])}; }

    /** um traço de tinta: entra, engrossa e sai fino; onde a voz pula, liga uma altura à outra */
    private static void stroke(Ink g, Box b, int x, int[] y, int argb, int cuts) {
        int n = y.length, body = b.h < 40 ? 3 : 5;
        for (int i = 0; i < n; i++) {
            int left = n - 1 - i, h = n < 8 ? body : i == 0 ? body - 1 : i <= body ? body + 1 : left <= body && cuts != BAD ? body - 1 : body;
            int top = y[i] - h / 2, bottom = top + h;
            if (i > 0 && y[i] > y[i - 1] + 1) top = Math.min(top, y[i - 1]);
            if (i > 0 && y[i] < y[i - 1] - 1) bottom = Math.max(bottom, y[i - 1] + 1);
            if (cuts == SOLID || i % (cuts + GAP) < cuts) column(g, b, x + i, top, bottom, argb);
        }
    }

    /** uma coluna de tinta, sem sair da caixa */
    private static void column(Ink g, Box b, int x, int top, int bottom, int argb) { g.fill(x, Math.max(b.y + 1, top), x + 1, Math.min(b.y + b.h - 1, bottom), argb); }

    // ------------------------------------------------------------ setas

    private static final String[] FALL = {"##     ", "###    ", " ###  #", "  ### #", "   ####", "    ###", "  #####"}, FLAT = {"   #   ", "   ##  ", "###### ", "#######", "###### ", "   ##  ", "   #   "};
    public static final int ARROW = 7;

    /** para onde a voz vai: uma seta de 7 × 7 (a de subida é a de descida de cabeça para baixo) */
    public static void arrow(Ink g, int x, int y, LiveCurve.Dir dir, int argb) {
        if (dir == LiveCurve.Dir.NONE) return;
        String[] a = dir == LiveCurve.Dir.FLAT ? FLAT : FALL;
        for (int r = 0; r < ARROW; r++) {
            String row = a[dir == LiveCurve.Dir.UP ? ARROW - 1 - r : r];
            for (int c = 0; c < ARROW; c++) if (row.charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, argb);
        }
    }
}
