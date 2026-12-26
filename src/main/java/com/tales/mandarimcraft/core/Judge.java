package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.SpeechEngine.Heard;
import com.tales.mandarimcraft.core.SpeechEngine.Piece;

import java.io.IOException;
import java.util.List;

/**
 * Julga uma fala: as sílabas são as da resposta pedida? os tons saíram certos? Recebe as hipóteses do reconhecedor e a
 * medida da altura da voz. Sem nada do Minecraft: os testes do projeto passam por aqui as gravações de nativos.
 */
public final class Judge {
    private Judge() {}

    /**
     * Quantas hipóteses olhar: a palavra pedida vale se estiver entre elas. O reconhecedor costuma ficar entre duas ou
     * três com nota quase igual.
     */
    public static final int NBEST = 3;
    /** menos voz que isto (em quadros de 10 ms) no trecho da palavra não é fala: é ruído que o reconhecedor tomou pela palavra */
    static final int MIN_VOICED = 8;

    /** do melhor para o pior: entre duas escutas da mesma fala vale a primeira desta lista */
    public enum Outcome {
        /** palavra e tons certos */
        PASS("ok"),
        /** a palavra certa e o tom bem no limite: com a mesma gravação medida alguns milissegundos adiante, passaria */
        CLOSE("porpouco"),
        /** a palavra certa com algum tom errado */
        TONES("tom"),
        /** a palavra certa, mas em nenhuma sílaba deu para medir a voz (sussurro, voz rouca): o tom não foi conferido */
        UNMEASURED("semmedida"),
        /** na quantidade: o número está certo, mas o classificador (ou o 两) não; vem uma dica em vez de contar como erro */
        TIP("dica"),
        /** só um pedaço: o começo da palavra ("xiāng" de 箱子), ou só o nome do item quando a pergunta é quantos ele tem */
        HALF("metade"),
        /** falou, mas não foi a palavra */
        SYLLABLES("silabas"),
        /** não falou nada */
        SILENT("silencio"),
        /** a análise falhou por dentro: não é resposta errada */
        ERROR("erro");

        /** para o nome da gravação e o log */
        public final String tag;
        Outcome(String tag) { this.tag = tag; }
    }

    /**
     * O que saiu de uma fala.
     * heard = a hipótese do reconhecedor que valeu; first = a 1ª opção dele, quando a que valeu foi outra (para o log);
     * word = a palavra pedida (no treino livre, a que ele disse; null se nenhuma); note = a dica (TIP) ou o pedaço que ele disse (HALF).
     */
    public record Verdict(Outcome outcome, String heard, Word word, ToneCheck.Result tones, String note, String first) {
        static Verdict silent(Word w) { return new Verdict(Outcome.SILENT, "", w, null, null, null); }
        static Verdict wrong(String heard, Word w) { return new Verdict(Outcome.SYLLABLES, heard, w, null, null, null); }
        static Verdict tip(String heard, Word w, String tip) { return new Verdict(Outcome.TIP, heard, w, null, tip, null); }
        static Verdict half(String heard, Word w, String part) { return new Verdict(Outcome.HALF, heard, w, null, part, null); }
        /**
         * as sílabas são as da palavra; passa se os tons também. Se a palavra tem tom para conferir e não deu para medir a
         * voz em nenhuma sílaba, não passa: aceitar seria dar de graça.
         */
        static Verdict said(String heard, String first, Word w, ToneCheck.Result tones) {
            boolean blind = tones.checked() > 0 && tones.measured() == 0;
            return new Verdict(blind ? Outcome.UNMEASURED : tones.ok() ? Outcome.PASS : Outcome.TONES, heard, w, tones, null, first);
        }
        public static Verdict failed(Word w) { return new Verdict(Outcome.ERROR, "", w, null, null, null); }

        /** o mesmo resultado, só que no limite */
        Verdict close() { return new Verdict(Outcome.CLOSE, heard, word, tones, note, first); }

