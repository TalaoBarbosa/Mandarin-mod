package com.tales.mandarimcraft.core;

import com.google.gson.JsonArray;

import java.util.ArrayList;
import java.util.Comparator;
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

    public Quantity(Word w) {
        word = w;
        List<Word.Form> mws = new ArrayList<>(w.mw);
        if (mws.stream().noneMatch(m -> m.zh().equals("个"))) mws.add(new Word.Form("个", "ge4"));
        List<Word.Form> nouns = new ArrayList<>(); nouns.add(null); nouns.addAll(w.forms);
        Set<String> phrases = new LinkedHashSet<>();
        List<Said> said = new ArrayList<>();
        for (int k = 1; k <= 64; k++) {
            for (boolean er : k == 2 ? new boolean[]{false, true} : new boolean[]{false}) {
                String num = er ? "二" : Counting.zhCount(k);
                String numTokens = String.join(" ", num.split(""));   // um caractere por palavra: todos estão no modelo
                for (Word.Form mw : mws) for (Word.Form noun : nouns) {
                    String p = numTokens + " " + mw.zh() + (noun == null ? "" : " " + noun.rec());
                    if (phrases.add(p)) said.add(new Said(k, mw, w.mw.contains(mw), er, noun, p.replace(" ", "")));
                }
            }
        }
        JsonArray a = new JsonArray();
        phrases.forEach(a::add);
        grammar = a.toString();
        said.sort(Comparator.comparingInt((Said s) -> s.joined().length()).reversed());
        longestFirst = said;
    }

    /** o que ele ouviu é o começo de uma resposta certa para n, mas não ela inteira? */
    boolean startsAnswer(int n, String heard) {
        for (Said s : longestFirst) if (s.n() == n && s.mwOk() && !s.er() && s.joined().length() > heard.length() && s.joined().startsWith(heard)) return true;
        return false;
    }

    /** a frase mais longa que aparece no que ele ouviu ("六十四根" ganha de "四根"); null se nenhuma */
    public Said find(String heard) {
        for (Said s : longestFirst) if (heard.contains(s.joined())) return s;
        return null;
    }
}
