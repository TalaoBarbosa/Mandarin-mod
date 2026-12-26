package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** o vocab.json está inteiro: pinyin com o número certo de sílabas, som, letra na fonte, item sem dono duplo */
class VocabularioTest {
    private final Lexicon lex = Vozes.lexicon();

    private static int hanzi(String s) { return (int) s.codePoints().filter(c -> c >= 0x4e00 && c <= 0x9fff).count(); }

    @Test void pinyinBateComOsCaracteres() {
        for (Word w : lex.all()) {
            List<Word.Form> fs = new ArrayList<>(w.forms); fs.addAll(w.mw);
            for (Word.Form f : fs) {
                List<Pinyin.Syl> s = Pinyin.parse(f.py());
                assertEquals(hanzi(f.zh()), s.size(), w + ": " + f);
                for (Pinyin.Syl x : s) assertTrue(x.tone() >= 1 && x.tone() <= 5, w + ": " + f);
            }
            assertFalse(w.pt.isBlank(), w.key); assertFalse(w.items.isEmpty(), w.key);
        }
    }

    @Test void cadaItemTemUmaPalavraSo() {
        Map<String, String> dono = new HashMap<>();
        for (Word w : lex.all()) for (String it : w.items) { String o = dono.put(it, w.key); assertNull(o, it + " está em " + o + " e " + w.key); }
    }

    @Test void todaPalavraTemSom() {
        for (Word w : lex.all()) assertNotNull(getClass().getResource("/assets/mandarimcraft/sounds/w/" + w.key + ".ogg"), w.toString());
    }

    @Test void aFonteTemTodosOsCaracteres() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/assets/mandarimcraft/font/mandarim-kai.ttf")) {
            Font font = Font.createFont(Font.TRUETYPE_FONT, in);
            StringBuilder falta = new StringBuilder();
            for (Word w : lex.all()) {
                List<Word.Form> fs = new ArrayList<>(w.forms); fs.addAll(w.mw);
                for (Word.Form f : fs) f.zh().codePoints().filter(c -> !font.canDisplay(c)).forEach(falta::appendCodePoint);
            }
            for (int n = 1; n <= 64; n++) (Counting.zhCount(n)).codePoints().filter(c -> !font.canDisplay(c)).forEach(falta::appendCodePoint);
            "对再错".codePoints().filter(c -> !font.canDisplay(c)).forEach(falta::appendCodePoint);   // os carimbos da folha
            assertEquals("", falta.toString());
        }
    }
}
