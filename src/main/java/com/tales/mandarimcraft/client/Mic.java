package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.MandarimCraft;
import com.tales.mandarimcraft.core.Pitch;
import com.tales.mandarimcraft.core.Resampler;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Line;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * Um microfone aberto: entrega o som em pedaços de 20 ms (16 kHz, mono) para quem o abriu, até close().
 *
 * Tudo acontece numa thread própria: abrir e fechar demora (no Windows, até centenas de milissegundos) e engasgaria o jogo.
 */
public final class Mic implements AutoCloseable {
    /** mono e na taxa do reconhecedor, se der; há placas que só abrem em 48 kHz, e microfones que só abrem em estéreo */
    private static final AudioFormat[] FORMATS = {format(16000, 1), format(48000, 1), format(44100, 1), format(48000, 2), format(44100, 2)};
    /** o microfone aberto não manda nada, nem silêncio, por este tempo (ms): foi desligado */
    private static final int DEAD = 3000;
    /** abrir leva décimos de segundo: passou disto (ms), travou */
    private static final int STUCK = 10_000;
    /** sem som por este tempo (ms), pede de verdade à placa, e aí pode ficar preso esperando */
    private static final int WAIT = 500;
    /** só um aberto de cada vez: o próximo espera o anterior fechar */
    private static final ReentrantLock LINE = new ReentrantLock(true);

    private final String wanted;
    private final Consumer<float[]> sink;
    private volatile TargetDataLine line;
    private volatile boolean open, closed;
    private volatile String error, opened = "";
    private volatile int rate;
    /** quando chegou o último pedaço, e quantos já vieram */
    private volatile long heardAt;
    private volatile int chunks;
    // só a thread do jogo mexe: há quanto tempo não vem pedaço novo, e quantos havia
    private long mute;
    private int seen;

    private static AudioFormat format(float rate, int channels) { return new AudioFormat(rate, 16, channels, true, false); }

    /** começa a abrir e volta na hora. device = nome de devices(), ou "" para o padrão do sistema; sink roda na thread do microfone */
    public Mic(String device, Consumer<float[]> sink) {
        wanted = device; this.sink = sink;
        Thread t = new Thread(this::run, "mandarimcraft-mic");
        t.setDaemon(true);
        t.start();
    }

    /** ainda abrindo: o que for dito agora não é ouvido */
    public boolean opening() { return !open && error == null; }

    /**
     * Chame a cada tick do jogo. passed = o tempo (ms) desde o anterior, limitado por quem chama: se o jogo inteiro engasgou
     * (ou o computador dormiu), o microfone parou junto, e não é defeito dele.
     * @return por que não há som, em português; null = tudo bem
     */
    public String check(long passed) {
        if (error != null) return error;
        if (chunks != seen) { seen = chunks; mute = 0; } else mute += passed;
        return open ? mute > DEAD ? "O microfone parou de mandar som. Ele foi desligado?" : null : mute > STUCK ? "O microfone não abriu." : null;
    }

    private long quiet() { return System.currentTimeMillis() - heardAt; }
    /** o microfone que abriu ("" = o padrão do sistema) e a taxa dele, para o log */
    public String opened() { return opened; }
    public int rate() { return rate; }

    /** volta na hora: a thread do microfone fecha a linha sozinha */
    @Override public void close() {
        closed = true;
        TargetDataLine l = line;
        if (l == null || !open || quiet() < WAIT - 100) return;
        // ela pode estar presa (ou a ponto de ficar) esperando som de um aparelho que sumiu: só fechar a linha por fora a solta
        Thread t = new Thread(l::close, "mandarimcraft-mic-fechar");
        t.setDaemon(true);
        t.start();
    }

    /** nomes dos microfones que o Java enxerga. Demora no Windows: chame fora da thread do jogo. */
    public static List<String> devices() {
        List<String> out = new ArrayList<>();
        Line.Info want = new Line.Info(TargetDataLine.class);
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                if (AudioSystem.getMixer(mi).isLineSupported(want) && !out.contains(mi.getName())) out.add(mi.getName());
            } catch (Exception ignored) {}
        }
        return out;
    }

    private void run() {
        boolean mine = false;
        try {
            mine = LINE.tryLock(DEAD, TimeUnit.MILLISECONDS);   // não espera para sempre por um que travou fechando
            if (closed) return;
            line = open();
            if (line == null) error = "Não achei o microfone. Veja se está ligado e liberado no sistema.";
            else pump();
        } catch (InterruptedException ignored) {
        } catch (Throwable t) {
            MandarimCraft.LOG.error("O microfone falhou", t);
            error = "O microfone falhou (veja o logs/latest.log).";
        } finally {
            TargetDataLine l = line;
            if (l != null) try { l.stop(); l.close(); } catch (Exception ignored) {}
            if (mine) LINE.unlock();
        }
    }

    private TargetDataLine open() {
        // o microfone escolhido e, se ele sumiu (headset desligado), o padrão do sistema
        for (String dev : wanted.isEmpty() ? new String[]{""} : new String[]{wanted, ""}) for (AudioFormat fmt : FORMATS) {
            TargetDataLine l = null;
            try {
                l = line(dev, fmt);
                if (l == null) continue;
                l.open(fmt, (int) fmt.getSampleRate() * fmt.getFrameSize());   // 1 s de folga: o jogo pode engasgar sem perder som
                l.start();
                opened = dev; rate = (int) fmt.getSampleRate();
                if (!dev.equals(wanted)) MandarimCraft.LOG.warn("Microfone '{}' não abriu: usando o padrão do sistema", wanted);
                return l;
            } catch (Exception e) {
                MandarimCraft.LOG.warn("Microfone '{}' em {} não abriu: {}", dev.isEmpty() ? "padrão" : dev, fmt, e.toString());
                if (l != null) try { l.close(); } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private static TargetDataLine line(String device, AudioFormat fmt) throws Exception {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
        if (device.isEmpty()) return AudioSystem.isLineSupported(info) ? (TargetDataLine) AudioSystem.getLine(info) : null;
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            if (!mi.getName().equals(device)) continue;
            Mixer m = AudioSystem.getMixer(mi);
            if (m.isLineSupported(info)) return (TargetDataLine) m.getLine(info);
        }
        return null;
    }

    private void pump() throws InterruptedException {
        TargetDataLine l = line;
        int channels = l.getFormat().getChannels(), frame = l.getFormat().getFrameSize();
        byte[] b = new byte[rate / 50 * frame];
        float[] x = new float[rate / 50];
        Resampler down = new Resampler(rate, Pitch.SR);
        heardAt = System.currentTimeMillis();
        chunks++;
        open = true;
        while (!closed) {
            // read() dormiria um quarto do buffer: perguntando antes, o som chega assim que existe e a linha do tom não anda
            // aos pulos. Se faz tempo que não vem nada, pede de verdade: pode ser um sistema que não sabe responder
            if (l.available() < b.length && quiet() < WAIT) { Thread.sleep(5); continue; }
            int n = l.read(b, 0, b.length) / frame;
            if (n <= 0) { Thread.sleep(5); continue; }
            heardAt = System.currentTimeMillis();
            chunks++;
            for (int i = 0, o = 0; i < n; i++) {
                int s = 0;
                for (int c = 0; c < channels; c++, o += 2) s += (short) ((b[o] & 0xff) | (b[o + 1] << 8));
                x[i] = s / (32768f * channels);
            }
            float[] y = down.add(x, n);
            if (y.length > 0 && !closed) sink.accept(y);
        }
    }
}
