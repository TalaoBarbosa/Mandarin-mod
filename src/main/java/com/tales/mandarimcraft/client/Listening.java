package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.MandarimCraft;
import com.tales.mandarimcraft.core.Attempt;
import com.tales.mandarimcraft.core.Judge.Outcome;
import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.Pitch;
import com.tales.mandarimcraft.core.Question;
import com.tales.mandarimcraft.core.Recording;
import com.tales.mandarimcraft.core.ToneCheck;
import net.minecraft.client.MinecraftClient;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Uma escuta: o microfone enche a gravação e desenha a linha do tom, outra thread reconhece enquanto a pessoa fala e
 * decide quando ela terminou, e a do jogo conta o tempo e lê o que mostrar. Cada tentativa cria a sua; depois de close()
 * nada mais dela chega ao jogo, então o resultado de uma pergunta cancelada não cai na seguinte.
 */
final class Listening implements AutoCloseable {
    enum Phase { OPENING, WAITING, SPEAKING, THINKING }

    /** o que saiu: o veredito, o que ele disse e a linha que desenhou; mute = só vieram zeros: o microfone está mudo ou bloqueado */
    record Done(Verdict verdict, float[] audio, LiveCurve.View drawn, boolean mute) {}

    /** se o tempo acaba com ele no meio da fala, dá para terminar */
    private static final int OVERTIME = 2500;
    /** depois de um som que não foi resposta, só volta a ouvir se ainda sobra este tempo; quem pausou no meio da fala volta com pelo menos ONCE_MORE */
    private static final int WORTH_IT = 1500, ONCE_MORE = 3000;
    /** quanto da gravação anterior (em amostras: 0,3 s de silêncio) vai para a nova */
    private static final int LEFT_OVER = Pitch.SR * 3 / 10;
    /** a análise leva décimos de segundo: passou disto, travou */
    private static final int STUCK = 20_000;

    private record Take(Recording rec, LiveCurve curve) {}
    /** o veredito e a gravação de onde ele saiu */
    private record Heard(Verdict verdict, Take take) {}

    private final Question question;
    private final Supplier<LiveCurve> curves;
    private final double tol;
    private final long total;
    private final Consumer<Done> done;
    private final Mic mic;
    private volatile Take take;
    private volatile boolean closed, frozen, timeUp, restart;
    /** tempo já gasto; só a thread do jogo escreve */
    private volatile long used;
    private long lastTick = System.currentTimeMillis(), thinking;
    private float loud;

    /** curves = uma linha nova a cada recomeço; done = chamado uma vez, na thread do jogo */
    Listening(Question question, Supplier<LiveCurve> curves, Consumer<Done> done) {
        ClientConfig k = ClientConfig.get();
        this.question = question; this.curves = curves; this.done = done;
        tol = k.tol(); total = k.seconds * 1000L;
        take = new Take(new Recording(), curves.get());
        mic = new Mic(k.mic, this::hear);
        Speech.WORK.execute(this::work);
    }

    // ------------------------------------------------------------ thread do microfone

    private boolean warned;

    private synchronized void hear(float[] x) {
        if (frozen) return;   // jogo pausado: o relógio também está parado
        Take t = take;
        t.rec.add(x, x.length);
        // a linha é um enfeite do julgamento: se ela falhar, a escuta continua sem ela
        try { t.curve.update(t.rec); }
        catch (RuntimeException e) { if (!warned) MandarimCraft.LOG.error("A linha ao vivo falhou", e); warned = true; }
    }

    // ------------------------------------------------------------ thread do reconhecimento

    private void work() {
        Heard h;
        try { h = listen(); }
        catch (Throwable e) {   // falha do mod, não do jogador: não pode contar como resposta errada
            MandarimCraft.LOG.error("Erro analisando a fala", e);
            h = new Heard(Verdict.failed(question.word), take);
        }
        mic.close();
        if (h == null) return;   // cancelada
        if (h.verdict.tones() != null) LiveCurve.learn(h.verdict.tones());
        Take t = h.take;
        boolean zeros = t.rec.frames() > 30 && t.rec.peak() <= 2 / 32768f;
        int from = t.rec.speechStart();   // para comparar: sem o silêncio de antes da fala (se ele não falou, nada)
        Done d = new Done(h.verdict, t.rec.audio(from < 0 ? t.rec.samples() : from * Pitch.HOP, Integer.MAX_VALUE), t.curve.view(), zeros);
        MinecraftClient.getInstance().execute(() -> { if (!closed) { closed = true; done.accept(d); } });
        log(h.verdict, t.rec);   // depois: gravar no disco não pode atrasar o resultado
    }

