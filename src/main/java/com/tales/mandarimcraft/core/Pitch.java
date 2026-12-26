package com.tales.mandarimcraft.core;

import java.util.Arrays;

/** Altura da voz (F0) quadro a quadro, pelo método YIN. Áudio mono 16 kHz em float (-1..1). */
public final class Pitch {
    public static final int SR = 16000, HOP = 160; // passo de 10 ms
    public static final double FMIN = 60, FMAX = 500;

    private static final int TMIN = (int) (SR / FMAX), TMAX = (int) (SR / FMIN);
    /**
     * O YIN compara um pedaço da voz com ela mesma um ciclo depois. O pedaço é curto (15 ms) de propósito: com 23 ms, numa
     * voz grave, a altura mudava tanto dentro dele que uma subida ou queda rápida deixava de parecer voz e sumia da medida.
     * O 2º tom saía como "não subiu". (Nativos transpostos para 125 Hz: 87% das palavras certas passavam; agora, 96%.)
     */
    private static final int W = 240;
    /** o que um quadro olha: o pedaço e o maior atraso (32 ms) */
    public static final int FRAME = W + TMAX;

    private Pitch() {}

    /** a medida quadro a quadro: f0 = altura em Hz (0 = não achou), rms = volume, ap = falta de periodicidade (0 = voz limpa, 1 = ruído) */
    public static final class Track {
        public final double[] f0, rms, ap;
        public Track(int n) { f0 = new double[n]; rms = new double[n]; ap = new double[n]; Arrays.fill(ap, 1.0); }
        public int size() { return f0.length; }
    }

    /** tamanho dos dois rascunhos que frame() usa */
    static final int SCRATCH = TMAX + 2;

    /** quantos quadros cabem em tantas amostras */
    public static int frames(int samples) { return Math.max(0, (samples - FRAME) / HOP + 1); }

    /** mede a gravação inteira */
    public static Track yin(float[] x) {
        final Track t = new Track(frames(x.length));
        final double[] d = new double[SCRATCH], cm = new double[SCRATCH], out = new double[3];
        for (int i = 0; i < t.size(); i++) { frame(x, i * HOP, d, cm, out); t.f0[i] = out[0]; t.rms[i] = out[1]; t.ap[i] = out[2]; }
        return t;
    }

    /** mede um quadro (FRAME amostras a partir de o): out = {altura em Hz ou 0, volume, falta de periodicidade}. ~0,1 ms. */
    static void frame(float[] x, int o, double[] d, double[] cm, double[] out) {
        double e = 0;
        for (int k = 0; k < FRAME; k++) e += (double) x[o + k] * x[o + k];
        out[0] = 0; out[1] = Math.sqrt(e / FRAME); out[2] = 1;
        if (out[1] < 1e-5) return;   // zeros (microfone com corte de ruído): iguais a si mesmos em qualquer atraso, passariam por voz de 500 Hz
        for (int tau = 1; tau <= TMAX; tau++) {
            double s = 0;
            for (int k = 0; k < W; k++) { double dd = x[o + k] - x[o + k + tau]; s += dd * dd; }
            d[tau] = s;
        }
        cm[0] = 1; double cs = 0;
        for (int tau = 1; tau <= TMAX; tau++) { cs += d[tau]; cm[tau] = d[tau] * tau / Math.max(cs, 1e-12); }
        int tau = -1;
        for (int k = TMIN; k < TMAX; k++) {
            if (cm[k] < 0.15) { while (k + 1 < TMAX && cm[k + 1] < cm[k]) k++; tau = k; break; }
        }
        if (tau < 0) {
            int best = TMIN;
            for (int k = TMIN; k < TMAX; k++) if (cm[k] < cm[best]) best = k;
            if (cm[best] < 0.5) tau = best;
        }
        if (tau > 0) {
            double sh = 0;
            double a0 = cm[tau - 1], b0 = cm[tau], c0 = cm[tau + 1], den = a0 - 2 * b0 + c0;
            if (Math.abs(den) > 1e-12) sh = 0.5 * (a0 - c0) / den;
            out[0] = SR / (tau + sh); out[2] = cm[tau];
        }
    }

    /** falta de periodicidade: até SURE é voz; até SOFT só se continua, sem salto maior que STEP semitons, um trecho que já é voz */
    static final double SURE = 0.3, SOFT = 0.45, STEP = 2.5;
    /** voz mais fraca que esta parte do volume mais alto não conta */
    static final double QUIET = 0.06;
    /**
     * Nem mais fraca que tantas vezes o momento mais silencioso da gravação: o zumbido da tomada e a música do jogo também têm
     * altura, e enchiam as pausas de "voz". Isto sobe o corte no máximo outras tantas vezes, para não levar a fala junto.
     */
    private static final double ABOVE_NOISE = 3;

