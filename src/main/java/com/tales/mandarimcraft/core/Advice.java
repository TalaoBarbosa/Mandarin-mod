package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.ToneCheck.Grade;
import com.tales.mandarimcraft.core.ToneCheck.SylResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * O que a tela diz depois de uma fala: poucas linhas, cada uma com o que saiu e o que fazer. Uma linha por sílaba errada:
 * antes só a primeira ganhava a explicação, e quase sempre o problema era o 2º tom da última.
 */
public final class Advice {
    private Advice() {}

    /** uma linha; syl = a sílaba de que ela fala ("tái"), ou "" se é da fala toda */
    public record Line(String syl, Grade grade, String text) {}

    /** no máximo tantas linhas: cabe embaixo do desenho sem cobrir a mira */
    static final int MAX = 3;
    /** sílaba com menos pontos (de 10 ms) que isto é curta para um 2º ou 3º tom: os nativos usam ~27 */
    static final int HURRIED = 18;

    private static final String[] ORDER = {"", "segure alto e reto", "suba, como \"é?\"", "desça bem fundo", "caia, como \"Não!\""};
    private static final String[] BRIEF = {"", "alto e reto", "suba", "bem fundo", "caia"};

    /** as linhas do resultado; vazio = saiu tudo limpo */
    public static List<Line> of(Lexicon lex, Question q, Verdict v) {
        return switch (v.outcome()) {
            case PASS, CLOSE, TONES -> tones(v.tones());
            case UNMEASURED -> line("Não deu para medir o tom: fale firme e mais devagar.");
            case TIP -> line(v.note());
            case HALF -> line(q.count > 0 ? "Faltou dizer quantos: são " + q.count + "." : "Só ouvi " + part(v.word(), v.note()) + ": fale a palavra inteira.");
            case SYLLABLES -> { String s = heard(lex, q, v.heard()); yield line(s == null ? "Não entendi: fale mais perto do microfone." : "Ouvi " + s + "."); }
            case UNCLEAR -> {
                String s = heard(lex, q, v.heard());
                yield line(v.heard().isEmpty() ? "Não entendi: fale firme, sem sussurrar, perto do microfone."
                        : "Só ouvi um som curto" + (s == null ? "" : ", parecido com " + s) + ": " + (q.count > 0 ? "diga quantos são." : "fale a palavra inteira."));
            }
            case SILENT -> line("Não ouvi nada: a barra embaixo do tempo tem que mexer.");
            case ERROR -> line("Tive um problema ao analisar. Não foi você.");
        };
    }

    private static List<Line> line(String text) { return List.of(new Line("", Grade.NONE, text)); }

    /** as sílabas que não saíram limpas: primeiro as erradas, depois as que passaram por pouco e as que não deu para medir */
    static List<Line> tones(ToneCheck.Result r) {
        List<Line> out = new ArrayList<>();
        for (Grade g : new Grade[]{Grade.BAD, Grade.ROUGH, Grade.NONE}) for (SylResult s : r.syls()) {
            if (s.grade() != g || !s.checked() && g != Grade.ROUGH || out.size() == MAX) continue;
            if (!s.checked()) { out.add(new Line(name(s), g, "é leve: curto e mais grave que " + name(r.syls().get(r.syls().indexOf(s) - 1)))); continue; }
            out.add(new Line(name(s), g, switch (g) {
                case BAD -> what(s) + ": " + order(s);
                case ROUGH -> "por pouco: " + order(s);
                default -> "não deu para medir: fale firme e mais devagar";
            }));
        }
        return out;
    }

    private static String name(SylResult s) { return Pinyin.mark(s.syl().base(), s.syl().tone()); }

    /** o que saiu, sem o "(como 4º tom)": o desenho já mostra */
    private static String what(SylResult s) {
        return switch (s.offHeight()) { case 1 -> "ficou alto demais"; case -1 -> "ficou baixo demais"; default -> s.why().replaceAll(" \\(.*\\)", ""); };
    }

    private static String order(SylResult s) {
        if (s.offHeight() != 0) return s.offHeight() > 0 ? "fale mais grave" : "fale mais agudo";
        // 2º e 3º tom numa sílaba corrida não têm tempo de subir ou descer: aparecem altos e retos
        boolean hurried = s.curve().length < HURRIED;
        return hurried && s.expected() == 3 ? "mais longo e fundo" : (hurried && s.expected() == 2 ? "segure mais e " : "") + ORDER[s.expected()];
    }

    /** o lembrete para a próxima tentativa, bem curto: "gōng: alto e reto · tái: suba"; "" = nada a lembrar */
    public static String reminder(ToneCheck.Result r) {
        List<SylResult> bad = new ArrayList<>(r.syls().stream().filter(s -> s.grade() == Grade.BAD).toList());
        // não cabem todas: ficam as duas que mais fugiram do molde
        if (bad.size() > 2) { bad.sort(Comparator.comparingDouble(SylResult::doubt).reversed()); bad = bad.subList(0, 2); bad.sort(Comparator.comparingInt(r.syls()::indexOf)); }
        StringBuilder b = new StringBuilder();
        for (SylResult s : bad) b.append(b.isEmpty() ? "" : " · ").append(name(s)).append(": ").append(s.offHeight() > 0 ? "mais grave" : s.offHeight() < 0 ? "mais agudo" : BRIEF[s.expected()]);
        return b.toString();
    }

    /** o pedaço da palavra que ele disse, com o pinyin: "箱 (xiāng)" */
    private static String part(Word w, String zh) {
        for (Word.Form f : w.forms) if (f.zh().startsWith(zh)) {
            StringBuilder b = new StringBuilder();
            for (Pinyin.Syl s : Pinyin.parse(f.py()).subList(0, zh.length())) b.append(Pinyin.mark(s.base(), s.tone()));
            return zh + " (" + b + ")";
        }
        return zh;
    }

    /** o que ele disse no lugar da resposta: "饼干 bǐnggān (biscoito)", "四十根 sìshí gēn (40)"; null = nada que o mod conheça */
    static String heard(Lexicon lex, Question q, String heard) {
        if (q.count > 0) {
            Quantity.Said s = q.quantity.find(heard);
            if (s != null) {
                String num = s.er() ? "二" : Counting.zhCount(s.n()), py = s.er() ? "er4" : Counting.pyCount(s.n());
                return num + s.mw().zh() + " " + Pinyin.pretty(py + " " + s.mw().py()) + " (" + s.n() + ")";
            }
            int best = 0;
            for (int n = 1; n <= 99; n++) if (heard.contains(Counting.zh(n)) && (best == 0 || Counting.zh(n).length() >= Counting.zh(best).length())) best = n;
            if (best > 0) return Counting.zh(best) + " " + Pinyin.pretty(Counting.py(best)) + " (" + best + ")";
        }
        Word word = null; Word.Form form = null;
        for (Word w : lex.all()) for (Word.Form f : w.forms) if (heard.contains(f.recJoined()) && (form == null || f.recJoined().length() > form.recJoined().length())) { word = w; form = f; }
        return word == null ? null : form.zh() + " " + Pinyin.pretty(form.py()) + " (" + word.name() + ")";
    }
}
