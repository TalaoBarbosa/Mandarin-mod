package com.tales.mandarimcraft.core;

import com.jcraft.jorbis.Info;
import com.jcraft.jorbis.VorbisFile;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Áudio para os testes: as pronúncias nativas que vêm no próprio mod, e vozes sintéticas. */
final class Vozes {
    private Vozes() {}

    static Lexicon lexicon() {
        try (InputStream in = Vozes.class.getResourceAsStream("/mandarimcraft/vocab.json")) {
            return Lexicon.read(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    /** a pronúncia nativa de uma palavra do mod, em 16 kHz, com 0,3 s de silêncio antes e 0,7 s depois (como no jogo) */
    static float[] nativa(String key) {
        String path = "/assets/mandarimcraft/sounds/w/" + key + ".ogg";
        try (InputStream in = Vozes.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("sem som: " + path);
            VorbisFile vf = new VorbisFile(new BufferedInputStream(in), null, 0);
            Info info = vf.getInfo(-1);
            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            byte[] b = new byte[4096]; int[] section = new int[1];
            // o leitor pronto da JOrbis (o mesmo decodificador do Minecraft) não é público; 16 bits com sinal, big endian (o
            // caminho little endian dela sai embaralhado)
            Method read = VorbisFile.class.getDeclaredMethod("read", byte[].class, int.class, int.class, int.class, int.class, int[].class);
            read.setAccessible(true);
            for (int n; (n = (int) read.invoke(vf, b, b.length, 1, 2, 1, section)) > 0; ) pcm.write(b, 0, n);
            byte[] raw = pcm.toByteArray();
            int ch = info.channels, n = raw.length / 2 / ch;
            float[] x = new float[n + info.rate];   // folga no fim para o conversor soltar tudo
            for (int i = 0; i < n; i++) { int s = 0; for (int c = 0; c < ch; c++) { int o = 2 * (i * ch + c); s += (short) ((raw[o + 1] & 0xff) | (raw[o] << 8)); } x[i] = s / (float) ch / 32768f; }
            float[] y = new Resampler(info.rate, 16000).add(x, x.length);
            int m = Math.min(y.length, (int) (n * 16000L / info.rate));
            float[] out = new float[4800 + m + 11200];
            System.arraycopy(y, 0, out, 4800, m);
            return out;
        } catch (Exception e) { throw new IllegalStateException(path, e); }
    }

    /** a mesma fala, bem baixa (o pico de volume em -36 dBFS, como num notebook com o ganho no chão) e com o chiado do microfone */
    static float[] baixa(float[] x) {
        double pico = 0;
        for (double r : Pitch.yin(x).rms) pico = Math.max(pico, r);
        return ruido(ganho(x, (float) (0.015 / pico)), 0.0004f, 7);
    }

    static float[] ganho(float[] x, float g) { float[] y = new float[x.length]; for (int i = 0; i < x.length; i++) y[i] = Math.max(-1, Math.min(1, x[i] * g)); return y; }

    static float[] ruido(float[] x, float rms, long seed) { Random r = new Random(seed); float[] y = x.clone(); for (int i = 0; i < y.length; i++) y[i] += (float) (r.nextGaussian() * rms); return y; }

    /** zumbido da tomada por cima do áudio: um tom puro e constante, que tem altura como uma voz. db = volume (RMS) em dBFS */
    static float[] zumbido(float[] x, double hz, double db) {
        double a = Math.sqrt(2) * Math.pow(10, db / 20); float[] y = x.clone();
        for (int i = 0; i < y.length; i++) y[i] += (float) (a * Math.sin(2 * Math.PI * hz * i / 16000));
        return y;
    }

    /** voz sintética (som rico em harmônicos) seguindo uma curva de altura; hz = 0 é silêncio. Um ponto a cada 10 ms. */
    static float[] sintetica(double[] hz, float amp) {
        float[] x = new float[hz.length * 160];
        double ph = 0;
        for (int i = 0; i < x.length; i++) {
            double f = hz[i / 160];
            if (f <= 0) { ph = 0; continue; }
            ph += f / 16000;
            double s = 0;
            for (int h = 1; h <= 8; h++) s += Math.sin(2 * Math.PI * h * ph) / h;
            x[i] = (float) (amp * s / 1.6);
        }
        return x;
    }

    /**
     * uma vogal como a da boca: pulsos da garganta passando pelas ressonâncias (formantes, em Hz). Ao contrário de
     * sintetica(), a forma da onda muda enquanto a altura muda, que é o que confunde quem mede uma voz grave.
     */
    static float[] vogal(double[] hz, float amp, double[]... formantes) {
        float[] x = new float[hz.length * 160];
        double ph = 0, sobra = 0, sopro = 0; double[][] y = new double[formantes.length][2];
        for (int i = 0; i < x.length; i++) {
            double f = hz[i / 160], in = sobra; sobra = 0;
            if (f > 0 && (ph += f / 16000) >= 1) { ph -= 1; double atraso = ph / (f / 16000); in += atraso; sobra = 1 - atraso; }   // o pulso cai entre duas amostras
            double t = i / (double) x.length, v = sopro = in + 0.9 * sopro;   // a garganta tem mais grave que agudo
            for (int k = 0; k < formantes.length; k++) {   // cada ressonância vai do primeiro ao último valor dado
                double[] q = formantes[k]; double fr = q[0] + (q[q.length - 1] - q[0]) * t, r = Math.exp(-Math.PI * 80 / 16000);
                double z = v + 2 * r * Math.cos(2 * Math.PI * fr / 16000) * y[k][0] - r * r * y[k][1];
                y[k][1] = y[k][0]; y[k][0] = z; v = z * (1 - r);
            }
            x[i] = (float) v;
        }
        float m = 1e-9f; for (float v : x) m = Math.max(m, Math.abs(v));
        for (int i = 0; i < x.length; i++) x[i] *= amp / m;
        return x;
    }

    static float[] junta(float[]... parts) { int n = 0, o = 0; for (float[] p : parts) n += p.length; float[] y = new float[n]; for (float[] p : parts) { System.arraycopy(p, 0, y, o, p.length); o += p.length; } return y; }
    /** só a parte falada, sem o silêncio das pontas */
    static float[] fala(float[] x) {
        double[] r = Pitch.yin(x).rms; double max = Arrays.stream(r).max().orElse(0); int a = 0, b = r.length - 1;
        while (a < b && r[a] < 0.02 * max) a++; while (b > a && r[b] < 0.02 * max) b--;
        return emenda(x, a * Pitch.HOP, Math.min(x.length, b * Pitch.HOP + Pitch.FRAME));
    }
    static double[] junta(double[]... parts) { List<Double> l = new ArrayList<>(); for (double[] p : parts) for (double v : p) l.add(v); return l.stream().mapToDouble(Double::doubleValue).toArray(); }
    static double[] silencio(int quadros) { return new double[quadros]; }

    /** uma sílaba de n quadros passando pelos pontos dados (semitons em volta de base Hz) */
    static double[] silaba(double base, int n, double... pts) {
        double[] f = new double[n];
        for (int i = 0; i < n; i++) { double x = i / (double) (n - 1) * (pts.length - 1); int a = Math.min(pts.length - 2, (int) x); f[i] = base * Math.pow(2, (pts[a] + (pts[a + 1] - pts[a]) * (x - a)) / 12); }
        return f;
    }

    /** o ponto (em amostras) onde a sílaba k de uma palavra acaba e a seguinte ainda não começou */
    private static int fronteira(float[] x, Pitch.Track t, int[][] c, int k) {
        int lo = Math.max(c[k - 1][1] - 1, 0), hi = Math.min(Math.max(lo + 1, c[k][0]), t.size() - 1), best = lo;
        for (int i = lo; i <= hi; i++) if (t.rms[i] < t.rms[best]) best = i;
        return Math.min(x.length, best * Pitch.HOP + Pitch.FRAME / 2);
    }
    private static int[][] silabas(Word w, float[] x, Pitch.Track t) { return Syllables.find(Pitch.clean(t), t.rms, -1, -1, Pinyin.parse(w.py), null).syl(); }

    /** a palavra dita como quem está aprendendo: uma pausa de min a max quadros (de 10 ms) entre as sílabas */
    static float[] comPausas(Word w, float[] x, int min, int max, long seed) {
        Pitch.Track t = Pitch.yin(x); int[][] c = silabas(w, x, t); Random r = new Random(seed);
        List<float[]> parts = new ArrayList<>(); int from = 0;
        for (int k = 1; k < c.length; k++) { int at = fronteira(x, t, c, k); parts.add(emenda(x, from, at)); parts.add(new float[(min + r.nextInt(max - min)) * Pitch.HOP]); from = at; }
        parts.add(emenda(x, from, x.length));
        int n = 0; for (float[] p : parts) n += p.length;
        float[] y = new float[n]; int o = 0; for (float[] p : parts) { System.arraycopy(p, 0, y, o, p.length); o += p.length; }
        return ruido(y, 0.0008f, seed);
    }

    /** só as primeiras sílabas da palavra, e depois silêncio */
    static float[] metade(Word w, float[] x, int silabas, long seed) {
        Pitch.Track t = Pitch.yin(x);
        float[] p = emenda(x, 0, fronteira(x, t, silabas(w, x, t), silabas));
        return ruido(Arrays.copyOf(p, p.length + Pitch.SR * 7 / 10), 0.0008f, seed);
    }

    /** um pedaço, com as pontas suavizadas para não estalar */
    private static float[] emenda(float[] x, int from, int to) {
        float[] p = Arrays.copyOfRange(x, from, to); int m = Math.min(80, p.length / 2);
        for (int i = 0; i < m; i++) { p[i] *= (i + 1f) / m; p[p.length - 1 - i] *= (i + 1f) / m; }
        return p;
    }
}
