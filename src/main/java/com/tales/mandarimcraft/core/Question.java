package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.SpeechEngine.Heard;

import java.io.IOException;
import java.util.List;

/**
 * O que se está perguntando: uma palavra, "quantos você tem?" ou o treino livre (qualquer palavra). Diz o que o
 * reconhecedor pode ouvir e julga o que ele ouviu.
 */
public final class Question {
    /** a palavra pedida; null = treino livre */
    public final Word word;
    /** quantos ele tem do item; 0 = não é pergunta de quantidade */
    public final int count;
    final String grammar;
    final int nbest;
    final Quantity quantity;
    private final Lexicon lexicon;
    /** quantas sílabas tem a resposta mais curta (0 = treino livre) */
    public final int syllables;

    private Question(Lexicon lex, Word word, int count) {
        lexicon = lex; this.word = word; this.count = count;
        quantity = count > 0 ? new Quantity(word) : null;
        grammar = quantity != null ? quantity.grammar : word != null ? Grammar.forWord(lex.all(), word) : Grammar.any(lex.all());
        nbest = quantity != null ? Judge.NBEST_COUNT : word != null ? Judge.NBEST : 1;
        syllables = quantity != null ? Counting.syllables(count) + 1 : word != null ? Pinyin.parse(word.py).size() : 0;
    }

    public static Question word(Lexicon lex, Word w) { return new Question(lex, w, 0); }
    /** "Quantos você tem?": número e classificador, com ou sem o nome */
    public static Question count(Lexicon lex, Word w, int n) { return new Question(lex, w, n); }
    /** treino livre: vale qualquer palavra do dicionário */
    public static Question any(Lexicon lex) { return new Question(lex, null, 0); }

    Verdict judge(List<Heard> hs, Judge.Ear ear, Pitch.Track track, double tol) throws IOException {
        if (quantity != null) return Judge.count(quantity, count, hs, track, tol);
        if (word != null) return Judge.word(word, lexicon.allForms(), hs, ear, track, tol);
        return Judge.any(lexicon.all(), lexicon.allForms(), hs, track, tol);
    }

    /**
     * Pode ser que ele ainda esteja falando? ("gōng zuò…" de 工作台, "六十四…" de 六十四根). Sim se o que disse é o começo
     * da resposta, ou se não é nada conhecido e há menos trechos de voz do que sílabas na resposta.
     */
    boolean unfinished(Verdict v, Pitch.Track track) {
        if (word == null || v.pass()) return false;
        if (v.outcome() == Judge.Outcome.HALF || quantity != null && !v.heard().isEmpty() && quantity.startsAnswer(count, v.heard())) return true;
        return v.outcome() == Judge.Outcome.SYLLABLES && few(track);
    }

    /**
     * Não chega a ser resposta? Nada que o reconhecedor conheça (um sussurro, um barulho), ou um som mais curto que ela:
     * para um "hm…" ele também devolve alguma palavra. Um número completo, mesmo errado, é resposta.
     */
    boolean unclear(Verdict v, Pitch.Track track) {
        return v.outcome() == Judge.Outcome.SYLLABLES && (v.heard().isEmpty() || (quantity == null || quantity.find(v.heard()) == null) && few(track));
    }

    /** nesta fala, ele ouviu a resposta mais de uma vez? */
    boolean twice(Verdict v, List<SpeechEngine.Heard> hs) {
        if (word != null) for (SpeechEngine.Heard h : hs) {
            if (!h.joined().equals(v.heard())) continue;
            if (quantity != null) { Quantity.Said s = quantity.find(v.heard()); return s != null && Judge.times(h.pieces(), s.joined()).size() > 1; }
            return word.forms.stream().anyMatch(f -> Judge.times(h.pieces(), f.recJoined()).size() > 1);
        }
        return false;
    }

    /** há menos trechos de voz do que sílabas na resposta (no treino livre não há resposta, nem poucos) */
    private boolean few(Pitch.Track track) { return Syllables.voices(Pitch.clean(track), track.rms) < syllables; }
}