    private Heard listen() throws Exception {
        Heard before = null;   // o que saiu antes de recomeçar
        while (!closed) {
            int from = Integer.MAX_VALUE;   // jogo pausado: o que ele disse até ali não vale mais
            try (Attempt a = new Attempt(Speech.engine(), question, take.rec, tol)) {
                for (restart = false; !closed && !restart; ) {
                    boolean end = timeUp;
                    Verdict v = a.step(end);
                    if (v == null) { Thread.sleep(15); continue; }
                    // um barulho, um "hm…" antes da palavra: se ainda há tempo, segue ouvindo, sem gastar a tentativa
                    if (!end && v.outcome() == Outcome.UNCLEAR && total - used > WORTH_IT) { before = new Heard(v, take); from = a.judged() - LEFT_OVER; break; }
                    return v.outcome() == Outcome.SILENT && before != null ? before : new Heard(v, take);   // não disse mais nada: vale aquilo
                }
            }
            again(from);
        }
        return null;
    }

    /** uma gravação nova, a partir deste ponto (em amostras) da anterior: quem já voltou a falar não perde o começo */
    private synchronized void again(int from) {
        float[] rest = take.rec.audio(Math.min(from, take.rec.samples()), Integer.MAX_VALUE);
        take = new Take(new Recording(), curves.get());
        if (rest.length > 0) hear(rest);
    }

    /** uma linha por tentativa no latest.log: o que o mod ouviu, por que aceitou ou não, e os números de cada sílaba */
    private void log(Verdict v, Recording rec) {
        ToneCheck.Result t = v.tones();
        String file = ClientConfig.get().saveAudio ? Gravacoes.save(rec.audio(), (v.word() == null ? "treino" : v.word().key) + "_" + v.outcome().tag) : null;
        float peak = rec.peak();
        MandarimCraft.LOG.info("[tentativa] pedida: {} | ouvi: '{}'{} | {}{} | tons: {} | voz {} Hz | mic{}: pico {}, fala {}, {} s a {} Hz{}{}",
                question.word == null ? "(treino)" : question.count > 0 ? question.count + "× " + question.word.zh : question.word.zh, v.heard(),
                v.first() == null ? "" : " (a 1ª opção do reconhecedor era '" + v.first() + "')", v.outcome().tag, v.note() == null ? "" : ": " + v.note(),
                t == null ? "-" : (t.ok() ? "ok " : "erro ") + t.summary(), t == null ? "-" : Math.round(t.medianHz()),
                mic.opened().isEmpty() ? "" : " '" + mic.opened() + "'", peak > 0 ? Math.round(20 * Math.log10(peak)) + " dBFS" : "zero", rec.speaking() ? "detectada" : "não detectada",
                String.format("%.1f", rec.samples() / 16000.0), mic.rate(), t == null ? "" : " | medidas: " + t.detail(), file == null ? "" : " | gravação: " + file);
    }

    // ------------------------------------------------------------ thread do jogo

    /**
     * A cada tick: o tempo só corre com o microfone aberto e o jogo rodando.
     * @return por que não dá para continuar (microfone, análise travada); null = tudo bem
     */
    String tick(boolean paused) {
        long now = System.currentTimeMillis(), passed = Math.min(250, now - lastTick);   // o jogo engasgou: não desconta tudo
        lastTick = now;
        // a pausa cortou a fala no meio: as duas metades juntas não seriam uma palavra
        if (frozen && !paused && take.rec.speaking()) { restart = true; used = Math.min(used, Math.max(0, total - ONCE_MORE)); }
        frozen = paused;
        String trouble = mic.check(passed);
        if (trouble != null || mic.opening()) return trouble;
        if (!paused) used += passed;
        Recording r = take.rec;
        loud = Math.max(r.level(), loud - 0.1f);
        boolean talking = r.speaking() && r.silentMs() < 700;
        if (timeUp) thinking += passed;
        else if (used >= total + (talking ? OVERTIME : 0)) timeUp = true;
        return thinking > STUCK ? "A análise da fala travou (veja o logs/latest.log)." : null;
    }

    Phase phase() {
        if (mic.opening()) return Phase.OPENING;
        Recording r = take.rec;
        return timeUp || r.speaking() && r.silentMs() >= Attempt.EARLY ? Phase.THINKING : r.speaking() ? Phase.SPEAKING : Phase.WAITING;
    }

    LiveCurve.View view() { return take.curve.view(); }
    /** o volume: sobe na hora e desce devagar, para as gotas não piscarem */
    float level() { return loud; }
    /** quanto falta: de 1 a 0, e em segundos */
    float left() { return Math.max(0, total - used) / (float) total; }
    int seconds() { return (int) ((Math.max(0, total - used) + 999) / 1000); }

    /** larga tudo: nada mais desta escuta chega ao jogo */
    @Override public void close() { closed = true; mic.close(); }
}
