package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** o desenho dos tons na folha: retângulos, então dá para conferir sem abrir o jogo */
class ToneArtTest {
    private record Rect(int x1, int y1, int x2, int y2, int argb) {}
    private static List<Rect> pinta(java.util.function.Consumer<ToneArt.Ink> desenho) {
        List<Rect> out = new ArrayList<>(); desenho.accept((a, b, c, d, cor) -> { if (c > a && d > b) out.add(new Rect(a, b, c, d, cor)); }); return out;
    }
    /** os tamanhos de verdade, com molde: a folha, a tira por cima das telas e o treino */
    private static List<ToneArt.Box> comMolde() {
        List<ToneArt.Box> out = new ArrayList<>();
        for (int[] t : new int[][]{{46, 24}, {22, 24}, {18, 14}, {50, 14}, {80, 60}, {80, 44}}) out.addAll(List.of(ToneArt.boxes(new int[]{t[0], t[0], t[0]}, 100, 50, 0, t[1])));
        return out;
    }
    /** e também a linha única */
    private static List<ToneArt.Box> caixas() {
        List<ToneArt.Box> out = comMolde();
        for (int[] t : new int[][]{{188, 24}, {102, 14}, {60, 14}, {200, 60}}) out.addAll(List.of(ToneArt.boxes(new int[0], 100, 50, t[0], t[1])));
        return out;
    }
    private static void dentro(ToneArt.Box b, List<Rect> rs, String o) {
        for (Rect r : rs) assertTrue(r.x1 > b.x() && r.x2 < b.x() + b.w() && r.y1 > b.y() && r.y2 < b.y() + b.h(), o + " saiu da caixa " + b + ": " + r);
    }
    private static TreeSet<Integer> colunas(List<Rect> rs) { TreeSet<Integer> s = new TreeSet<>(); for (Rect r : rs) for (int x = r.x1; x < r.x2; x++) s.add(x); return s; }

    @Test void nadaSaiDaCaixaNemComAVozMuitoAguda() {
        double[] vaiLonge = new double[25]; for (int i = 0; i < 25; i++) vaiLonge[i] = 40 * Math.sin(i);
        LiveCurve.Stroke solto = new LiveCurve.Stroke(new float[]{-1, 0.2f, 0.2f, 0.7f, 3}, new float[]{-99, 99, 0, -99, 99});
        for (ToneArt.Box b : caixas()) {
            for (int tom = 0; tom <= 5; tom++) for (int pos = 0; pos <= 2; pos++) { int t = tom, p = pos; dentro(b, pinta(g -> ToneArt.guide(g, b, t, p)), "o molde do tom " + t); }
            for (int c : new int[]{ToneArt.SOLID, ToneArt.ROUGH, ToneArt.BAD}) dentro(b, pinta(g -> ToneArt.voice(g, b, vaiLonge, 0xFF000000, c)), "a voz");
            dentro(b, pinta(g -> ToneArt.live(g, b, List.of(solto), 0xFF000000)), "a voz ao vivo");
            int[] ponta = ToneArt.tip(b, new float[]{3, 99});
            assertTrue(ponta[0] < b.x() + b.w() && ponta[1] > b.y(), "a ponta do pincel saiu: " + Arrays.toString(ponta));
        }
    }

    /** o resultado não depende só da cor: a voz errada tem falhas, e mais do que a que ficou perto */
    @Test void aVozErradaTemFalhas() {
        double[] reta = new double[25];
        for (ToneArt.Box b : caixas()) {
            int certo = colunas(pinta(g -> ToneArt.voice(g, b, reta, 1, ToneArt.SOLID))).size(), perto = colunas(pinta(g -> ToneArt.voice(g, b, reta, 1, ToneArt.ROUGH))).size(), errado = colunas(pinta(g -> ToneArt.voice(g, b, reta, 1, ToneArt.BAD))).size();
            assertTrue(errado < perto && perto < certo, b + ": " + errado + " < " + perto + " < " + certo);
            TreeSet<Integer> x = colunas(pinta(g -> ToneArt.voice(g, b, reta, 1, ToneArt.SOLID)));
            assertEquals(x.last() - x.first() + 1, x.size(), "o traço certo não tem falha");
        }
    }

