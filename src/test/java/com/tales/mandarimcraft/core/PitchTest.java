package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import static com.tales.mandarimcraft.core.Vozes.*;
import static org.junit.jupiter.api.Assertions.*;

class PitchTest {
    private static double st(double a, double b) { return 12 * Math.log(a / b) / Math.log(2); }

    /** um track de mentira: hz (0 = sem voz), com volume e periodicidade bons onde há voz */
    private static Pitch.Track track(double[] hz) {
        Pitch.Track t = new Pitch.Track(hz.length);
        for (int i = 0; i < hz.length; i++) { t.f0[i] = hz[i]; t.rms[i] = hz[i] > 0 ? 0.2 : 0.001; t.ap[i] = hz[i] > 0 ? 0.05 : 1.0; }
        return t;
    }

    @Test void medeAAlturaDeUmaVozSintetica() {
        for (double hz : new double[]{80, 110, 150, 220, 330, 440}) {
            double m = Pitch.median(Pitch.clean(Pitch.yin(sintetica(silaba(hz, 40, 0, 0), 0.3f))));
            assertEquals(0, st(m, hz), 0.15, hz + " Hz medido como " + m);
        }
    }

    @Test void acompanhaUmaSubida() {
        double[] c = Pitch.clean(Pitch.yin(sintetica(junta(silencio(10), silaba(140, 45, -4, -4, -2, 4), silencio(10)), 0.3f)));
        double first = 0, last = 0; for (double v : c) if (v > 0) { if (first == 0) first = v; last = v; }
        assertTrue(st(last, first) > 5.5, "subiu só " + st(last, first));
    }

    /** numa voz grave a altura muda muito dentro de um ciclo: com o pedaço comprido de antes, uma queda destas sumia inteira */
    @Test void vozGraveQueCaiOuSobeRapidoNaoSome() {
        double[][] a = {{800}, {1200}, {2500}}, ai = {{800, 300}, {1200, 2200}, {2500, 2900}};
        for (double b : new double[]{105, 120, 140}) {   // 8 semitons em 0,16 s
            double[] cai = variacao(vogal(junta(silencio(20), silaba(b, 16, 4, -4), silencio(20)), 0.4f, a));
            double[] sobe = variacao(vogal(junta(silencio(20), silaba(b, 16, -4, 4), silencio(20)), 0.4f, ai));
            assertTrue(cai[0] >= 13 && Math.abs(cai[1] + 7) < 1.5, "caindo, " + b + " Hz: mediu " + cai[1] + " em " + cai[0] + " quadros");
            assertTrue(sobe[0] >= 13 && Math.abs(sobe[1] - 7) < 1.5, "subindo, " + b + " Hz: mediu " + sobe[1] + " em " + sobe[0] + " quadros");
        }
    }
    /** {quadros com voz, semitons do primeiro ao último} */
    private static double[] variacao(float[] x) {
        double first = 0, last = 0; int n = 0;
        for (double v : Pitch.clean(Pitch.yin(ruido(x, 0.0005f, 1)))) if (v > 0) { if (first == 0) first = v; last = v; n++; }
        return new double[]{n, n == 0 ? 0 : st(last, first)};
    }

    /** um quadro solto na oitava errada não pode arrastar a sílaba inteira para lá */
    @Test void quadroSoltoNaoPuxaASilaba() {
        double[] hz = junta(silencio(5), silaba(230, 30, 0, 0), silencio(8), silaba(210, 21, 0, 1), silencio(2), new double[]{94}, silencio(5));
        double[] c = Pitch.clean(track(hz));
        for (int i = 43; i < 64; i++) assertEquals(0, st(c[i], hz[i]), 0.01, "quadro " + i);
    }

    /** o fim de uma subida é menos periódico: vale se continua a voz; sozinho, não */
    @Test void aPontaMenosPeriodicaValeSeContinuaAVoz() {
        double[] hz = junta(silencio(5), silaba(140, 24, -4, 4), silencio(10), silaba(140, 8, 0, 0), silencio(5));
        Pitch.Track t = track(hz);
        for (int i = 23; i < 29; i++) t.ap[i] = 0.4;
        for (int i = 39; i < 47; i++) t.ap[i] = 0.4;
        double[] c = Pitch.clean(t);
        for (int i = 23; i < 29; i++) assertEquals(0, st(c[i], hz[i]), 0.01, "quadro " + i);
        for (int i = 39; i < 47; i++) assertEquals(0, c[i], "quadro " + i);
    }

