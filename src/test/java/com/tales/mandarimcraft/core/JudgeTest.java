package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.Judge.Outcome;
import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.SpeechEngine.Heard;
import com.tales.mandarimcraft.core.SpeechEngine.Piece;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.tales.mandarimcraft.core.Vozes.silaba;
import static com.tales.mandarimcraft.core.Vozes.silencio;
import static org.junit.jupiter.api.Assertions.*;

/** o que o mod conclui do que o reconhecedor ouviu, sem o reconhecedor: as hipóteses são inventadas, e a voz é sintética */
class JudgeTest {
    private static final Lexicon LEX = Vozes.lexicon();

    /** as hipóteses, da melhor para a pior ("十 九 根"), com os pedaços espalhados por igual de from a to segundos */
    private static List<Heard> ouviu(double from, double to, String... frases) {
        List<Heard> hs = new ArrayList<>();
        for (String f : frases) {
            String[] t = f.split(" "); List<Piece> ps = new ArrayList<>(); double d = (to - from) / t.length;
            for (int i = 0; i < t.length; i++) ps.add(new Piece(t[i], from + i * d, from + (i + 1) * d));
            hs.add(new Heard(f, ps, -hs.size()));
        }
        return hs;
    }
    private static Pitch.Track voz(double[]... partes) { return Pitch.yin(Vozes.sintetica(Vozes.junta(partes), 0.3f)); }
    /** três sílabas retas: há voz para medir; os tons não importam aqui */
    private static final Pitch.Track TRES = voz(silencio(30), silaba(150, 25, 0, 0), silencio(6), silaba(150, 25, 0, 0), silencio(6), silaba(150, 25, 0, 0), silencio(60));

    private static Verdict quantos(String key, int tem, String... frases) { return Judge.count(new Quantity(LEX.get(key)), tem, ouviu(0.3, 1.2, frases), TRES, 1.0); }

    @Test void numeroQueNaoExisteNaoEsconde_oQueEleDisse() {
        // a 1ª opção do reconhecedor para "十九根" às vezes é uma frase que ninguém diz
        Verdict v = quantos("mutou", 19, "十 九 五 根", "十 九 根");
        assertEquals("十九根", v.heard()); assertTrue(v.syllablesOk());
    }

    /** a folha mostra uma coluna por sílaba do que ele disse (a palavra, um apelido dela ou a quantidade): o 汉字, o pinyin e os tons têm que bater */
    @Test void oQueEleDisseTemUmTomPorSilaba() throws Exception {
        int apelidos = 0;
        for (Word w : LEX.all()) for (Word.Form f : w.forms) {
            Verdict v = Judge.word(w, LEX.allForms(), List.of(new Heard(f.recJoined(), List.of(new Piece(f.recJoined(), 0.3, 1.2)), 0)), null, TRES, 1.0);
            if (!v.syllablesOk()) continue;   // três sílabas de voz para uma palavra de uma só, por exemplo
            assertEquals(f.zh(), v.said().zh(), w.key); if (!f.zh().equals(w.zh)) apelidos++;
            confere(v);
        }
        assertTrue(apelidos >= 3, "apelidos conferidos: " + apelidos);
        for (String s : new String[]{"三 十 三 根 木头", "三 十 三 根"}) { Verdict v = quantos("mutou", 33, s); assertTrue(v.syllablesOk(), s); assertEquals(s.replace(" ", ""), v.said().zh()); confere(v); }
    }
    private static void confere(Verdict v) {
        assertEquals(v.said().zh().length(), Pinyin.parse(v.said().py()).size(), v.said().toString()); assertEquals(v.said().zh().length(), v.tones().syls().size(), v.said().toString());
    }

    @Test void soValeOPrimeiroNumeroQueExiste() {
        assertEquals(Outcome.SYLLABLES, quantos("mutou", 40, "十 四 根", "四 十 根").outcome(), "disse 14, tem 40");
        assertTrue(quantos("mutou", 14, "十 四 根", "四 十 根").syllablesOk());
    }

