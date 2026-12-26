package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.SpeechEngine.Heard;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Uma tentativa: ouve a gravação enquanto ela cresce e decide quando a pessoa terminou.
 *
 * O reconhecedor trabalha durante a fala, então no fim falta pouco. Numa pausa curta (EARLY) já dá para julgar: se está
 * certo, acabou, sem esperar mais nada. Se não está, espera o silêncio de sempre: pode ser que ela ainda esteja falando
 * (gōng zuò… tái), e então tudo é ouvido de novo desde o começo. Assim, responder antes nunca tira uma chance de acertar.
 */
public final class Attempt implements AutoCloseable {
    /** pausa (ms) que já basta para dar o acerto; a maior falha de voz dentro de uma palavra dita por nativos é de 360 ms, e lá a resposta ainda não estava completa */
    public static final int EARLY = 350;
    /** silêncio (ms) que encerra a fala; se ele pode estar no meio da resposta, espera mais */
    static final int END = 700, END_HALF = 1200;
    /**
     * O áudio começa a ser ouvido este tanto antes da fala (em quadros de 10 ms): a consoante sem voz vem antes. Na
     * segunda escuta começa em outro ponto: palavras no limite são reconhecidas num e não no outro.
     */
    private static final int LEAD = 20, LEAD_AGAIN = 40;
    /**
     * Um tom bem no limite passa ou não conforme caem os quadros de 10 ms, sem a voz mudar nada (acontece com 5% das
     * falas). Antes de dizer que errou, mede de novo começando estas amostras (3 e 7 ms) adiante.
     */
    private static final int[] NUDGE = {53, 107};

    private final SpeechEngine engine;
    private final Question question;
    private final Recording rec;
    private final double tol;
    private SpeechEngine.Session session;
    private int from, fed;      // as amostras entregues ao reconhecedor: de from até fed
    private int judged;         // quantas amostras tinha a gravação quando saiu o veredito
    private Verdict early;      // o que ele julgou na pausa; vale enquanto ela não voltar a falar
    private List<Heard> earlyHeard;

    public Attempt(SpeechEngine engine, Question question, Recording rec, double tol) {
        this.engine = engine; this.question = question; this.rec = rec; this.tol = tol;
    }

    /**
     * Ouve o que chegou de novo. Chame de tempos em tempos, sempre na mesma thread (não a do jogo).
     * @param last a gravação acabou (tempo esgotado): decide com o que tem
     * @return o veredito, ou null enquanto a pessoa ainda pode estar falando
     */
    public Verdict step(boolean last) throws IOException {
        int start = rec.speechStart(), quiet = rec.silentMs();
        if (start < 0) {
            // ninguém falou ainda. No fim ouve tudo assim mesmo: voz muito baixa escapa do detector, não do reconhecedor.
            // Mas de um chiado ele também tira alguma palavra: sem o detector, só conta se for a resposta
            if (!last) return null;
            float[] x = rec.audio();
            Verdict v = question.judge(engine.recognize(x, question.grammar, question.nbest), engine.ear(x), rec.track(), tol);
            return v.outcome().compareTo(Judge.Outcome.HALF) < 0 ? v : Verdict.silent(question.word);
        }
        if (early != null && quiet < EARLY) { early = null; fed = 0; }   // voltou a falar
        if (early == null) {
            if (session == null) { session = engine.listen(question.grammar, question.nbest); from = fed = Math.max(0, start - LEAD) * Pitch.HOP; }
            float[] x = rec.audio(fed, Integer.MAX_VALUE);
            session.feed(x); fed += x.length;
            if (!last && quiet < EARLY) return null;
            earlyHeard = at(from, session.finish()); session = null;
            early = question.judge(earlyHeard, engine.ear(rec.audio()), rec.track(), tol);
            // ouviu a resposta duas vezes: pode ser uma só, dita com pausas ("niú… nǎi"), e o juiz teria visto uma palavra em cada sílaba
            if (early.pass() && question.twice(early, earlyHeard)) {
                Take t = again(rec.audio(), rec.track(), start);
                early = t.verdict; earlyHeard = t.heard;
            }
        }
        // no treino livre não há resposta esperada: o que ele disse até aqui pode ser o começo de outra palavra
        if (early.pass() && question.word != null) return early;
        if (!last && quiet < (quiet >= END && question.unfinished(early, rec.track()) ? END_HALF : END)) return null;
        // antes de dizer que errou, ouve tudo mais uma vez, com as pausas encurtadas
        float[] all = rec.audio(); judged = all.length;
        Pitch.Track track = rec.track();
        Take t = again(all, track, start);
        List<Heard> hs = t.heard;
        Verdict end = t.verdict;
        if (end.outcome().compareTo(early.outcome()) > 0) { end = early; hs = earlyHeard; }
        if (question.unclear(end, track)) return end.unclear();
        if (end.outcome() != Judge.Outcome.TONES) return end;
        if (end.tones().near()) return end.close();
        for (int k : NUDGE) if (question.judge(hs, null, Pitch.yin(Arrays.copyOfRange(all, k, all.length)), tol).pass()) return end.close();
        return end;
    }

    private record Take(List<Heard> heard, Verdict verdict) {}

    /** ouve tudo mais uma vez, com as pausas encurtadas */
    private Take again(float[] all, Pitch.Track track, int start) throws IOException {
        Squeezed close = Squeezed.of(all, track, start - LEAD_AGAIN);
        List<Heard> hs = close.back(engine.recognize(close.audio(), question.grammar, question.nbest));
        return new Take(hs, question.judge(hs, engine.ear(close.audio()), track, tol));
    }

    /** até onde (em amostras) a gravação foi julgada: o que veio depois ninguém ouviu */
    public int judged() { return judged; }

    /** o reconhecedor conta o tempo de onde começou a ouvir (a amostra from); o juiz, do começo da gravação */
    private static List<Heard> at(int from, List<Heard> hs) { return hs.stream().map(h -> h.at(t -> t + from / (double) Pitch.SR)).toList(); }

    @Override public void close() { if (session != null) { session.close(); session = null; } }
}
