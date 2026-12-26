package com.tales.mandarimcraft.core;

import com.google.gson.JsonArray;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * As frases que o reconhecedor pode ouvir (lista JSON).
 *
 * Contexto: quem ouve já espera a resposta. O Vosk monta, com as frases da gramática, um modelo de bigramas pelas
 * contagens; então a palavra pedida entra mais vezes na lista.
 *
 * Sem "[unk]": com ele, a pronúncia de quem está aprendendo virava "não entendi"; sem ele o Vosk escolhe a palavra mais
 * parecida e quem decide é a comparação com a pedida e o tom. Por isso ele tira uma palavra até de um chiado: sem voz
 * no detector (VoiceGate), só se acredita nele se for a resposta.
 */
public final class Grammar {
    private Grammar() {}

    /**
     * Quantas vezes a palavra pedida entra na gramática do desafio dela (1 = sem contexto). Medido com as 3 melhores
     * hipóteses: nas gravações de nativos as palavras certas aceitas vão de 90–94% (peso 1, só a 1ª hipótese) para
     * 96–98%, sem passar a aceitar outra palavra qualquer; em fala muito ruim (voz sintética) vão de 13% para 27%, e
     * outra palavra qualquer passa nas sílabas 4% das vezes (era 0,4%). Com peso 20 seriam 33% e 7%. Depois das sílabas
     * ainda vêm os tons.
     */
    public static final int CONTEXT_WEIGHT = 8;

    /** todas as palavras, sem contexto (treino livre: vale qualquer palavra) */
    public static String any(Collection<Word> words) { return all(words).toString(); }

    /** o desafio desta palavra: todas as palavras, com as formas da pedida repetidas */
    public static String forWord(Collection<Word> words, Word target) {
        JsonArray a = all(words);
        for (int i = 1; i < CONTEXT_WEIGHT; i++) for (Word.Form f : target.forms) a.add(f.rec());
        return a.toString();
    }

    /**
     * Só a palavra inteira e os começos dela ("箱子", "箱"): para saber se ele disse tudo. Na gramática normal o
     * reconhecedor completa a palavra que espera: com só "xiāng" ele já ouvia 箱子.
     * @param knows o modelo conhece este texto como palavra?
     * @return null se o modelo não conhece nenhum dos começos (蘑 de 蘑菇): aí não dá para saber
     */
    public static String wholeOrPart(Word.Form f, Predicate<String> knows) {
        JsonArray a = new JsonArray();
        a.add(f.rec());
        String j = f.recJoined();
        for (int n = 1; n < j.length(); n++) {
            String p = j.substring(0, n);
            List<String> chars = List.of(p.split(""));
            if (knows.test(p)) a.add(p);
            else if (chars.stream().allMatch(knows)) a.add(String.join(" ", chars));
        }
        return a.size() > 1 ? a.toString() : null;
    }

    private static JsonArray all(Collection<Word> words) {
        Set<String> seen = new LinkedHashSet<>();
        for (Word w : words) for (Word.Form f : w.forms) seen.add(f.rec());
        JsonArray a = new JsonArray();
        seen.forEach(a::add);
        return a;
    }
}