    @Test void aPrimeiraOpcaoJaDaAResposta() {
        // ele fez "é…" antes, e o reconhecedor ouviu um 一 a mais: na 2ª opção já seria outro número
        assertTrue(quantos("mutou", 8, "一 八 根", "一 根").syllablesOk());
    }

    /** 十 (shí) soa quase como 只 (zhī), que está na gramática por ser o classificador de 箱子 */
    @Test void dezOuvidoComoClassificador() {
        assertEquals("三十个", quantos("xiangzi", 30, "三 只 个").heard());
        assertEquals("三十只箱子", quantos("xiangzi", 30, "三 只 只 箱子").heard());
        assertTrue(quantos("xiangzi", 3, "三 只 箱子").syllablesOk(), "três caixas continuam três");
        assertEquals(Outcome.SYLLABLES, quantos("xiangzi", 30, "三 只 箱子").outcome());
    }

    @Test void numeroMaiorQueUmaPilhaNaoViraOutro() {
        Verdict v = quantos("mutou", 14, "七 十 四 根");
        assertEquals(Outcome.SYLLABLES, v.outcome(), "disse 74, tem 14");
        assertEquals("Ouvi 七十四根 qīshísì gēn (74).", Advice.of(LEX, Question.count(LEX, LEX.get("mutou"), 14), v).get(0).text());
    }

    @Test void semOClassificadorVemADica() {
        for (String f : new String[]{"六 十 四", "六 十 四 木头"}) {
            Verdict v = quantos("mutou", 64, f);
            assertEquals(Outcome.TIP, v.outcome(), f); assertTrue(v.note().contains("六十四根"), v.note());
        }
        assertEquals(Outcome.SYLLABLES, quantos("mutou", 63, "六 十 四 木头").outcome(), "o número errado não ganha dica");
        assertEquals(Outcome.TIP, quantos("mutou", 2, "二 根").outcome()); assertEquals(Outcome.TIP, quantos("mutou", 3, "三 个").outcome());
        assertEquals(Outcome.HALF, quantos("mutou", 3, "木头").outcome());
    }

    /** "é… shāzi", com o "zi" só soprado: a palavra cabe inteira onde ele a ouviu, e o "é" antes dela não vira a primeira sílaba */
    @Test void oSomAntesDaPalavraNaoEntraNela() throws Exception {
        double[] eh = silaba(150, 24, -6, -5, -2, 2), sha = silaba(150, 26, 3, 3, 3), sobe = silaba(150, 26, -4, -4, -3, 0, 3);
        Word w = LEX.get("shazi");
        assertTrue(palavra(w, 0.3, 0.9, comSopro(silencio(30), sha)).pass());
        Pitch.Track t = comSopro(silencio(30), eh, silencio(20), sha);
        assertFalse(ToneCheck.check(Pitch.clean(t), t.rms, 0.74, 1.3, null, Pinyin.parse("sha1zi5"), new int[]{1, 5}, 1.0).ok(), "sozinho, o corte cresce para cima do é");
        Verdict v = palavra(w, 0.74, 1.3, t);
        assertTrue(v.pass(), v.tones().summary() + " | " + v.tones().detail());
        assertFalse(palavra(w, 0.74, 1.3, comSopro(silencio(30), eh, silencio(20), sobe)).pass(), "o tom errado continua errado");
    }
    /** a voz, e logo depois dela 0,25 s de sopro */
    private static Pitch.Track comSopro(double[]... partes) { return comSopro(2, partes); }
    /** pausa = quadros de silêncio entre a voz e o sopro */
    private static Pitch.Track comSopro(int pausa, double[]... partes) {
        float[] x = Vozes.sintetica(Vozes.junta(Vozes.junta(partes), silencio(pausa + 88)), 0.3f), chia = Vozes.ruido(new float[x.length], 0.045f, 5);
        int de = x.length - 88 * Pitch.HOP;
        for (int i = de; i < de + 25 * Pitch.HOP; i++) x[i] += chia[i];
        return Pitch.yin(x);
    }
    private static Verdict palavra(Word w, double from, double to, Pitch.Track t) throws Exception {
        return Judge.word(w, LEX.allForms(), List.of(new Heard(w.zh, List.of(new Piece(w.zh, from, to)), 0)), null, t, 1.0);
    }

