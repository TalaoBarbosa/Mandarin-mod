package com.tales.mandarimcraft.core;

import java.util.Arrays;

/**
 * Uma gravação em andamento: o áudio (16 kHz) e a altura da voz, medida assim que cada quadro de 10 ms se completa.
 * Uma thread só escreve (a do microfone); as outras leem cópias. O que se vê ao vivo é a mesma medida que é julgada no fim.
 */
public final class Recording {
    private float[] x = new float[Pitch.SR * 6];
    private int len;
    private double[] f0 = new double[600], rms = new double[600], ap = new double[600];
    private int frames;
    private final VoiceGate gate = new VoiceGate();
    // rascunho da thread que escreve
    private final double[] d = new double[Pitch.SCRATCH], cm = new double[Pitch.SCRATCH], out = new double[3];

    /** acrescenta áudio (a mesma thread sempre) e mede os quadros que ele completou */
    public void add(float[] s, int n) {
        synchronized (this) {
            if (len + n > x.length) x = Arrays.copyOf(x, Math.max(x.length * 2, len + n));
            System.arraycopy(s, 0, x, len, n);
            len += n;
        }
        for (int want = Pitch.frames(len); frames < want; ) {   // fora da trava: só esta thread escreve em x e em frames
            Pitch.frame(x, frames * Pitch.HOP, d, cm, out);
            synchronized (this) {
                if (frames == f0.length) { int c = frames * 2; f0 = Arrays.copyOf(f0, c); rms = Arrays.copyOf(rms, c); ap = Arrays.copyOf(ap, c); }
                f0[frames] = out[0]; rms[frames] = out[1]; ap[frames] = out[2];
                gate.frame(out[1], out[2]);
                frames++;
            }
        }
    }

    public synchronized int samples() { return len; }
    public synchronized int frames() { return frames; }

    /** cópia do áudio de from até to (em amostras) */
    public synchronized float[] audio(int from, int to) { return Arrays.copyOfRange(x, Math.max(0, from), Math.min(len, to)); }
    public synchronized float[] audio() { return Arrays.copyOf(x, len); }

    /** cópia da medida até agora */
    public synchronized Pitch.Track track() {
        Pitch.Track t = new Pitch.Track(frames);
        System.arraycopy(f0, 0, t.f0, 0, frames); System.arraycopy(rms, 0, t.rms, 0, frames); System.arraycopy(ap, 0, t.ap, 0, frames);
        return t;
    }

    /** a pessoa já começou a falar */
    public synchronized boolean speaking() { return gate.started(); }
    /** o quadro em que a fala começou (com uma folga para a consoante antes da voz); -1 = ainda não */
    public synchronized int speechStart() { return gate.startFrame(); }
    /** há quanto tempo (ms) ela está em silêncio depois de falar; 0 = falando, ou ainda não começou */
    public synchronized int silentMs() { return gate.silentMs(); }
    /** volume do último quadro, de 0 a 1, para a barrinha */
    public synchronized float level() { return frames == 0 ? 0 : (float) Math.min(1.0, rms[frames - 1] / 0.12); }
    /** maior amostra (0..1): perto de 1 = estourando; zero absoluto = o sistema bloqueou o microfone */
    public synchronized float peak() { float p = 0; for (int i = 0; i < len; i++) p = Math.max(p, Math.abs(x[i])); return p; }
}
