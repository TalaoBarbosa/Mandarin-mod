package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.tales.mandarimcraft.core.Vozes.*;
import static org.junit.jupiter.api.Assertions.*;

/** a linha desenhada enquanto a pessoa fala */
class LiveCurveTest {
    /** entrega o áudio de 20 em 20 ms e guarda o que aparece a cada passo */
    private static List<LiveCurve.View> fala(LiveCurve c, float[] x) {
        Recording rec = new Recording(); float[] b = new float[320]; List<LiveCurve.View> out = new ArrayList<>();
        for (int o = 0; o + 320 <= x.length; o += 320) { System.arraycopy(x, o, b, 0, 320); rec.add(b, 320); c.update(rec); out.add(c.view()); }
        return out;
    }
    private static LiveCurve com(String py) { List<Pinyin.Syl> s = Pinyin.parse(py); return LiveCurve.overMoulds(s, s.stream().mapToInt(Pinyin.Syl::tone).toArray()); }
    private static LiveCurve.View fim(List<LiveCurve.View> vs) { return vs.get(vs.size() - 1); }
    private static long conta(List<LiveCurve.View> vs, LiveCurve.Dir d) { return vs.stream().filter(v -> v.dir() == d).count(); }
    private static float[] voz(double[]... partes) { return ruido(sintetica(junta(partes), 0.3f), 0.0005f, 1); }

    @Test void dizSeEstaSubindoRetaOuCaindo() {
        double[] fora = silencio(40);
        List<LiveCurve.View> sobe = fala(com("ma2"), voz(fora, silaba(140, 40, -3, 0, 3, 6), fora)), reta = fala(com("ma1"), voz(fora, silaba(140, 40, 0, 0, 0), fora)), cai = fala(com("ma4"), voz(fora, silaba(140, 40, 5, 2, -1, -4), fora));
        assertTrue(conta(sobe, LiveCurve.Dir.UP) >= 12 && conta(sobe, LiveCurve.Dir.DOWN) == 0, "subindo: " + conta(sobe, LiveCurve.Dir.UP));
        assertTrue(conta(reta, LiveCurve.Dir.FLAT) >= 12 && conta(reta, LiveCurve.Dir.UP) + conta(reta, LiveCurve.Dir.DOWN) == 0, "reta: " + conta(reta, LiveCurve.Dir.FLAT));
        assertTrue(conta(cai, LiveCurve.Dir.DOWN) >= 12 && conta(cai, LiveCurve.Dir.UP) == 0, "caindo: " + conta(cai, LiveCurve.Dir.DOWN));
        assertEquals(LiveCurve.Dir.NONE, sobe.get(sobe.size() - 1).dir(), "em silêncio não vai para lado nenhum");
    }

    /** 菜刀 tem uma consoante sem voz no meio: a seta não some e volta */
    @Test void aSetaNaoPiscaEntreAsSilabas() {
        List<LiveCurve.View> vs = fala(com("cai4dao1"), voz(silencio(40), silaba(140, 26, 5, 1, -4), silencio(14), silaba(140, 30, 3, 3, 3), silencio(40)));
        int mudou = 0; LiveCurve.Dir antes = LiveCurve.Dir.NONE;
        for (LiveCurve.View v : vs) { if (v.dir() != antes) mudou++; antes = v.dir(); }
        assertEquals(3, mudou, "nada → caindo → reto → nada: " + vs.stream().map(v -> v.dir().name()).toList());
    }

    @Test void comecaNaAlturaDoMoldeFaleGraveOuAgudo() {
        for (double b : new double[]{95, 140, 220, 330}) {
            LiveCurve.View v = fim(fala(com("ma1"), voz(silencio(40), silaba(b, 30, 0, 0, 0), silencio(30))));
            assertEquals(ToneCheck.shape(1, 0, 0.4), v.boxes().get(0).get(0).y()[10], 0.6, b + " Hz");
        }
    }