    /** o volume que separa o som do silêncio: esta parte do momento mais alto da voz, ou mais, se há ruído no fundo */
    static double quiet(Track t, double part) {
        double loudest = 0;
        for (int i = 0; i < t.size(); i++) if (t.ap[i] <= SURE) loudest = Math.max(loudest, t.rms[i]);   // só da voz: uma batida no microfone não conta
        double[] r = t.rms.clone();
        Arrays.sort(r);
        double quiet = part * loudest, noise = r.length > 20 ? r[r.length / 20] : 0;
        return Math.max(quiet, Math.min(ABOVE_NOISE * quiet, ABOVE_NOISE * noise));
    }

    /**
     * Tira o que não é voz (pouca energia ou sem periodicidade), conserta os erros de oitava do YIN, recupera as pontas
     * rápidas (o fim do 2º e do 4º tom) e apaga trechos curtos demais.
     *
     * Erro de oitava é o YIN pular exatamente uma oitava (12 semitons) de um quadro para o seguinte: a voz de verdade
     * não muda mais que ~1 semitom em 10 ms, então isso só pode ser erro de medida. Antes cada quadro era comparado com a
     * mediana da fala inteira, e o que ficasse a mais de ~8 semitons abaixo (ou ~10 acima) dela era dobrado (ou cortado
     * pela metade). Quem varia muito a voz (um 2º tom bem subido, um 3º tom bem baixo, uma sílaba gritada e a outra não)
     * tinha a subida cortada pela metade: no desenho a voz aparecia caindo, e o mod dizia "não subiu".
     */
    public static double[] clean(Track t) {
        final int n = t.size();
        final double[] f = t.f0.clone();
        final double quiet = quiet(t, QUIET);
        for (int i = 0; i < n; i++) if (t.rms[i] < quiet || t.ap[i] > SURE) f[i] = 0;
        dropCrumbs(f);
        fixOctaveJumps(f);
        for (int i = 1; i < n; i++) grow(f, t, quiet, i, i - 1);
        for (int i = n - 2; i >= 0; i--) grow(f, t, quiet, i, i + 1);
        final double m = median(f);
        if (m <= 0) return f;
        fixFarStretches(f, m);
        for (int i = 1; i < n - 1; i++) {
            if (f[i] > 0 && f[i - 1] > 0 && f[i + 1] > 0) {
                double a = st(f[i - 1]), b = st(f[i]), c = st(f[i + 1]);
                if (Math.abs(b - a) > 2.5 && Math.abs(b - c) > 2.5) f[i] = 0;
            }
        }
        int i = 0;
        while (i < n) {
            if (f[i] > 0) {
                int j = i;
                while (j < n && f[j] > 0) j++;
                if (j - i < 4) Arrays.fill(f, i, j, 0);
                i = j;
            } else i++;
        }
        return f;
    }

    /** um ou dois quadros soltos, longe dos vizinhos, são erro de medida; antes, um só fazia a sílaba inteira ser "consertada" para a oitava dele */
    private static void dropCrumbs(double[] f) {
        for (int i = 0, s = -1; i <= f.length; i++) {
            boolean ends = i == f.length || f[i] <= 0 || s >= 0 && Math.abs(st(f[i]) - st(f[i - 1])) > JUMP;
            if (ends && s >= 0) { if (i - s < 3) Arrays.fill(f, s, i, 0); s = -1; }
            if (s < 0 && i < f.length && f[i] > 0) s = i;
        }
    }

    /** o quadro i, menos periódico, continua o vizinho (que já é voz)? Então é voz também */
    private static void grow(double[] f, Track t, double quiet, int i, int next) {
        if (f[i] > 0 || f[next] <= 0 || t.f0[i] <= 0 || t.rms[i] < quiet || t.ap[i] > SOFT) return;
        for (double k : new double[]{1, 2, 0.5}) if (Math.abs(st(t.f0[i] * k) - st(f[next])) <= STEP) { f[i] = t.f0[i] * k; return; }
    }

    static double st(double hz) { return 12 * Math.log(hz / 100.0) / Math.log(2); }

    /** salto maior que isto entre dois quadros com voz seguidos (ou com até MAX_GAP quadros sem voz no meio) é erro de medida */
    static final double JUMP = 5.0;
    static final int MAX_GAP = 3;

