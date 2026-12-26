package com.tales.mandarimcraft.core;

/**
 * Percebe quando a pessoa começou e parou de falar, quadro a quadro (10 ms), pelo volume acima do ruído de fundo e pela
 * periodicidade: voz tem altura, clique de mouse, tecla e respiração não têm. Antes bastava barulho: um clique abria a
 * "fala", e 0,7 s depois a tentativa acabava sem ninguém ter dito nada.
 */
public final class VoiceGate {
    /** piso do limiar de volume (-44 dBFS): com -38, voz baixa de microfone de notebook passava batida */
    static final double FLOOR = 0.006;
    /** piso para som com altura definida (-49 dBFS): voz bem baixa ainda tem altura, ruído não */
    static final double VOICED_FLOOR = 0.0035;
    /** o limiar fica tantas vezes acima do ruído de fundo */
    static final double RATIO = 3.5;
    /** abaixo desta fração do volume mais alto da fala já é silêncio (eco, chiado), mesmo acima do limiar */
    static final double TAIL = 0.05;
    /** quadros com voz (nos últimos WINDOW) para valer como começo de fala */
    static final int NEED = 5, WINDOW = 15;
    /** barulho contínuo por tantos quadros também vale: sussurro ou voz muito rouca não têm altura que se meça */
    static final int LOUD_RUN = 40;
    /** o que já chia assim que o microfone abre (nestes quadros) é o ruído de fundo, não um sussurro */
    static final int OPENING = 30;
    /** folga antes do primeiro quadro com voz: a consoante sem voz (sh, t, x…) vem antes */
    static final int LEAD = 15;

    private int n;                   // quadros vistos
    private double noise = -1;       // ruído de fundo
    private double loudest;          // volume mais alto desde o começo da fala
    private final boolean[] voiced = new boolean[WINDOW];
    private int voicedCount, loudRun, start = -1, last;

    public void frame(double rms, double ap) {
        // o 1º quadro pode já vir com voz ou com o estalo do microfone abrindo: o ruído de fundo não começa acima de 0,01
        if (noise < 0) noise = Math.min(rms, 0.01);
        else if (start < 0) noise = rms < noise ? 0.95 * noise + 0.05 * rms : noise * 1.001 + 2e-6;
        boolean v = ap < 0.3 && rms > Math.max(VOICED_FLOOR, noise * RATIO);
        boolean loud = v || rms > Math.max(FLOOR, noise * RATIO);
        int slot = n % WINDOW;
        if (voiced[slot]) voicedCount--;
        voiced[slot] = v;
        if (v) voicedCount++;
        loudRun = loud ? loudRun + 1 : 0;
        // há microfone que abre mandando zeros: o ruído de fundo começava em zero, e o chiado virava uma fala sem fim
        if (start < 0 && voicedCount < NEED && loudRun >= LOUD_RUN && n - loudRun < OPENING) { noise = rms; loudRun = 0; }
        if (start < 0 && (voicedCount >= NEED || loudRun >= LOUD_RUN)) {
            int first = n;
            if (voicedCount >= NEED) { for (int k = 0; k < WINDOW && k <= n; k++) if (voiced[(n - k) % WINDOW]) first = n - k; }
            else first = n - loudRun + 1;
            start = Math.max(0, first - LEAD);
            last = n; loudest = rms;
        }
        if (start >= 0) {
            loudest = Math.max(loudest, rms);
            if (loud && rms > TAIL * loudest) last = n;
        }
        n++;
    }

    public boolean started() { return start >= 0; }
    public int startFrame() { return start; }
    /** ms desde o último quadro com som de fala; 0 se não começou */
    public int silentMs() { return start < 0 ? 0 : (n - 1 - last) * 10; }
}
