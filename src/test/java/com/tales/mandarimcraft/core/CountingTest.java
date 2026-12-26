package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CountingTest {
    @Test void numeros() {
        assertEquals("三", Counting.zh(3)); assertEquals("十", Counting.zh(10)); assertEquals("十一", Counting.zh(11));
        assertEquals("二十", Counting.zh(20)); assertEquals("六十四", Counting.zh(64)); assertEquals("九十九", Counting.zh(99));
        assertEquals("liu4shi2si4", Counting.py(64)); assertEquals("shi2er4", Counting.py(12));
        assertThrows(IllegalArgumentException.class, () -> Counting.zh(0));
        assertThrows(IllegalArgumentException.class, () -> Counting.zh(100));
    }

    @Test void doisAntesDeClassificadorEhLiang() {
        assertEquals("两", Counting.zhCount(2)); assertEquals("liang3", Counting.pyCount(2)); assertEquals(1, Counting.syllables(2));
        assertEquals("十二", Counting.zhCount(12)); assertEquals("二十二", Counting.zhCount(22));
    }

    @Test void tonsDasQuantidades() {
        // 十一根: o 一 dos números compostos não muda de tom
        assertArrayEquals(new int[]{2, 1, 1}, Counting.expected("十一根", Pinyin.parse("shi2yi1 gen1"), 2));
        // 六十四根木头: o 十 do meio sai fraco (livre)
        assertArrayEquals(new int[]{4, 0, 4, 1, 4, 5}, Counting.expected("六十四根木头", Pinyin.parse("liu4shi2si4 gen1 mu4tou5"), 3));
        // 三个苹果: 个 sai leve depois do número
        assertArrayEquals(new int[]{1, 0, 2, 3}, Counting.expected("三个苹果", Pinyin.parse("san1 ge4 ping2guo3"), 1));
        // 七块: 七 antes do 4º tom fica livre (tem quem fale qí)
        assertArrayEquals(new int[]{0, 4}, Counting.expected("七块", Pinyin.parse("qi1 kuai4"), 1));
    }
}