    @Test void cadaSilabaNaSuaCaixa() {
        List<LiveCurve.View> vs = fala(com("ji1dan4"), voz(silencio(40), silaba(200, 28, 0, 0, 0), silencio(12), silaba(200, 26, 0, -2, -6), silencio(30)));
        LiveCurve.View fim = fim(vs);
        assertEquals(2, fim.boxes().size()); assertEquals(1, fim.box());
        assertEquals(-6 + ToneCheck.DECLINE, fim.boxes().get(1).get(0).y()[24] - fim.boxes().get(0).get(0).y()[14], 1.0, "a 2ª termina 6 semitons abaixo da 1ª, descontada a queda natural da frase");
        // enquanto fala a 1ª, só a caixa 0; e a caixa nunca volta para trás
        int antes = -1; for (LiveCurve.View v : vs) { assertTrue(v.box() >= antes, "voltou da caixa " + antes + " para a " + v.box()); antes = v.box(); }
    }

    @Test void aLinhaNaoSaiDaCaixaPorMaisQueDemore() {
        for (LiveCurve c : List.of(com("ma1"), LiveCurve.free(1))) for (LiveCurve.View v : fala(c, voz(silencio(40), silaba(150, 220, 0, 3, -2, 0), silencio(30))))
            for (List<LiveCurve.Stroke> b : v.boxes()) for (LiveCurve.Stroke s : b) for (int i = 0; i < s.x().length; i++) {
                assertTrue(s.x()[i] >= 0 && s.x()[i] <= 1, "x = " + s.x()[i]); if (i > 0) assertTrue(s.x()[i] >= s.x()[i - 1]);
            }
    }

    @Test void linhaUnicaNaoEntregaNada() {
        LiveCurve c = LiveCurve.free(2);
        assertFalse(c.moulds());
        // começa sempre na mesma altura, seja qual for o tom; as pausas compridas encolhem
        LiveCurve.View v = fim(fala(c, voz(silencio(40), silaba(200, 28, 4, 4, 4), silencio(90), silaba(200, 28, -4, -4, -4), silencio(30))));
        assertEquals(1, v.boxes().size()); assertEquals(2, v.boxes().get(0).size());
        LiveCurve.Stroke a = v.boxes().get(0).get(0), b = v.boxes().get(0).get(1);
        assertEquals(0, a.y()[6], 0.5); assertEquals(-8, b.y()[10], 0.8);
        assertTrue(b.x()[0] - a.x()[a.x().length - 1] < 0.35, "a pausa de 0,9 s ocupa " + (b.x()[0] - a.x()[a.x().length - 1]) + " da caixa");
    }

    /** sem molde, a linha anda inteira para caber: nunca gruda na borda, que pareceria um tom reto */
    @Test void linhaUnicaCabeNaCaixaPorMaisQueAVozVarie() {
        for (double[] v : new double[][]{{0, -9, -17}, {0, 9, 17}, {0, 14, -14, 0}}) {
            LiveCurve.View fim = fim(fala(LiveCurve.free(2), voz(silencio(40), silaba(200, 60, v), silencio(30))));
            float lo = 99, hi = -99; for (LiveCurve.Stroke s : fim.boxes().get(0)) for (float y : s.y()) { lo = Math.min(lo, y); hi = Math.max(hi, y); }
            assertTrue(lo >= ToneArt.LOWEST_FREE - 0.01 && hi <= ToneArt.HIGHEST_FREE + 0.01, "de " + lo + " a " + hi);
            double menor = 99, maior = -99; for (double x : v) { menor = Math.min(menor, x); maior = Math.max(maior, x); }
            assertEquals(Math.min(26, maior - menor), hi - lo, 2.5, "a variação continua a mesma enquanto couber");
        }
    }

    @Test void silencioERuidoNaoDesenham() {
        for (LiveCurve.View v : fala(com("ma1"), ruido(new float[16000 * 2], 0.003f, 3))) { assertEquals(-1, v.box()); assertNull(v.tip()); }
    }

