package com.tales.mandarimcraft.core;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mede gravações para o treino do juiz de tons (ferramentas/tons/treina.py): corta cada fala em sílabas e mede a altura da
 * voz com o próprio código do mod, para o juiz aprender com o que ele vai ver no jogo. Não é um teste: rode à mão, com
 *
 *     ExportaTons saida.tsv lista.tsv…
 *
 * Cada linha da lista tem, separados por tab: conjunto, arquivo .wav (16 kHz, mono, 16 bits), 汉字, pinyin com os tons em
 * números ("mu4 tou5") e quem fala. "hsk" é o conjunto das palavras de audio-cmn, que é uma voz só.
 */
final class ExportaTons {
    private ExportaTons() {}

    public static void main(String[] a) throws IOException {
        List<String> lines = new ArrayList<>();
        for (int i = 1; i < a.length; i++) lines.addAll(Files.readAllLines(Path.of(a[i])));
        Files.write(Path.of(a[0]), lines.parallelStream().map(l -> l.split("\t")).map(ExportaTons::measure).filter(s -> !s.isEmpty()).toList());
    }

    /** conjunto, quem fala, 汉字, arquivo, se o fim rachou, altura mediana; e por sílaba: pinyin|começo|fim|Hz a cada 10 ms (0 = sem voz) */
    private static String measure(String[] row) {
        List<Pinyin.Syl> syls = Pinyin.parse(row[3]);
        Pitch.Track t = Pitch.yin(wav(row[1]));
        double[] f = Pitch.clean(t);
        if (syls.isEmpty() || Pitch.median(f) <= 0) return "";
        Syllables.Split s = Syllables.find(f, t.rms, -1, -1, syls, null);
        StringBuilder b = new StringBuilder(String.join("\t", row[0], row[4], row[2], new File(row[1]).getName(), s.creaky() ? "1" : "0", String.format(Locale.ROOT, "%.2f", Pitch.median(f))));
        for (int k = 0; k < syls.size(); k++) {
            int from = s.syl()[k][0], to = s.syl()[k][1];
            double loud = 0;
            for (int i = from; i < to; i++) loud = Math.max(loud, t.rms[i]);
            b.append('\t').append(syls.get(k).base()).append(syls.get(k).tone()).append('|').append(from).append('|').append(to).append('|');
            for (int i = from; i < to; i++) b.append(i > from ? "," : "").append(f[i] > 0 && t.rms[i] >= ToneCheck.OWN_FLOOR * loud ? String.format(Locale.ROOT, "%.1f", f[i]) : "0");
        }
        return b.toString();
    }

    private static float[] wav(String path) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new File(path))) {
            AudioFormat k = in.getFormat();
            if (k.getSampleRate() != Pitch.SR || k.getChannels() != 1 || k.getSampleSizeInBits() != 16 || k.isBigEndian()) throw new IOException("esperava 16 kHz, mono, 16 bits: " + k);
            byte[] d = in.readAllBytes();
            float[] x = new float[d.length / 2];
            for (int i = 0; i < x.length; i++) x[i] = (short) (d[2 * i] & 0xff | d[2 * i + 1] << 8) / 32768f;
            return x;
        } catch (Exception e) { throw new UncheckedIOException(path, new IOException(e)); }
    }
}
