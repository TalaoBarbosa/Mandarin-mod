package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RecordingTest {
    @Test void medirAosPoucosDaOMesmoQueMedirNoFim() {
        float[] x = Vozes.nativa("gongzuotai");
        Recording r = new Recording(); Random rnd = new Random(2);
        for (int o = 0; o < x.length; ) { int n = Math.min(1 + rnd.nextInt(700), x.length - o); float[] c = new float[n]; System.arraycopy(x, o, c, 0, n); r.add(c, n); o += n; }
        Pitch.Track live = r.track(), whole = Pitch.yin(x);
        assertArrayEquals(x, r.audio());
        assertArrayEquals(whole.f0, live.f0); assertArrayEquals(whole.rms, live.rms); assertArrayEquals(whole.ap, live.ap);
        assertArrayEquals(java.util.Arrays.copyOfRange(x, 100, 900), r.audio(100, 900));
    }

    @Test void gravacaoCompridaCresce() {
        Recording r = new Recording(); float[] c = new float[320];
        for (int i = 0; i < 50 * 12; i++) r.add(c, c.length);   // 12 s: mais que o espaço inicial
        assertEquals(16000 * 12, r.samples()); assertEquals(Pitch.frames(16000 * 12), r.frames());
    }
}
