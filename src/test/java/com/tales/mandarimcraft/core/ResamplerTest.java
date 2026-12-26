package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ResamplerTest {
    private static float[] seno(double hz, int rate, int n) { float[] x = new float[n]; for (int i = 0; i < n; i++) x[i] = (float) (0.5 * Math.sin(2 * Math.PI * hz * i / rate)); return x; }
    /** volume do miolo, sem as pontas do filtro */
    private static double rms(float[] y) { double e = 0; int a = y.length / 4, b = y.length * 3 / 4; for (int i = a; i < b; i++) e += y[i] * y[i]; return Math.sqrt(e / (b - a)); }

    @Test void oTamanhoDosPedacosNaoMudaNada() {
        for (int rate : new int[]{48000, 44100, 22050}) {
            float[] x = new float[rate]; Random r = new Random(1); for (int i = 0; i < x.length; i++) x[i] = (float) (r.nextGaussian() * 0.1);
            float[] whole = new Resampler(rate, 16000).add(x, x.length);
            Resampler s = new Resampler(rate, 16000); float[] parts = new float[whole.length]; int k = 0;
            for (int o = 0; o < x.length; ) { int n = Math.min(1 + r.nextInt(2000), x.length - o); float[] c = new float[n]; System.arraycopy(x, o, c, 0, n); float[] y = s.add(c, n); System.arraycopy(y, 0, parts, k, y.length); k += y.length; o += n; }
            assertEquals(whole.length, k, rate + " Hz");
            assertArrayEquals(whole, parts, rate + " Hz");
            assertTrue(Math.abs(whole.length - 16000) < 40, "1 s dá 16000 amostras: " + whole.length);
        }
    }

    @Test void guardaAVozETiraOQueDobraria() {
        double ref = 0.5 / Math.sqrt(2);
        for (int rate : new int[]{48000, 44100}) {
            for (double hz : new double[]{120, 1000, 5000}) assertEquals(1, rms(new Resampler(rate, 16000).add(seno(hz, rate, rate), rate)) / ref, 0.03, hz + " Hz a " + rate);
            for (double hz : new double[]{9000, 12000, 15000}) assertTrue(rms(new Resampler(rate, 16000).add(seno(hz, rate, rate), rate)) / ref < 0.01, hz + " Hz tem que sumir (a " + rate + ")");
        }
    }

    @Test void dezesseisMilPassaDireto() { float[] x = seno(300, 16000, 500); assertArrayEquals(x, new Resampler(16000, 16000).add(x, x.length)); }
}