    /** "mùbàn… mùbǎn": errou, percebeu e disse de novo. Vale a vez em que saiu certa; errar as duas continua errado */
    @Test void quemErraECorrigeNaMesmaFala() throws Exception {
        double[] cai = silaba(150, 24, 4, 3, 0, -3), fundo = silaba(150, 30, -3, -5, -5, -3), alto = silaba(150, 24, 3, 3), sobe = silaba(150, 30, -4, -3, 0, 3);
        Word w = LEX.get("muban");
        List<Heard> hs = List.of(new Heard("木板 木板", List.of(new Piece("木板", 0.3, 0.84), new Piece("木板", 1.22, 1.8)), 0));
        assertTrue(Judge.word(w, LEX.allForms(), hs, null, voz(silencio(30), cai, silencio(4), cai, silencio(40), cai, silencio(4), fundo, silencio(60)), 1.0).pass());
        assertTrue(Judge.word(w, LEX.allForms(), hs, null, voz(silencio(30), cai, silencio(4), fundo, silencio(40), cai, silencio(4), cai, silencio(60)), 1.0).pass());
        assertFalse(Judge.word(w, LEX.allForms(), hs, null, voz(silencio(30), cai, silencio(4), cai, silencio(40), cai, silencio(4), sobe, silencio(60)), 1.0).pass(), "errou duas vezes");
        List<Heard> tres = List.of(new Heard("木板 木板 木板", List.of(new Piece("木板", 0.3, 0.84), new Piece("木板", 1.22, 1.8), new Piece("木板", 2.2, 2.78)), 0));
        assertFalse(Judge.word(w, LEX.allForms(), tres, null, voz(silencio(30), cai, silencio(4), cai, silencio(40), cai, silencio(4), sobe, silencio(40), cai, silencio(4), fundo, silencio(60)), 1.0).pass(), "foi de tom em tom até acertar");
        // e no número também
        Quantity q = new Quantity(LEX.get("mutou")); hs = List.of(new Heard("三 根 三 根", List.of(new Piece("三", 0.3, 0.54), new Piece("根", 0.58, 0.82), new Piece("三", 1.22, 1.46), new Piece("根", 1.5, 1.74)), 0));
        assertTrue(Judge.count(q, 3, hs, voz(silencio(30), sobe, silencio(4), alto, silencio(40), alto, silencio(4), alto, silencio(60)), 1.0).pass());
        assertFalse(Judge.count(q, 3, hs, voz(silencio(30), sobe, silencio(4), alto, silencio(40), sobe, silencio(4), alto, silencio(60)), 1.0).pass());
    }

    /** "mù… mù": só o começo de 木头, dito duas vezes. Tem voz para duas sílabas, e o reconhecedor completa sozinho o que faltou */
    @Test void comecoRepetidoNaoEhAPalavra() throws Exception {
        double[] cai = silaba(150, 24, 4, 3, 0, -3);
        Word w = LEX.get("mutou");
        List<Heard> hs = List.of(new Heard("木头 木头", List.of(new Piece("木头", 0.3, 0.54), new Piece("木头", 0.74, 0.98)), 0));
        Pitch.Track t = voz(silencio(30), cai, silencio(20), cai, silencio(60));
        assertEquals(Judge.Outcome.HALF, Judge.word(w, LEX.allForms(), hs, ouvido(new Heard("木 木", List.of(), 5), new Heard("木头", List.of(), 3)), t, 1.0).outcome());
        // a palavra inteira ganha; e com voz para as duas sílabas, um começo só (o "tou" saiu fraco) não acusa ninguém
        assertNotEquals(Judge.Outcome.HALF, Judge.word(w, LEX.allForms(), hs, ouvido(new Heard("木 木", List.of(), 3), new Heard("木头", List.of(), 5)), t, 1.0).outcome());
        assertNotEquals(Judge.Outcome.HALF, Judge.word(w, LEX.allForms(), hs, ouvido(new Heard("木", List.of(), 5), new Heard("木头", List.of(), 3)), t, 1.0).outcome());
    }
    private static Judge.Ear ouvido(Heard... hs) {
        return new Judge.Ear() { public List<Heard> hear(String grammar, int nbest) { return List.of(hs); } public boolean knows(String word) { return true; } };
    }

