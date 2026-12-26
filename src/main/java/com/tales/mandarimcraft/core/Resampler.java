package com.tales.mandarimcraft.core;

import java.util.Arrays;

/**
 * Passa o áudio do microfone (48 ou 44,1 kHz) para 16 kHz aos pedaços, conforme ele chega: o tamanho dos pedaços não
 * muda o resultado. Filtro passa-baixa de verdade (sinc com janela de Hann): a média simples de antes deixava o chiado
 * de "s", "sh" e "x" (acima de 8 kHz) dobrar para dentro da faixa da voz e confundir o reconhecedor.
 */
public final class Resampler {
    private static final int PHASES = 128, ZEROS = 16;

    private final double step;       // quantas amostras do microfone para cada uma de saída
    private final int half;          // meia largura do filtro, em amostras do microfone
    private final float[][] taps;    // um filtro para cada fração da posição
    private float[] in;
    private int have;                // amostras guardadas em in (começa com a metade do filtro em silêncio)
    private long base;               // índice (na gravação inteira) da primeira amostra guardada
    private long next;               // índice da próxima amostra de saída

    public Resampler(float from, float to) {
        if (from < to) throw new IllegalArgumentException("só reduz a taxa: " + from + " → " + to);
        step = from / to;
        half = (int) Math.ceil(ZEROS * step);
        double cut = 0.453 * to / from;   // corte em 7,25 kHz para 16 kHz de saída (ciclos por amostra do microfone)
        taps = new float[PHASES + 1][2 * half + 1];
        for (int p = 0; p <= PHASES; p++) {
            double sum = 0;
            double[] h = new double[2 * half + 1];
            for (int i = 0; i < h.length; i++) {
                double t = i - half - p / (double) PHASES, x = 2 * Math.PI * cut * t;
                double w = Math.abs(t) >= half ? 0 : 0.5 + 0.5 * Math.cos(Math.PI * t / half);
                h[i] = (Math.abs(x) < 1e-9 ? 1 : Math.sin(x) / x) * w;
                sum += h[i];
            }
            for (int i = 0; i < h.length; i++) taps[p][i] = (float) (h[i] / sum);
        }
        in = new float[8192];
        have = half; base = -half;
    }

    /** acrescenta n amostras do microfone e devolve as de saída que já dá para calcular */
    public float[] add(float[] x, int n) {
        if (step == 1.0) return Arrays.copyOf(x, n);
        if (have + n > in.length) in = Arrays.copyOf(in, Math.max(in.length * 2, have + n));
        System.arraycopy(x, 0, in, have, n);
        have += n;
        float[] out = new float[(int) (n / step) + 2];
        int k = 0;
        while (true) {
            double p = next * step;
            long whole = (long) p;
            int a = (int) (whole - base) - half;       // primeira amostra que o filtro usa
            if (a + 2 * half + 1 > have) break;
            float[] h = taps[(int) Math.round((p - whole) * PHASES)];
            double s = 0;
            for (int i = 0; i < h.length; i++) s += in[a + i] * h[i];
            if (k == out.length) out = Arrays.copyOf(out, k * 2);
            out[k++] = (float) s;
            next++;
        }
        int drop = (int) Math.max(0, Math.min(have, (long) (next * step) - base - half));   // o que não é mais usado
        if (drop > 0) { System.arraycopy(in, drop, in, 0, have - drop); have -= drop; base += drop; }
        return Arrays.copyOf(out, k);
    }
}
