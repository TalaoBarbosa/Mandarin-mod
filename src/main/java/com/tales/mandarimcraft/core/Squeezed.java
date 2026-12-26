package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.SpeechEngine.Heard;

import java.util.Arrays;
import java.util.List;

/**
 * A fala com as pausas encurtadas. Quem está lembrando diz "shù… miáo", e uma sílaba solta no meio do silêncio o
 * reconhecedor toma por outra palavra (书, "livro"). Com as sílabas perto uma da outra ele ouve 树苗.
 *
 * audio = o que ouvir; frame = de que quadro (10 ms) da gravação veio cada quadro dele.
 */
record Squeezed(float[] audio, int[] frame) {
    /** quanto sobra de cada pausa, em quadros, metade de cada lado */
    private static final int KEEP = 10;
    /** o som mais fraco que esta parte do mais alto é silêncio; as consoantes sem voz passam disto */
    private static final double SILENT = 0.03;

    /** @param x a gravação inteira, @param t a medida dela, @param from o quadro em que começar */
    static Squeezed of(float[] x, Pitch.Track t, int from) {
        int n = Math.min(t.size(), x.length / Pitch.HOP), start = Math.max(0, Math.min(from, n)), kept = 0, sound = -1;
        double silent = Pitch.quiet(t, SILENT);
        int[] frame = new int[n - start];
        for (int i = start; i < n; i++) {
            if (t.rms[i] >= silent) {
                int cut = sound < 0 ? 0 : i - sound - 1 - KEEP;
                if (cut > 0) {   // sai o meio da pausa que acabou aqui (os silêncios de antes e de depois da fala ficam)
                    kept -= cut;
                    for (int k = kept - KEEP / 2; k < kept; k++) frame[k] += cut;
                }
                sound = i;
            }
            frame[kept++] = i;
        }
        frame = Arrays.copyOf(frame, kept);
        float[] audio = new float[kept * Pitch.HOP];
        for (int k = 0; k < kept; k++) System.arraycopy(x, frame[k] * Pitch.HOP, audio, k * Pitch.HOP, Pitch.HOP);
        return new Squeezed(audio, frame);
    }

    /** o que se ouviu nela, com os tempos na gravação inteira */
    List<Heard> back(List<Heard> hs) { return hs.stream().map(h -> h.at(this::seconds)).toList(); }

    private double seconds(double t) {
        if (frame.length == 0) return t;
        int k = (int) Math.max(0, Math.min(frame.length - 1, Math.floor(100 * t)));
        return t + (frame[k] - k) / 100.0;
    }
}
