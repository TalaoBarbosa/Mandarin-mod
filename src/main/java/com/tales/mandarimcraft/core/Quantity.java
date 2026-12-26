package com.tales.mandarimcraft.core;

import com.google.gson.JsonArray;
import com.tales.mandarimcraft.core.SpeechEngine.Heard;
import com.tales.mandarimcraft.core.SpeechEngine.Piece;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * As respostas possíveis de um "quantos você tem?": todo número de 1 a 64 com cada classificador (os certos e o 个
 * genérico), com ou sem o nome. Os erros típicos também estão aqui (二块 em vez de 两块, 个 no lugar de 根), para o mod
 * ouvir o que a pessoa disse e dar a dica certa em vez de "não entendi".
 */
public final class Quantity {
    /** o que uma frase quer dizer: er = usou 二 onde é 两; mwOk = o classificador é um dos certos; noun = null se não disse o nome */
    public record Said(int n, Word.Form mw, boolean mwOk, boolean er, Word.Form noun, String joined) {}

    public final Word word;
    /** a gramática do reconhecedor só para esta pergunta */
    public final String grammar;
    private final List<Said> longestFirst;
    /** o que alguém diria: o número, com ou sem o classificador e com ou sem o nome; ou só o nome */
    private final Set<String> sayable = new HashSet<>();

    public Quantity(Word w) {
        word = w;
        List<Word.Form> mws = new ArrayList<>(w.mw);
        if (mws.stream().noneMatch(m -> m.zh().equals("个"))) mws.add(new Word.Form("个", "ge4"));
        List<Word.Form> nouns = new ArrayList<>(); nouns.add(null); nouns.addAll(w.forms);
        Set<String> phrases = new LinkedHashSet<>();
        List<Said> said = new ArrayList<>();
        // compara até 99: de quem diz 七十四根 (74) no lugar de 64, sem isso, sobraria um 十四根 (14)
        for (int k = 1; k <= 99; k++) {
            for (boolean er : k == 2 ? new boolean[]{false, true} : new boolean[]{false}) {
                String num = er ? "二" : Counting.zhCount(k);
                String numTokens = String.join(" ", num.split(""));   // um caractere por palavra: todos estão no modelo
                for (Word.Form noun : nouns) sayable.add(num + (noun == null ? "" : noun.recJoined()));
                for (Word.Form mw : mws) for (Word.Form noun : nouns) {
                    String p = numTokens + " " + mw.zh() + (noun == null ? "" : " " + noun.rec());
                    if (k <= Rules.COUNT_MAX) phrases.add(p);
                    said.add(new Said(k, mw, w.mw.contains(mw), er, noun, p.replace(" ", "")));
                }
            }
        }
        JsonArray a = new JsonArray();
        phrases.forEach(a::add);
        grammar = a.toString();
        said.sort(Comparator.comparingInt((Said s) -> s.joined().length()).reversed());
        longestFirst = said;
        for (Said s : said) sayable.add(s.joined());
        for (Word.Form f : w.forms) sayable.add(f.recJoined());
    }

    /** alguém diria isto? As frases da gramática só guiam o reconhecedor: dele também sai o que não existe (十九五根) */
    boolean sayable(String heard) { return sayable.contains(heard); }

    /** as sílabas que soam quase como 十 (shí) e estão na gramática por serem classificador ou nome: 三十个 saía 三只个 */
    private static final String LIKE_TEN = "只支枝纸";

    /** o que ele ouviu, com 十 no lugar de uma dessas, se só assim vira algo que alguém diria (três 只 é 三只, e fica) */
    Heard tens(Heard h) {
        String[] t = h.text().split(" ");
        if (!sayable(h.joined())) for (int i = 0; i < t.length; i++) {
            if (t[i].length() != 1 || !LIKE_TEN.contains(t[i])) continue;
            String was = t[i]; t[i] = "十";
            if (sayable(String.join("", t))) {
                List<Piece> ps = new ArrayList<>(h.pieces());
                if (ps.size() == t.length) ps.set(i, new Piece("十", ps.get(i).start(), ps.get(i).end()));
                return new Heard(String.join(" ", t), ps, h.score());
            }
            t[i] = was;
        }
        return h;
    }

    /** o que ele disse antes do nome do item: "六十四木头" → "六十四" */
    String withoutNoun(String heard) {
        int cut = 0;
        for (Word.Form f : word.forms) if (heard.endsWith(f.recJoined())) cut = Math.max(cut, f.recJoined().length());
        return heard.substring(0, heard.length() - cut);
    }

    /** o que ele ouviu é o começo de uma resposta certa para n, mas não ela inteira? */
    boolean startsAnswer(int n, String heard) {
        for (Said s : longestFirst) if (s.n() == n && s.mwOk() && !s.er() && s.joined().length() > heard.length() && s.joined().startsWith(heard)) return true;
        return false;
    }

    /**
     * a frase mais longa que aparece no que ele ouviu ("六十四根" ganha de "四根"); null se nenhuma. De dois números ("三根…
     * 五根") vale o último: ele percebeu e corrigiu.
     */
    public Said find(String heard) {
        for (Said s : longestFirst) if (heard.endsWith(s.joined())) return s;
        for (Said s : longestFirst) if (heard.contains(s.joined())) return s;
        return null;
    }
}