    /** com zumbido da tomada ao fundo a linha só aparece com a voz, e para quando ela para */
    @Test void zumbidoNaoDesenha() {
        for (double hz : new double[]{60, 120, 180}) for (double db : new double[]{-60, -50, -45}) {
            for (LiveCurve.View v : fala(com("ma1"), ruido(zumbido(new float[16000 * 2], hz, db), 0.0004f, 3))) assertNull(v.tip(), hz + " Hz a " + db + " dBFS");
            List<LiveCurve.View> vs = fala(com("ma2ma1"), ruido(zumbido(sintetica(junta(silencio(40), silaba(140, 30, -3, 0, 6), silencio(20), silaba(140, 30, 4, 4), silencio(60)), 0.3f), hz, db), 0.0004f, 1));
            LiveCurve.View v = fim(vs);
            assertEquals(2, v.boxes().size(), hz + " Hz a " + db + " dBFS"); assertEquals(LiveCurve.Dir.NONE, v.dir());
            assertEquals(1, v.boxes().get(1).size(), "um traço só na 2ª sílaba, " + hz + " Hz a " + db + " dBFS");
        }
    }

    /** nas pronúncias nativas: quase todo ponto já nasce na caixa certa e na altura do julgamento */
    @Test void nativosAparecemOndeDepoisSaoJulgados() {
        Lexicon lex = lexicon(); int pontos = 0, caixa = 0, pulos = 0, palavras = 0; List<Double> alt = new ArrayList<>();
        for (Word w : lex.all()) {
            List<Pinyin.Syl> syls = Pinyin.parse(w.py); if (syls.size() < 2) continue;
            float[] x = nativa(w.key); int[] exp = Pinyin.expected(w.zh, syls); Pitch.Track t = Pitch.yin(x); double[] f = Pitch.clean(t);
            int[][] fim = Syllables.find(f, t.rms, -1, -1, syls, null).syl(); ToneCheck.Result r = ToneCheck.check(f, t.rms, -1, -1, null, syls, exp, 1.0);
            LiveCurve c = LiveCurve.overMoulds(syls, exp); Recording rec = new Recording(); float[] b = new float[320]; palavras++;
            int antes = -1;
            for (int o = 0; o + 320 <= x.length; o += 320) {
                System.arraycopy(x, o, b, 0, 320); rec.add(b, 320); c.update(rec);
                LiveCurve.View v = c.view(); int q = Math.min(f.length - 1, Pitch.frames(o + 320) - 1);
                if (v.box() < antes) pulos++; antes = v.box();
                double[] agora = Pitch.clean(rec.track()); boolean comVoz = false;
                for (int i = Math.max(0, agora.length - 6); i < agora.length; i++) comVoz |= agora[i] > 0;
                if (q < 0 || f[q] <= 0 || !comVoz || v.box() < 0) continue;
                for (int k = 0; k < fim.length; k++) if (q >= fim[k][0] && q < fim[k][1]) { pontos++; if (v.box() == k) caixa++; }
            }
            LiveCurve.View v = c.view(); ToneCheck.SylResult s = r.syls().get(0);
            if (s.curve().length > 8 && !v.boxes().isEmpty()) alt.add(Math.abs(v.boxes().get(0).get(0).y()[Math.min(8, v.boxes().get(0).get(0).y().length - 1)] - s.curve()[Math.min(8, s.curve().length - 1)]));
        }
        alt.sort(null);
        System.out.printf("linha ao vivo: %.1f%% dos pontos na caixa certa, %d voltas em %d palavras, altura a %.1f semitom do julgamento (90%%: %.1f)%n", 100.0 * caixa / pontos, pulos, palavras, alt.get(alt.size() / 2), alt.get(alt.size() * 9 / 10));
        assertTrue(caixa >= 0.92 * pontos); assertTrue(pulos <= palavras / 10, "voltas: " + pulos); assertTrue(alt.get(alt.size() / 2) < 1.5);
    }
}