        public boolean pass() { return outcome == Outcome.PASS; }
        public boolean spoke() { return outcome != Outcome.SILENT; }
        /** disse a palavra pedida, inteira (os tons podem estar errados) */
        public boolean syllablesOk() { return outcome == Outcome.PASS || outcome == Outcome.CLOSE || outcome == Outcome.TONES; }
    }

    /** a mesma gravação, para ouvir de novo com outra gramática */
    public interface Ear {
        List<Heard> hear(String grammar, int nbest) throws IOException;
        /** o modelo conhece este texto como palavra? */
        boolean knows(String word);
    }

    /**
     * O desafio de uma palavra. spoke = o detector percebeu fala: com voz muito baixa ele não percebe, mas o reconhecedor
     * pode ter ouvido; com só silêncio as hipóteses vêm vazias. ear = para conferir se ele disse a palavra inteira.
     */
    public static Verdict word(Word target, List<Word.Form> all, List<Heard> hs, Ear ear, Pitch.Track track, boolean spoke, double tol) throws IOException {
        String top = hs.isEmpty() ? "" : hs.get(0).joined();
        if (!spoke && top.isEmpty()) return Verdict.silent(target);
        for (Heard h : hs) {
            Answer.Match m = Answer.match(h.joined(), target.forms, all);
            if (!m.syllablesOk()) continue;
            double[] f = Pitch.clean(track);
            String part = half(m.form(), f, track.rms, ear);
            if (part != null) return Verdict.half(h.joined(), target, part);
            return tones(target, m.form(), h, h == hs.get(0) ? null : top, f, track.rms, tol);
        }
        return Verdict.wrong(top, target);
    }

    /**
     * Disse só o começo da palavra? O reconhecedor espera a palavra pedida e a "ouve" já na primeira sílaba: das falas
     * cortadas depois da 1ª sílaba, 70% eram aceitas. Se há menos trechos de voz do que sílabas, ele ouve de novo tendo
     * que escolher entre a palavra inteira e o começo dela. Nas gravações de nativos isto pega 86% das falas pela metade
     * e não acusa nenhuma palavra inteira (nem as emendadas, como 羊毛, nem as com pausa).
     * @return o pedaço, em caracteres da palavra ("箱"); null = disse tudo (ou não dá para saber)
     */
    static String half(Word.Form form, double[] f, double[] rms, Ear ear) throws IOException {
        int n = Pinyin.parse(form.py()).size();
        if (ear == null || n < 2 || form.zh().length() != form.recJoined().length() || Syllables.voices(f, rms) >= n) return null;
        String all = form.recJoined(), part = null, g = Grammar.wholeOrPart(form, ear::knows);
        if (g == null) return null;
        double whole = Double.NEGATIVE_INFINITY, best = Double.NEGATIVE_INFINITY;
        for (Heard h : ear.hear(g, 8)) {
            String s = h.joined();
            if (s.contains(all)) whole = Math.max(whole, h.score());
            else if (!s.isEmpty() && all.startsWith(s) && h.score() > best) { best = h.score(); part = s; }
        }
        return part != null && best > whole ? form.zh().substring(0, part.length()) : null;
    }

    /** o treino livre: vale o nome de qualquer item; a palavra "pedida" é a que ele disse (a forma mais longa que aparece no que ouviu) */
    public static Verdict any(Iterable<Word> words, List<Word.Form> all, List<Heard> hs, Pitch.Track track, boolean spoke, double tol) throws IOException {
        String top = hs.isEmpty() ? "" : hs.get(0).joined();
        if (!spoke && top.isEmpty()) return Verdict.silent(null);
        Word said = null; int best = 0;
        for (Word w : words) for (Word.Form f : w.forms) {
            String r = f.recJoined();
            if (r.length() > best && top.contains(r)) { said = w; best = r.length(); }
        }
        return said == null ? Verdict.wrong(top, null) : word(said, all, hs.subList(0, 1), null, track, spoke, tol);
    }

