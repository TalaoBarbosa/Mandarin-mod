package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static com.tales.mandarimcraft.core.Vozes.*;
import static org.junit.jupiter.api.Assertions.*;

class VoiceGateTest {
    private static Recording grava(float[] x) { Recording r = new Recording(); for (int o = 0; o < x.length; o += 320) { int n = Math.min(320, x.length - o); float[] c = new float[n]; System.arraycopy(x, o, c, 0, n); r.add(c, n); } return r; }

    @Test void cliquesETeclasNaoSaoFala() {
        float[] x = ruido(new float[16000 * 3], 0.0008f, 3); Random r = new Random(5);
        for (int c = 0; c < 12; c++) { int o = 4000 + c * 3500; for (int i = 0; i < 500; i++) x[o + i] += (float) (r.nextGaussian() * 0.3 * Math.exp(-i / 90.0)); }   // estalos curtos e altos
        assertFalse(grava(x).speaking());
    }

    @Test void vozComecaETermina() {
        float[] x = ruido(sintetica(junta(silencio(60), silaba(130, 35, 0, 0), silencio(12), silaba(130, 35, 0, 2), silencio(80)), 0.2f), 0.0008f, 3);
        Recording r = grava(x);
        assertTrue(r.speaking());
        assertTrue(Math.abs(r.speechStart() - (60 - VoiceGate.LEAD)) <= 5, "começo em " + r.speechStart());
        assertTrue(Math.abs(r.silentMs() - 770) <= 60, "silêncio de " + r.silentMs() + " ms");
    }

    @Test void falarAssimQueAbreOMicrofone() {   // o 1º quadro já com voz não pode virar "ruído de fundo"
        Recording r = grava(sintetica(junta(silaba(130, 40, 0, 0), silencio(40)), 0.2f));
        assertTrue(r.speaking());
        assertTrue(r.silentMs() >= 330, "silêncio de " + r.silentMs() + " ms");
    }

    /** há microfone que abre mandando zeros: o ruído de fundo dele não pode virar uma fala que não acaba */
    @Test void microfoneQueAbreMandandoZeros() {
        for (int zeros : new int[]{3, 6, 15}) {
            float[] x = ruido(sintetica(junta(silencio(150), silaba(130, 35, 0, 0), silencio(80)), 0.2f), 0.0085f, 3);
            java.util.Arrays.fill(x, 0, zeros * Pitch.HOP, 0);
            Recording r = grava(x);
            assertTrue(Math.abs(r.speechStart() - (150 - VoiceGate.LEAD)) <= 8, zeros + " quadros zerados: começo em " + r.speechStart());
            assertTrue(r.silentMs() >= 600, "silêncio de " + r.silentMs() + " ms");
        }
    }

    @Test void vozBaixaConta() { assertTrue(grava(ruido(sintetica(junta(silencio(40), silaba(120, 40, 0, 0), silencio(40)), 0.02f), 0.0006f, 9)).speaking()); }

    @Test void silencioNaoEhFala() { Recording r = grava(ruido(new float[16000 * 2], 0.001f, 1)); assertFalse(r.speaking()); assertEquals(-1, r.speechStart()); assertEquals(0, r.silentMs()); }

    /** o zumbido da rede elétrica (60 Hz e os dobros) tem altura como uma voz, mas não começa nem para */
    @Test void zumbidoDaTomadaNaoEhFala() {
        for (double hz : new double[]{60, 120, 180}) for (double db = -60; db <= -40; db += 5) {
            assertFalse(grava(ruido(zumbido(new float[16000 * 3], hz, db), 0.0004f, 2)).speaking(), hz + " Hz a " + db + " dBFS");
            // e quem fala por cima dele ainda é percebido, começo e fim
            Recording r = grava(ruido(zumbido(sintetica(junta(silencio(60), silaba(150, 40, 0, 2), silencio(80)), 0.3f), hz, db), 0.0004f, 2));
            assertTrue(r.speaking(), hz + " Hz a " + db + " dBFS"); assertTrue(Math.abs(r.speechStart() - (60 - VoiceGate.LEAD)) <= 5, "começo em " + r.speechStart());
            assertTrue(Math.abs(r.silentMs() - 770) <= 60, hz + " Hz a " + db + " dBFS: silêncio de " + r.silentMs() + " ms");
        }
    }

    @Test void todasAsVozesNativasSaoPercebidas() {
        for (Word w : lexicon().all()) { Recording r = grava(baixa(nativa(w.key))); assertTrue(r.speaking(), w + " (baixa)"); assertTrue(r.silentMs() >= 400, w + ": silêncio de " + r.silentMs() + " ms"); }
    }
}
