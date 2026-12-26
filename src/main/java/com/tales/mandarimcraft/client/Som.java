package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.MandarimCraft;
import com.tales.mandarimcraft.core.Pitch;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/** Os sons do mod: a pronúncia de cada palavra, a voz do próprio jogador (no treino) e os avisos. Só na thread do jogo. */
final class Som {
    private Som() {}

    /** nenhuma pronúncia passa disto; se o jogo disser que ainda está tocando depois, não espera */
    private static final int LONGEST = 3000;

    private static SoundInstance word;
    private static long until;
    private static volatile Thread voice;

    /** toca a pronúncia de uma palavra (no lugar da que estiver tocando) */
    static void word(String key) {
        stop();
        word = PositionedSoundInstance.master(SoundEvent.of(Identifier.of(MandarimCraft.MOD_ID, "w." + key)), 1.0f, 1.0f);
        until = Desafio.now() + LONGEST;
        MinecraftClient.getInstance().getSoundManager().play(word);
    }

    /** ainda está tocando? Com o volume no zero o jogo nem começa, e a resposta é não. */
    static boolean talking() {
        return voice != null || word != null && Desafio.now() < until && MinecraftClient.getInstance().getSoundManager().isPlaying(word);
    }

    static void stop() {
        if (word != null) MinecraftClient.getInstance().getSoundManager().stop(word);
        word = null; voice = null;
    }

    static void effect(SoundEvent e, float pitch, float volume) { MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(e, pitch, volume)); }

    /** toca uma gravação do jogador (16 kHz) e, logo depois, a pronúncia certa: ouvir as duas seguidas mostra a diferença */
    static void compare(float[] mine, String key) {
        stop();
        float peak = 0.01f;
        for (float v : mine) peak = Math.max(peak, Math.abs(v));
        byte[] b = new byte[mine.length * 2];
        for (int i = 0; i < mine.length; i++) { int s = Math.round(mine[i] / peak * 0.6f * 32767); b[2 * i] = (byte) s; b[2 * i + 1] = (byte) (s >> 8); }
        Thread t = new Thread(() -> {
            try (SourceDataLine l = AudioSystem.getSourceDataLine(new AudioFormat(Pitch.SR, 16, 1, true, false))) {
                l.open(); l.start();
                for (int o = 0; o < b.length && voice == Thread.currentThread(); o += 3200) l.write(b, o, Math.min(3200, b.length - o));
                if (voice == Thread.currentThread()) l.drain();
            } catch (Exception | LinkageError e) { MandarimCraft.LOG.warn("Não deu para tocar a gravação: {}", e.toString()); }
            finished(Thread.currentThread(), key);
        }, "mandarimcraft-minha-voz");
        t.setDaemon(true);
        voice = t;
        t.start();
    }

    private static void finished(Thread t, String key) {
        MinecraftClient.getInstance().execute(() -> { if (voice == t) { voice = null; word(key); } });   // se mandaram parar antes, não toca
    }
}
