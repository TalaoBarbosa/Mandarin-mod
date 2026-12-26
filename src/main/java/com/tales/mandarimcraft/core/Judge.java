package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.SpeechEngine.Heard;
import com.tales.mandarimcraft.core.SpeechEngine.Piece;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;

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
    /** na quantidade, para achar a primeira que existe: a certa costuma ser a 2ª ou a 3ª */
    static final int NBEST_COUNT = 5;
    /** menos voz que isto (em quadros de 10 ms) no trecho da palavra não é fala: é ruído que o reconhecedor tomou pela palavra */
    static final int MIN_VOICED = 8;
    /** voz (em quadros por sílaba) com que uma palavra cabe inteira num trecho */
    private static final int ROOMY = 15;
    /** o custo (veja Syllables) até onde uma divisão em sílabas não cortou som contínuo nenhum */
    private static final double CLEAN = 0.8;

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
        /** um som que não chega a ser resposta: um "hm…" mais curto que a palavra, um sussurro, um barulho */
        UNCLEAR("confuso"),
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
     * word = a palavra pedida (no treino livre, a que ele disse; null se nenhuma);
     * said = o que ele disse, quando as sílabas são as certas: a palavra, um apelido dela ou a quantidade, com ou sem o nome;
     * note = a dica (TIP) ou o pedaço que ele disse (HALF).
     */
    public record Verdict(Outcome outcome, String heard, Word word, Word.Form said, ToneCheck.Result tones, String note, String first) {
        static Verdict silent(Word w) { return new Verdict(Outcome.SILENT, "", w, null, null, null, null); }
        static Verdict wrong(String heard, Word w) { return new Verdict(Outcome.SYLLABLES, heard, w, null, null, null, null); }
        static Verdict tip(String heard, Word w, String tip) { return new Verdict(Outcome.TIP, heard, w, null, null, tip, null); }
        static Verdict half(String heard, Word w, String part) { return new Verdict(Outcome.HALF, heard, w, null, null, part, null); }
        /**
         * as sílabas são as da palavra; passa se os tons também. Se a palavra tem tom para conferir e não deu para medir a
         * voz em nenhuma sílaba, não passa: aceitar seria dar de graça.
         */
        static Verdict said(String heard, String first, Word w, Word.Form said, ToneCheck.Result tones) {
            boolean blind = tones.checked() > 0 && tones.measured() == 0;
            return new Verdict(blind ? Outcome.UNMEASURED : tones.ok() ? Outcome.PASS : Outcome.TONES, heard, w, said, tones, null, first);
        }
        public static Verdict failed(Word w) { return new Verdict(Outcome.ERROR, "", w, null, null, null, null); }

        /** o mesmo resultado, só que no limite */
        Verdict close() { return new Verdict(Outcome.CLOSE, heard, word, said, tones, note, first); }
        /** o mesmo som, que não chega a ser resposta */
        Verdict unclear() { return new Verdict(Outcome.UNCLEAR, heard, word, null, null, null, null); }

        public boolean pass() { return outcome == Outcome.PASS; }
        /** disse a palavra pedida, inteira (os tons podem estar errados) */
        public boolean syllablesOk() { return outcome == Outcome.PASS || outcome == Outcome.CLOSE || outcome == Outcome.TONES; }
    }

    /** a mesma gravação, para ouvir de novo com outra gramática */
    public interface Ear {
        List<Heard> hear(String grammar, int nbest) throws IOException;
        /** o modelo conhece este texto como palavra? */
        boolean knows(String word);
    }

    /** O desafio de uma palavra. ear = para conferir se ele disse a palavra inteira (null = já foi conferido). */
    public static Verdict word(Word target, List<Word.Form> all, List<Heard> hs, Ear ear, Pitch.Track track, double tol) throws IOException {
        String top = hs.isEmpty() ? "" : hs.get(0).joined();
        for (Heard h : hs) {
            Answer.Match m = Answer.match(h.joined(), target.forms, all);
            if (!m.syllablesOk()) continue;
            double[] f = Pitch.clean(track);
            Where at = where(m.form(), h.pieces());
            String part = at != null && at.endAgain ? null : half(m.form(), f, track.rms, ear);
            if (part != null) return Verdict.half(h.joined(), target, part);
            List<Pinyin.Syl> syls = Pinyin.parse(m.form().py());
            int[] exp = Pinyin.expected(m.form().zh(), syls);
            return said(target, h.joined(), h == hs.get(0) ? null : top, m.form(), eachTime(f, h.pieces(), m.form().recJoined(), (v, ps) -> {
                Where w = where(m.form(), ps);
                return w == null ? check(v, track.rms, -1, -1, null, syls, exp, tol) : check(v, track.rms, w.from, w.to, w.secs, syls, exp, tol);
            }));
        }
        return Verdict.wrong(top, target);
    }

    /**
     * Disse duas vezes: começou, parou e disse de novo ("píng… píngguǒ"), ou errou, percebeu e corrigiu. Cada vez é julgada
     * sozinha, com a voz das outras apagada; vale a que saiu certa e, se nenhuma saiu, a última.
     *
     * Uma palavra dita uma vez só, com pausas, a 1ª escuta às vezes também ouve em dobro. Aí quem decide é a 2ª, sem as
     * pausas (veja Attempt e Squeezed), que não tem esse engano.
     */
    private static ToneCheck.Result eachTime(double[] f, List<Piece> pieces, String said, BiFunction<double[], List<Piece>, ToneCheck.Result> judge) {
        List<int[]> times = times(pieces, said);
        if (times.size() < 2) return judge.apply(f, pieces);
        ToneCheck.Result last = null;
        // corrigir vale: de duas vezes, basta uma certa. De três em diante, duas: em "tū, tú, tǔ, tù" o tom certo está sempre lá, uma vez só
        int need = times.size() > 2 ? 2 : 1;
        for (int k = 0; k < times.size(); k++) {
            // da vez anterior até a próxima
            int a = k == 0 ? 0 : times.get(k - 1)[1], b = k + 1 == times.size() ? pieces.size() : times.get(k + 1)[0];
            int from = a == 0 ? 0 : frame(pieces.get(a - 1).end(), f), to = b == pieces.size() ? f.length : frame(pieces.get(b).start(), f);
            double[] only = new double[f.length];
            if (from < to) System.arraycopy(f, from, only, from, to - from);
            ToneCheck.Result r = judge.apply(only, pieces.subList(a, b));
            if (r.ok() && r.measured() == r.checked() && r.voiced() >= MIN_VOICED) { if (--need == 0) return r; continue; }
            if (last == null || r.measured() > 0) last = r;   // sem voz para medir: ele tomou a respiração pela palavra
        }
        return last;
    }

    /** cada vez que isto aparece no que ele ouviu: {o primeiro pedaço, o seguinte ao último} */
    static List<int[]> times(List<Piece> pieces, String said) {
        List<int[]> out = new ArrayList<>();
        for (int a = 0; a < pieces.size(); ) {
            int[] at = SpeechEngine.span(pieces.subList(a, pieces.size()), said);
            if (at == null) break;
            out.add(new int[]{a + at[0], a + at[1]});
            a += at[1];
        }
        return out;
    }

    private static int frame(double sec, double[] f) { return (int) Math.max(0, Math.min(f.length, Math.round(100 * sec))); }

    /**
     * Disse só o começo da palavra? O reconhecedor espera a palavra pedida e a "ouve" já na primeira sílaba: das falas
     * cortadas depois da 1ª sílaba, 70% eram aceitas. Então ele ouve de novo tendo que escolher entre a palavra inteira e o
     * começo dela. Nas gravações de nativos isto pega 86% das falas pela metade e não acusa nenhuma palavra inteira (nem as
     * emendadas, como 羊毛, nem as com pausa). Se há voz para todas as sílabas, só conta o começo repetido ("mù… mù").
     * @return o pedaço, em caracteres da palavra ("箱"); null = disse tudo (ou não dá para saber)
     */
    static String half(Word.Form form, double[] f, double[] rms, Ear ear) throws IOException {
        int n = Pinyin.parse(form.py()).size();
        if (ear == null || n < 2 || form.zh().length() != form.recJoined().length()) return null;
        boolean few = Syllables.voices(f, rms) < n;
        String all = form.recJoined(), part = null, g = Grammar.wholeOrPart(form, ear::knows);
        if (g == null) return null;
        double whole = Double.NEGATIVE_INFINITY, best = Double.NEGATIVE_INFINITY;
        for (Heard h : ear.hear(g, 8)) {
            String s = h.joined(), once = s.replaceAll("^(.+?)\\1+$", "$1");   // 木木 → 木
            if (s.contains(all)) whole = Math.max(whole, h.score());
            else if (!s.isEmpty() && all.startsWith(once) && (few || !once.equals(s)) && h.score() > best) { best = h.score(); part = once; }
        }
        return part != null && best > whole ? form.zh().substring(0, part.length()) : null;
    }

    /** o treino livre: vale qualquer palavra do dicionário; a palavra "pedida" é a que ele disse (a forma mais longa que aparece no que ouviu) */
    public static Verdict any(Iterable<Word> words, List<Word.Form> all, List<Heard> hs, Pitch.Track track, double tol) throws IOException {
        String top = hs.isEmpty() ? "" : hs.get(0).joined();
        Word said = null; int best = 0;
        for (Word w : words) for (Word.Form f : w.forms) {
            String r = f.recJoined();
            if (r.length() > best && top.contains(r)) { said = w; best = r.length(); }
        }
        return said == null ? Verdict.wrong(top, null) : word(said, all, hs.subList(0, 1), null, track, tol);
    }

    /**
     * Onde o reconhecedor ouviu a palavra (em segundos), e cada sílaba dela se ele separa (null = não).
     * endAgain = o fim dela veio de novo logo depois: numa palavra dita com pausas ("shéng… zi") ele às vezes já a ouve
     * inteira na primeira sílaba (绳子 子), e aí ela só acaba no segundo 子.
     */
    private record Where(double from, double to, double[][] secs, boolean endAgain) {}

    private static Where where(Word.Form form, List<Piece> pieces) {
        if (pieces.isEmpty()) return null;
        // só o trecho da palavra pedida (ouviu "木头石头": o tom é conferido em 木头, não nas quatro sílabas)
        int[] sp = SpeechEngine.span(pieces, form.recJoined());
        if (sp == null) sp = SpeechEngine.span(pieces, form.zh());
        if (sp == null) sp = new int[]{0, pieces.size()};
        List<Piece> ps = pieces.subList(sp[0], sp[1]);
        String next = sp[1] < pieces.size() ? pieces.get(sp[1]).text() : "";
        boolean again = !next.isEmpty() && next.length() < form.recJoined().length() && form.recJoined().endsWith(next);
        int n = Pinyin.parse(form.py()).size();
        return new Where(ps.get(0).start(), again ? pieces.get(sp[1]).end() : ps.get(ps.size() - 1).end(), !again && ps.size() == n ? SpeechEngine.perSyllable(ps, n) : null, again);
    }

    /**
     * Os tons, medidos onde a palavra está (from a to, em segundos). Quem faz "hm…" antes emenda outro som nela, e a
     * divisão em sílabas cresce para cima dele: se a palavra cabe inteira onde o reconhecedor a ouviu, o que veio antes não
     * é dela. Mas numa palavra dita com pausas ele se engana de lugar, e aí há duas medidas possíveis: vale a melhor.
     */
    private static ToneCheck.Result check(double[] f, double[] rms, double from, double to, double[][] secs, List<Pinyin.Syl> syls, int[] exp, double tol) {
        int a = (int) (from * 100) - 5, b = (int) Math.ceil(to * 100) + 5;   // com 5 quadros de folga de cada lado
        double[] only = f.clone();
        boolean after = false;
        for (int i = 0; i < f.length; i++) if (i < a || i >= b) { only[i] = 0; after |= i >= b && f[i] > 0; }
        Syllables.Split in = from < 0 ? null : Syllables.find(only, rms, a, b, syls, null), out = Syllables.find(f, rms, -1, -1, syls, null);
        if (in == null || Arrays.stream(only).filter(v -> v > 0).count() < ROOMY * syls.size() && !clean(in, f)) {
            ToneCheck.Result r = ToneCheck.check(f, rms, from, to, secs, syls, exp, tol);
            return r.ok() || from < 0 ? r : better(r, ToneCheck.check(f, rms, -1, -1, null, syls, exp, tol));
        }
        ToneCheck.Result r = ToneCheck.check(only, rms, from, to, secs, syls, exp, tol);
        if (r.ok()) return r;
        // há voz depois dali; ou ali uma sílaba teria de ser cortada ao meio, e na fala toda cada uma tem a sua voz
        if (after) r = better(r, ToneCheck.check(f, rms, from, to, secs, syls, exp, tol));
        return !r.ok() && !clean(in, f) && clean(out, f) ? better(r, ToneCheck.check(f, rms, -1, -1, null, syls, exp, tol)) : r;
    }

    private static ToneCheck.Result better(ToneCheck.Result r, ToneCheck.Result other) { return other.ok() ? other : r; }

    /** a voz já vem partida nas sílabas, sem cortar som contínuo nenhum, e todas têm voz para medir (menos a última, se saiu soprada)? */
    private static boolean clean(Syllables.Split s, double[] f) {
        for (int k = 0; k < s.syl().length - (s.creaky() ? 1 : 0); k++) {
            int voiced = 0;
            for (int i = s.syl()[k][0]; i < s.syl()[k][1]; i++) if (f[i] > 0) voiced++;
            if (voiced < ToneCheck.MIN_POINTS) return false;
        }
        return s.cost() <= CLEAN;
    }

    private static Verdict said(Word w, String heard, String first, Word.Form form, ToneCheck.Result tones) {
        // quase sem voz no trecho: foi ruído que o reconhecedor (que espera a palavra) tomou por ela
        return tones.voiced() < MIN_VOICED ? Verdict.wrong("", w) : Verdict.said(heard, first, w, form, tones);
    }

    /**
     * "Quantos você tem?" (n = a resposta): confere o número, o classificador (dica se usou 个 no lugar do certo, se
     * faltou, ou se usou 二 no lugar de 两) e os tons da frase que ele disse, com as regras das quantidades.
     *
     * Só vale a 1ª hipótese que alguém diria (o reconhecedor às vezes prefere 十九五根, que não existe, a 十九根), sem olhar
     * a resposta: aceitar qualquer uma das outras deixaria passar 十四 por 四十. Um 一 a mais no começo é o "é…" de quem
     * está pensando.
     */
    public static Verdict count(Quantity q, int n, List<Heard> hs, Pitch.Track track, double tol) {
        Word w = q.word;
        Heard h = hs.stream().map(q::tens).filter(x -> q.sayable(x.joined()) || x.joined().startsWith("一") && q.sayable(x.joined().substring(1))).findFirst().orElse(hs.isEmpty() ? null : hs.get(0));
        String heard = h == null ? "" : h.joined();
        Word.Form mw0 = w.mw.get(0);
        Quantity.Said s = q.find(heard);
        String num = Counting.zhCount(n), only = q.withoutNoun(heard);   // "六十四木头" também é o número sem o classificador
        if (s == null && (only.equals(num) || n == 2 && only.equals("二")))
            return Verdict.tip(heard, w, "Faltou o classificador: " + num + mw0.zh() + " (" + Pinyin.pretty(Counting.pyCount(n) + " " + mw0.py()) + ").");
        if (s == null) for (Word.Form f : w.forms) if (heard.equals(f.recJoined())) return Verdict.half(heard, w, f.zh());   // disse o nome, sem o número
        if (s == null || s.n() != n) return Verdict.wrong(heard, w);
        if (s.er()) return Verdict.tip(heard, w, "Antes do classificador o 2 é 两 (liǎng), não 二.");
        if (!s.mwOk()) return Verdict.tip(heard, w, "Para " + w.zh + " o classificador é " + mw0.zh() + " (" + Pinyin.pretty(mw0.py()) + "), não " + s.mw().zh() + ".");
        String zh = num + s.mw().zh() + (s.noun() == null ? "" : s.noun().zh());
        String py = Counting.pyCount(n) + " " + s.mw().py() + (s.noun() == null ? "" : " " + s.noun().py());
        List<Pinyin.Syl> syls = Pinyin.parse(py);
        int[] exp = Counting.expected(zh, syls, Counting.syllables(n));
        double[] f = Pitch.clean(track);
        return said(w, heard, null, new Word.Form(zh, py), eachTime(f, h.pieces(), s.joined(), (v, all) -> {
            int[] sp = SpeechEngine.span(all, s.joined());
            if (sp == null) return check(v, track.rms, -1, -1, null, syls, exp, tol);
            List<Piece> ps = all.subList(sp[0], sp[1]);
            return check(v, track.rms, ps.get(0).start(), ps.get(ps.size() - 1).end(), SpeechEngine.perSyllable(ps, syls.size()), syls, exp, tol);
        }));
    }
}