    /** a voz tem que se ver por cima do molde: ela é mais fina, e as duas vão de uma ponta à outra */
    @Test void aVozCertaCobreOMoldeSemEscondeLo() {
        for (ToneArt.Box b : comMolde()) for (int tom = 1; tom <= 4; tom++) {
            int t = tom; double[] igual = new double[25]; for (int i = 0; i < 25; i++) igual[i] = ToneCheck.shape(t, 1, i / 24.0);
            List<Rect> molde = pinta(g -> ToneArt.guide(g, b, t, 1)), voz = pinta(g -> ToneArt.voice(g, b, igual, 1, ToneArt.SOLID));
            assertEquals(colunas(molde), colunas(voz), "o molde e a voz têm o mesmo comprimento");
            assertTrue(area(voz) < 0.8 * area(molde), "tom " + t + " em " + b + ": a voz (" + area(voz) + ") tapa o molde (" + area(molde) + ")");
        }
    }
    private static int area(List<Rect> rs) { return rs.stream().mapToInt(r -> (r.x2 - r.x1) * (r.y2 - r.y1)).sum(); }

    @Test void cadaTomDoSeuJeito() {
        ToneArt.Box b = ToneArt.boxes(new int[]{46}, 0, 0, 0, 24)[0];
        assertTrue(altura(b, 2, true) > altura(b, 2, false), "o 2º sobe");
        assertTrue(altura(b, 4, true) < altura(b, 4, false), "o 4º cai");
        assertEquals(altura(b, 1, true), altura(b, 1, false), 1, "o 1º é reto");
        assertTrue(altura(b, 3, true) > altura(b, 1, true), "o 3º é mais fundo que o 1º");
        assertTrue(pinta(g -> ToneArt.guide(g, b, 5, 0)).isEmpty(), "o neutro não tem molde");
    }
    /** a linha de pixels do meio do molde, na ponta de cá ou na de lá (de cima para baixo) */
    private static double altura(ToneArt.Box b, int tom, boolean comeco) {
        List<Rect> rs = pinta(g -> ToneArt.guide(g, b, tom, 0)); Rect r = rs.get(comeco ? 4 : rs.size() - 5); return (r.y1 + r.y2) / 2.0;
    }

    /** na linha única a voz que cai muito continua sendo uma linha que cai: não encosta na borda, onde pareceria um tom reto */
    @Test void naLinhaUnicaAQuedaNaoGrudaNaBorda() {
        for (int[] t : new int[][]{{188, 24}, {200, 60}}) {
            ToneArt.Box b = ToneArt.boxes(new int[0], 100, 50, t[0], t[1])[0];
            List<Rect> fundo = pinta(g -> ToneArt.live(g, b, List.of(new LiveCurve.Stroke(new float[]{0.2f, 0.8f}, new float[]{ToneArt.LOWEST_FREE, ToneArt.LOWEST_FREE})), 0xFF000000));
            assertTrue(fundo.stream().allMatch(r -> r.y2 < b.y() + b.h() - 1), "o traço mais fundo encosta na borda de " + b);
            assertTrue(ToneArt.tip(b, new float[]{0, 0})[1] < b.y() + b.h() / 2, "a fala começa acima do meio: ela cai mais longe do que sobe");
        }
    }

    @Test void asCaixasFicamLadoALado() {
        ToneArt.Box[] bs = ToneArt.boxes(new int[]{30, 22, 40}, 7, 0, 0, 24);
        assertEquals(7, bs[0].x()); assertEquals(37, bs[1].x()); assertEquals(59, bs[2].x()); assertEquals(40, bs[2].w());
        assertEquals(1, ToneArt.boxes(new int[0], 7, 0, 150, 24).length, "sem moldes é uma caixa só");
    }
}
