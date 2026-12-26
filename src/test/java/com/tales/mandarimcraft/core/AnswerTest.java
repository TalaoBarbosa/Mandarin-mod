package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnswerTest {
    private final Lexicon lex = Vozes.lexicon();

    private boolean ok(String heard, String key) { return Answer.match(heard, lex.get(key).forms, lex.allForms()).syllablesOk(); }

    @Test void aPalavraPedida() {
        assertTrue(ok("木头", "mutou"));
        assertTrue(ok("羊肉子木头", "mutou"), "falou algo antes");
        assertFalse(ok("石头", "mutou"));
        assertFalse(ok("", "mutou"));
    }

    @Test void homofonosPassamNasSilabas() {
        assertTrue(ok("箭", "jian"), "剑 e 箭 têm as mesmas sílabas: o tom decide");
        assertTrue(ok("搞", "gao"), "o reconhecedor escreve 镐 como 搞");
    }
}
