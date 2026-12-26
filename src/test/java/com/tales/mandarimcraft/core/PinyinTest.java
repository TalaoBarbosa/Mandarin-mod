package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PinyinTest {
    private static int[] exp(String zh, String py) { return Pinyin.expected(zh, Pinyin.parse(py)); }

    @Test void escreveComAsMarcas() {
        assertEquals("mùtou", Pinyin.pretty("mu4tou5"));
        assertEquals("lǜbǎoshí", Pinyin.pretty("lv4bao3shi2"));
        assertEquals("niúnǎi", Pinyin.pretty("niu2nai3"));
        assertEquals("liùshísì gēn mùtou", Pinyin.pretty("liu4shi2si4 gen1 mu4tou5"));
        assertEquals("guǒ", Pinyin.pretty("guo3"));
        assertEquals("mutou", Pinyin.noTones("mu4tou5"));
        assertEquals("lübaoshi", Pinyin.noTones("lv4bao3shi2"));
    }

    @Test void apostrofoAntesDeVogal() {
        assertEquals("shí'èr", Pinyin.pretty("shi2er4"));
        assertEquals("mǎ'ān", Pinyin.pretty("ma3an1"));
        assertEquals("ma'an", Pinyin.noTones("ma3an1"));
        assertEquals(List.of("shí", "'èr", " gēn"), Pinyin.pieces("shi2er4 gen1"), "no resultado cada sílaba tem a sua cor");
    }

    @Test void mudancasDeTom() {
        assertArrayEquals(new int[]{0, 3}, exp("水桶", "shui3tong3"));     // 3+3: o primeiro vira 2º na fala; aqui fica livre
        assertArrayEquals(new int[]{4, 1}, exp("一根", "yi1gen1"));       // 一 vira 4º antes do 1º, 2º e 3º…
        assertArrayEquals(new int[]{2, 4}, exp("一块", "yi1kuai4"));      // …e 2º antes do 4º
        assertArrayEquals(new int[]{2, 4}, exp("不要", "bu4yao4"));
        assertArrayEquals(new int[]{4, 5}, exp("木头", "mu4tou5"));
    }

    @Test void comparaSilabasSemTom() { assertEquals(Pinyin.toneless("jian4"), Pinyin.toneless("jian3")); }

    /** 火把 escreve-se huǒbǎ e fala-se huóbǎ: o molde da 1ª sílaba sobe, mesmo sem ser conferida */
    @Test void oMoldeDoTerceiroAntesDeTerceiroSobe() {
        List<Pinyin.Syl> s = Pinyin.parse("huo3ba3"); int[] e = Pinyin.expected("火把", s);
        assertEquals(0, e[0]); assertEquals(2, Pinyin.shown(e[0], 3)); assertEquals(3, Pinyin.shown(e[1], 3));
        assertEquals(5, Pinyin.shown(5, 5)); assertEquals(0, Pinyin.shown(0, 2), "十 no meio do número: livre, sem molde");
    }
}
