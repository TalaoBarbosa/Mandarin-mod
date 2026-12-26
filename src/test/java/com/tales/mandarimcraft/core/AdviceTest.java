package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.Judge.Outcome;
import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.ToneCheck.Grade;
import com.tales.mandarimcraft.core.ToneCheck.SylResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** o que a tela diz depois de uma fala */
class AdviceTest {
    private static final Lexicon LEX = Vozes.lexicon();

    /** uma sílaba já julgada; duvida = quanto da folga o outro tom gastou, pontos = duração em 10 ms */
    private static SylResult sil(String py, Grade g, String why, double duvida, double height, int pontos) {
        Pinyin.Syl s = Pinyin.parse(py).get(0);
        return new SylResult(s, s.tone(), g, why, new double[pontos], 1, duvida, height);
    }
    private static ToneCheck.Result res(SylResult... s) { return new ToneCheck.Result(false, List.of(s), 150, 60, s.length, s.length, 1); }
    private static List<String> txt(List<Advice.Line> l) { List<String> o = new ArrayList<>(); for (Advice.Line x : l) o.add((x.syl().isEmpty() ? "" : x.syl() + " ") + x.text()); return o; }
    private static String um(Question q, Verdict v) { List<Advice.Line> l = Advice.of(LEX, q, v); assertEquals(1, l.size()); return l.get(0).text(); }

    @Test void umaLinhaPorSilabaErrada() {
        ToneCheck.Result r = res(sil("gong1", Grade.BAD, "caiu (como 4º tom)", 3, 0, 30), sil("zuo4", Grade.GOOD, "", 0.5, 0, 25), sil("tai2", Grade.BAD, "ficou baixo (como 3º tom)", 3, 0, 28));
        assertEquals(List.of("gōng caiu: segure alto e reto", "tái ficou baixo: suba, como \"é?\""), txt(Advice.tones(r)));
        assertEquals("gōng: alto e reto · tái: suba", Advice.reminder(r));
    }

    @Test void silabaCorridaPedeParaSegurar() {
        assertEquals(List.of("tái ficou reto: segure mais e suba, como \"é?\""), txt(Advice.tones(res(sil("tai2", Grade.BAD, "ficou reto (como 1º tom)", 3, 0, 14)))));
    }

    @Test void alturaEmRelacaoAsOutras() {
        String perto = " perto das outras sílabas";
        ToneCheck.Result r = res(sil("zuo4", Grade.BAD, "ficou alto" + perto, 1, 5, 25), sil("tai2", Grade.BAD, "ficou baixo" + perto, 1, -5, 25), sil("ban3", Grade.ROUGH, "um pouco alto" + perto, 1, 3, 25));
        assertEquals(List.of("zuò ficou alto demais: fale mais grave", "tái ficou baixo demais: fale mais agudo", "bǎn por pouco: fale mais grave"), txt(Advice.tones(r)));
        assertEquals("zuò: mais grave · tái: mais agudo", Advice.reminder(r));
    }

    @Test void asErradasVemAntesENaoPassaDeTresLinhas() {
        SylResult[] s = new SylResult[7];
        for (int i = 0; i < 7; i++) s[i] = sil("liu4", i >= 3 ? Grade.BAD : Grade.ROUGH, "não caiu", i, 0, 25);
        List<Advice.Line> l = Advice.tones(res(s));
        assertEquals(3, l.size()); assertTrue(l.stream().allMatch(x -> x.grade() == Grade.BAD));
        assertEquals("", Advice.reminder(res(sil("liu4", Grade.ROUGH, "quase caiu (como 4º tom)", 1, 0, 25))));
        // livre (tom 0) não é conferido: não vira queixa
        assertEquals(List.of(), Advice.tones(res(new SylResult(Pinyin.parse("yi1").get(0), 0, Grade.NONE, "", new double[0], 0, 0, 0))));
    }

    @Test void oQueEleDisseVemComPinyinEPortugues() {
        Question q = Question.word(LEX, LEX.get("gao"));
        assertEquals("Ouvi 饼干 bǐnggān (biscoito).", um(q, Verdict.wrong("饼干", q.word)));
        assertEquals("Ouvi 雪球 xuěqiú (bola de neve).", um(q, Verdict.wrong("书雪球", q.word)));
        // o reconhecedor escreve 镐子 como 搞子: na tela vai a palavra de verdade
        Word.Form f = q.word.forms.stream().filter(x -> !x.recJoined().equals(x.zh())).findFirst().orElseThrow();
        assertTrue(um(q, Verdict.wrong(f.recJoined(), q.word)).startsWith("Ouvi " + f.zh() + " "));
        assertEquals("Não entendi: fale mais perto do microfone.", um(q, Verdict.wrong("魔车", q.word)));
        assertEquals("Não entendi: fale mais perto do microfone.", um(q, Verdict.wrong("", q.word)));
    }

    @Test void naQuantidadeVemONumero() {
        Question q = Question.count(LEX, LEX.get("mutou"), 14);
        assertEquals("Ouvi 四十根 sìshí gēn (40).", um(q, Verdict.wrong("四十根木头", q.word)));
        assertEquals("Ouvi 六十四 liùshísì (64).", um(q, Verdict.wrong("六十四", q.word)));
        assertEquals("Ouvi 二根 èr gēn (2).", um(q, Verdict.wrong("二根", q.word)));
        assertEquals("Faltou o classificador", um(q, Verdict.tip("十四", q.word, "Faltou o classificador")));
        assertEquals("Faltou dizer quantos: são 14.", um(q, Verdict.half("木头", q.word, "木头")));
        assertEquals("Ouvi 石头 shítou (pedra).", um(q, Verdict.wrong("石头", q.word)));
        assertEquals("Ouvi 木头 mùtou (madeira).", um(Question.word(LEX, LEX.get("shitou")), Verdict.wrong("木头", LEX.get("shitou"))), "o nome sem o complemento entre parênteses");
    }

    @Test void somCurtoDizOQueParece() {
        Question q = Question.word(LEX, LEX.get("mutou"));
        assertEquals("Só ouvi um som curto, parecido com 鱼 yú (peixe): fale a palavra inteira.", um(q, Verdict.wrong("鱼", q.word).unclear()));
        assertEquals("Só ouvi um som curto: fale a palavra inteira.", um(q, Verdict.wrong("魔", q.word).unclear()));
        assertEquals("Não entendi: fale firme, sem sussurrar, perto do microfone.", um(q, Verdict.wrong("", q.word).unclear()));
    }

    @Test void metadeDaPalavra() {
        Word w = LEX.get("xiangzi");
        assertEquals("Só ouvi 箱 (xiāng): fale a palavra inteira.", um(Question.word(LEX, w), Verdict.half("箱子", w, "箱")));
    }

    @Test void todoResultadoTemOQueDizer() {
        Question q = Question.word(LEX, LEX.get("mutou"));
        for (Outcome o : Outcome.values()) {
            ToneCheck.Result r = res(sil("mu4", Grade.BAD, "não caiu", 1, 0, 25));
            assertFalse(Advice.of(LEX, q, new Verdict(o, "木", q.word, null, r, "木", null)).isEmpty(), o.name());
        }
    }
}