    /**
     * Conserta pulos de oitava dentro de cada trecho contínuo de voz: parte o trecho onde há salto > JUMP semitons; o
     * pedaço mais comprido é o certo; andando para os lados a partir dele, um pedaço que chega com salto de 12 ± 3
     * semitons em relação ao vizinho (já consertado) volta uma oitava. Entre sílabas (silêncio maior que MAX_GAP) não
     * compara: ali a voz pode mesmo mudar bastante.
     */
    static void fixOctaveJumps(double[] f) {
        for (int i = 0, e; i < f.length; i = e) {
            e = stretchEnd(f, i);
            if (f[i] > 0) fixStretch(f, i, e);
        }
    }

    /** onde acaba o trecho contínuo de voz que começa em i (aguenta até MAX_GAP quadros sem voz no meio); i + 1 se ali não há voz */
    private static int stretchEnd(double[] f, int i) {
        int last = i;
        if (f[i] > 0) for (int j = i; j < f.length && (f[j] > 0 || j - last <= MAX_GAP); j++) if (f[j] > 0) last = j;
        return last + 1;
    }

    /**
     * Um trecho inteiro a mais de 14 semitons da mediana m da fala não é voz da mesma palavra: é oitava errada do começo
     * ao fim. Volta uma oitava se isso o põe no lugar, senão apaga. Um trecho que só passa dos 14 na ponta fica como está:
     * é uma subida ou descida grande de verdade.
     */
    private static void fixFarStretches(double[] f, double m) {
        for (int i = 0, e; i < f.length; i = e) {
            e = stretchEnd(f, i);
            if (f[i] <= 0) continue;
            double d = st(median(Arrays.copyOfRange(f, i, e))) - st(m);
            if (Math.abs(d) <= 14) continue;
            double k = Math.abs(d - Math.signum(d) * 12) <= 9 ? Math.pow(2, -Math.signum(d)) : 0;
            for (int j = i; j < e; j++) f[j] *= k;
        }
    }

    private static void fixStretch(double[] f, int s, int e) {
        java.util.List<int[]> pieces = new java.util.ArrayList<>();
        int start = -1, prev = -1;
        for (int k = s; k < e; k++) {
            if (f[k] <= 0) continue;
            if (prev >= 0 && Math.abs(st(f[k]) - st(f[prev])) > JUMP) { pieces.add(new int[]{start, prev + 1}); start = k; }
            if (start < 0) start = k;
            prev = k;
        }
        if (start >= 0) pieces.add(new int[]{start, prev + 1});
        if (pieces.size() < 2) return;
        int anchor = 0;
        for (int p = 1; p < pieces.size(); p++) if (voiced(f, pieces.get(p)) > voiced(f, pieces.get(anchor))) anchor = p;
        for (int p = anchor + 1; p < pieces.size(); p++) shiftIfOctave(f, pieces.get(p), edge(f, pieces.get(p - 1), false), edge(f, pieces.get(p), true));
        for (int p = anchor - 1; p >= 0; p--) shiftIfOctave(f, pieces.get(p), edge(f, pieces.get(p + 1), true), edge(f, pieces.get(p), false));
    }

    private static int voiced(double[] f, int[] p) { int c = 0; for (int k = p[0]; k < p[1]; k++) if (f[k] > 0) c++; return c; }

    /** a altura (semitons) na ponta do pedaço: mediana dos 3 primeiros (first) ou dos 3 últimos quadros com voz */
    private static double edge(double[] f, int[] p, boolean first) {
        double[] v = new double[3];
        int c = 0;
        if (first) { for (int k = p[0]; k < p[1] && c < 3; k++) if (f[k] > 0) v[c++] = st(f[k]); }
        else { for (int k = p[1] - 1; k >= p[0] && c < 3; k--) if (f[k] > 0) v[c++] = st(f[k]); }
        double[] a = Arrays.copyOf(v, c);
        Arrays.sort(a);
        return a[a.length / 2];
    }

    /** o pedaço chega no vizinho com um salto de uma oitava (12 ± 3 semitons): volta uma oitava */
    private static void shiftIfOctave(double[] f, int[] p, double neighbor, double mine) {
        double d = mine - neighbor;
        double k = Math.abs(d - 12) < 3 ? 0.5 : Math.abs(d + 12) < 3 ? 2 : 1;
        if (k == 1) return;
        for (int i = p[0]; i < p[1]; i++) if (f[i] > 0) f[i] *= k;
    }

    /** mediana dos valores > 0 (0 se não houver) */
    public static double median(double[] v) {
        int c = 0;
        for (double x : v) if (x > 0) c++;
        if (c == 0) return 0;
        double[] a = new double[c]; c = 0;
        for (double x : v) if (x > 0) a[c++] = x;
        Arrays.sort(a);
        return a.length % 2 == 1 ? a[a.length / 2] : (a[a.length / 2 - 1] + a[a.length / 2]) / 2;
    }
}
