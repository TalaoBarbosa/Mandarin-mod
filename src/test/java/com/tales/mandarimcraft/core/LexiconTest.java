package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** achar uma palavra pelo que a pessoa digitou (comandos e dicionário) */
class LexiconTest {
    private static final Lexicon L = Vozes.lexicon();

    @Test void achaPorQualquerNome() {
        for (String s : List.of("diamante", "Diamante", " diamante ", "钻石", "zuanshi", "zuàn shí", "zuànshí")) assertEquals("zuanshi", L.find(s).key, s);
        for (String s : List.of("balde", "barril", "桶")) assertEquals("tong_balde", L.find(s).key, s);
        assertEquals("xiangzi", L.find("bau").key); assertEquals("gongzuotai", L.find("bancada de trabalho").key);
        for (String s : List.of("", "  ", "'", "nada disso", "made")) assertNull(L.find(s), s);
    }

    @Test void aBuscaAceitaOComeco() {
        assertEquals("mutou", L.search("made").key); assertEquals("zuanshi", L.search("diam").key);
        // o nome inteiro ganha do começo de outro: "ferro" não é "ferro…" de mais ninguém, e "neve" não é "bola de neve"
        assertEquals("tie", L.search("ferro").key); assertEquals("xue", L.search("neve").key);
        assertNull(L.search("")); assertNull(L.search("xyz"));
    }

    @Test void todaPalavraSeAchaPelosProprioNomes() {
        for (Word w : L.all()) {
            assertSame(w, L.find(w.key)); assertSame(w, L.find(w.zh)); assertNotNull(L.find(w.pretty()), w.pretty());
            for (String n : w.pt.split("[,(]")) { Word f = L.find(n.replace(")", "")); assertSame(w, f, n); }
            assertTrue(Lexicon.matches(w, w.zh) && Lexicon.matches(w, w.pretty()) && Lexicon.matches(w, w.pt) && Lexicon.matches(w, ""), w.key);
        }
    }

    @Test void aBuscaDoDicionarioAchaPedacos() {
        Word w = L.get("zuanshi");
        for (String s : List.of("dia", "MANTE", "石", "zuan", "shí")) assertTrue(Lexicon.matches(w, s), s);
        assertFalse(Lexicon.matches(w, "木")); assertFalse(Lexicon.matches(w, "ferro"));
    }
}