    /** dita com pausas, o reconhecedor se engana de lugar: ouve a palavra inteira num pedaço dela, e outra coisa no resto */
    @Test void palavraComPausasOuvidaNoLugarErrado() throws Exception {
        double[] alto = silaba(150, 26, 3, 3), fundo = silaba(150, 34, -3, -5, -5, -1), sobe = silaba(150, 30, -2, -2, 1, 4);
        // 蜘蛛眼: o "zhī" saiu 纸, e 蜘蛛 coube só no "zhū"
        Word olho = LEX.get("zhizhuyan");
        List<Heard> hs = List.of(new Heard("纸 蜘蛛 眼", List.of(new Piece("纸", 0.3, 0.56), new Piece("蜘蛛", 1.1, 1.4), new Piece("眼", 1.9, 2.3)), 0));
        assertTrue(Judge.word(olho, LEX.allForms(), hs, null, voz(silencio(30), alto, silencio(55), alto, silencio(55), fundo, silencio(60)), 1.0).pass());
        assertFalse(Judge.word(olho, LEX.allForms(), hs, null, voz(silencio(30), alto, silencio(55), fundo, silencio(55), alto, silencio(60)), 1.0).pass(), "com os tons trocados, não");
        // 绳子: a palavra inteira no "shéng", e o "zi", soprado meio segundo depois, ouvido de novo: não é só metade
        Word corda = LEX.get("shengzi");
        hs = List.of(new Heard("绳子 子", List.of(new Piece("绳子", 0.3, 0.62), new Piece("子", 1.1, 1.4)), 0));
        Judge.Ear metade = new Judge.Ear() {
            @Override public List<Heard> hear(String grammar, int nbest) { return List.of(new Heard("绳", List.of(), 0)); }
            @Override public boolean knows(String word) { return true; }
        };
        Verdict v = Judge.word(corda, LEX.allForms(), hs, metade, comSopro(50, silencio(30), sobe), 1.0);
        assertTrue(v.pass(), v.outcome() + " " + (v.tones() == null ? v.note() : v.tones().summary()));
        hs = List.of(new Heard("绳子", List.of(new Piece("绳子", 0.3, 0.62)), 0));
        assertEquals(Outcome.HALF, Judge.word(corda, LEX.allForms(), hs, metade, voz(silencio(30), sobe, silencio(60)), 1.0).outcome(), "sem o fim, é metade");
    }

    /** um som mais curto que a resposta não é resposta errada; um tão comprido quanto ela, ou um número inteiro, é */
    @Test void somCurtoDemaisNaoEhResposta() {
        Pitch.Track hum = voz(silencio(30), silaba(150, 30, 0, 0), silencio(60));
        Question duas = Question.word(LEX, LEX.get("mutou")), uma = Question.word(LEX, LEX.get("men")), quantos = Question.count(LEX, LEX.get("mutou"), 12);
        Verdict outra = Verdict.wrong("煤", LEX.get("mutou"));
        assertTrue(duas.unclear(outra, hum)); assertFalse(duas.unclear(outra, TRES)); assertFalse(uma.unclear(outra, hum));
        assertTrue(uma.unclear(Verdict.wrong("", LEX.get("men")), hum), "nada que o reconhecedor conheça");
        assertTrue(quantos.unclear(Verdict.wrong("木头", LEX.get("mutou")), hum)); assertFalse(quantos.unclear(Verdict.wrong("三根", LEX.get("mutou")), hum), "disse outro número");
    }
}