    private static Verdict tones(Word w, Word.Form form, Heard h, String first, double[] f, double[] rms, double tol) {
        double from = -1, to = -1; double[][] secs = null;
        List<Pinyin.Syl> syls = Pinyin.parse(form.py());
        if (!h.pieces().isEmpty()) {
            // só o trecho da palavra pedida (ouviu "木头石头": o tom é conferido em 木头, não nas quatro sílabas)
            int[] sp = SpeechEngine.span(h.pieces(), form.recJoined());
            if (sp == null) sp = SpeechEngine.span(h.pieces(), form.zh());
            if (sp == null) sp = new int[]{0, h.pieces().size()};
            List<Piece> ps = h.pieces().subList(sp[0], sp[1]);
            from = ps.get(0).start(); to = ps.get(ps.size() - 1).end();
            if (ps.size() == syls.size()) secs = SpeechEngine.perSyllable(ps, syls.size());
        }
        return said(w, h.joined(), first, ToneCheck.check(f, rms, from, to, secs, syls, Pinyin.expected(form.zh(), syls), tol));
    }

    private static Verdict said(Word w, String heard, String first, ToneCheck.Result tones) {
        // quase sem voz no trecho: foi ruído que o reconhecedor (que espera a palavra) tomou por ela
        return tones.voiced() < MIN_VOICED ? Verdict.wrong("", w) : Verdict.said(heard, first, w, tones);
    }

    /**
     * "Quantos você tem?" (n = a resposta): confere o número, o classificador (dica se usou 个 no lugar do certo, se
     * faltou, ou se usou 二 no lugar de 两) e os tons da frase que ele disse, com as regras das quantidades. Só vale a 1ª
     * hipótese: o que se pergunta é o número, e aceitar a 2ª ou a 3ª deixaria passar 十四 por 四十.
     */
    public static Verdict count(Quantity q, int n, List<Heard> hs, Pitch.Track track, boolean spoke, double tol) {
        Word w = q.word;
        Heard h = hs.isEmpty() ? null : hs.get(0);
        String heard = h == null ? "" : h.joined();
        if (!spoke && heard.isEmpty()) return Verdict.silent(w);
        Word.Form mw0 = w.mw.get(0);
        Quantity.Said s = q.find(heard);
        String num = Counting.zhCount(n);
        if (s == null && (heard.equals(num) || n == 2 && heard.equals("二")))
            return Verdict.tip(heard, w, "Faltou o classificador: " + num + mw0.zh() + " (" + Pinyin.pretty(Counting.pyCount(n) + " " + mw0.py()) + ").");
        if (s == null) for (Word.Form f : w.forms) if (heard.equals(f.recJoined())) return Verdict.half(heard, w, f.zh());   // disse o nome, sem o número
        if (s == null || s.n() != n) return Verdict.wrong(heard, w);
        if (s.er()) return Verdict.tip(heard, w, "Antes do classificador o 2 é 两 (liǎng), não 二.");
        if (!s.mwOk()) return Verdict.tip(heard, w, "Para " + w.zh + " o classificador é " + mw0.zh() + " (" + Pinyin.pretty(mw0.py()) + "), não " + s.mw().zh() + ".");
        String zh = num + s.mw().zh() + (s.noun() == null ? "" : s.noun().zh());
        String py = Counting.pyCount(n) + " " + s.mw().py() + (s.noun() == null ? "" : " " + s.noun().py());
        List<Pinyin.Syl> syls = Pinyin.parse(py);
        double from = -1, to = -1; double[][] secs = null;
        int[] sp = SpeechEngine.span(h.pieces(), s.joined());
        if (sp != null) {
            List<Piece> ps = h.pieces().subList(sp[0], sp[1]);
            from = ps.get(0).start(); to = ps.get(ps.size() - 1).end();
            secs = SpeechEngine.perSyllable(ps, syls.size());
        }
        return said(w, heard, null, ToneCheck.check(Pitch.clean(track), track.rms, from, to, secs, syls, Counting.expected(zh, syls, Counting.syllables(n)), tol));
    }
}