    /** o caso real de quem joga: duas sílabas em volta de 130 Hz e um 2º tom que sobe uma oitava. Antes o fim da subida era cortado pela metade. */
    @Test void subidaGrandeDeSegundoTomFicaInteira() {
        double[] hz = junta(silencio(5), silaba(130, 30, 1, -1), silencio(8), silaba(130, 25, 0, -1), silencio(8), silaba(150, 30, 0, 12), silencio(5));
        double[] c = Pitch.clean(track(hz)); int tai = 5 + 30 + 8 + 25 + 8;
        for (int i = tai; i < tai + 30; i++) assertEquals(0, st(c[i], hz[i]), 0.01);
    }

    @Test void terceiroTomBemBaixoFicaOndeEsta() {
        double[] hz = junta(silencio(5), silaba(220, 30, 0, 0), silencio(8), silaba(180, 15, 0, -11), silaba(95, 15, 0, 5), silencio(5));
        assertEquals(0, st(Pitch.clean(track(hz))[5 + 30 + 8 + 14], 95), 0.2);
    }

    @Test void puloDeOitavaEhConsertado() {
        double[] hz = junta(silencio(5), silaba(200, 40, 0, 1), silencio(5)); double[] ruim = hz.clone();
        for (int i = 20; i < 26; i++) ruim[i] /= 2;   // no meio, uma oitava abaixo
        for (int i = 5; i < 9; i++) ruim[i] *= 2;     // no começo, uma oitava acima
        double[] c = Pitch.clean(track(ruim));
        for (int i = 9; i < 45; i++) assertEquals(0, st(c[i], hz[i]), 0.01, "quadro " + i);
        for (int i = 5; i < 9; i++) assertTrue(c[i] == 0 || Math.abs(st(c[i], hz[i])) < 0.01, "quadro " + i);
    }

    /** um trecho inteiro medido uma oitava e pouco fora do lugar não é voz de verdade da mesma palavra */
    @Test void trechoInteiroNaOitavaErradaVolta() {
        double[] hz = junta(silencio(5), silaba(200, 40, 0, 1), silencio(10), silaba(200, 30, 4, -4), silencio(5)), ruim = hz.clone();
        for (int i = 55; i < 85; i++) ruim[i] /= 4;   // duas oitavas abaixo: 12 volta, o resto fica perto
        double[] c = Pitch.clean(track(ruim));
        for (int i = 55; i < 85; i++) assertTrue(c[i] == 0 || Math.abs(st(c[i], hz[i])) <= 12.01, "quadro " + i);
        for (int i = 5; i < 45; i++) assertEquals(0, st(c[i], hz[i]), 0.01, "quadro " + i);
    }

    /** o que a linha ao vivo mostra é o que vai ser julgado: limpar só o que já chegou quase nunca muda depois */
    @Test void oQueApareceAoVivoEhOQueValeNoFim() {
        int shown = 0, wrong = 0;
        for (Word w : lexicon().all()) {
            Pitch.Track t = Pitch.yin(nativa(w.key)); double[] end = Pitch.clean(t); VoiceGate gate = new VoiceGate();
            for (int m = 0; m < t.size(); m++) {
                gate.frame(t.rms[m], t.ap[m]);
                if (!gate.started() || m % 5 != 0) continue;
                Pitch.Track h = new Pitch.Track(m + 1);
                System.arraycopy(t.f0, 0, h.f0, 0, m + 1); System.arraycopy(t.rms, 0, h.rms, 0, m + 1); System.arraycopy(t.ap, 0, h.ap, 0, m + 1);
                double[] now = Pitch.clean(h);
                for (int i = gate.startFrame(); i <= m; i++) if (now[i] > 0) { shown++; if (end[i] <= 0 || Math.abs(st(now[i], end[i])) > 1) wrong++; }
            }
        }
        assertTrue(shown > 50000 && wrong < 0.02 * shown, wrong + " de " + shown + " pontos mudaram depois");
    }

    /** um cabo mudo entrega zeros exatos: a conta do YIN dava ali uma "voz" perfeita de 500 Hz */
    @Test void silencioDigitalNaoTemAltura() {
        Pitch.Track t = Pitch.yin(new float[16000]);
        for (int i = 0; i < t.size(); i++) { assertEquals(0, t.f0[i], "quadro " + i); assertTrue(t.ap[i] >= 0.3, "quadro " + i); }
        assertEquals(0, Pitch.median(Pitch.clean(t)));
    }
}
