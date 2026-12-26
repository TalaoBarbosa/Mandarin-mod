package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.core.Advice;
import com.tales.mandarimcraft.core.Judge.Outcome;
import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.ToneCheck;
import net.minecraft.item.ItemStack;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * O que está na tela num momento da pergunta. Quem monta é o Desafio (ou o treino); quem desenha é a Folha, no tamanho
 * grande ou numa tira por cima de uma tela aberta. Falando, analisando e no resultado os campos são os mesmos, então nada
 * muda de lugar.
 */
final class Quadro {
    /** o carimbo do professor, no fim: 对 certo, 再 de novo, 错 errado; e a tinta em que o resultado é escrito */
    enum Seal {
        NONE("", Folha.INK), RIGHT("对", Folha.GOOD), AGAIN("再", Folha.ROUGH), WRONG("错", Folha.BAD);
        final String zh;
        final int ink;
        Seal(String zh, int ink) { this.zh = zh; this.ink = ink; }
    }

    Seal seal = Seal.NONE;
    /** quando este momento começou (veja Desafio.now): o carimbo bate e o bilhete sai de baixo da folha a partir daí */
    long since = Desafio.now();
    /** a linha de baixo: o que fazer agora, ou o que saiu (enquanto ele fala, ali aparece para onde a voz vai) */
    Text title = Text.empty();
    /** o aviso é de um problema (microfone, modelo de voz) */
    boolean trouble;
    ItemStack icon = ItemStack.EMPTY;
    /** o que se perde ao errar, embaixo do ícone: "em jogo" e 12; sem o nome, não aparece */
    String stakeLabel = "";
    int stake;
    /** o português; vazio = não há palavra, é só um aviso */
    String pt = "";
    /** a resposta, 汉字 e pinyin com números ("mu4tou5"); vazios = escondidos */
    String zh = "", py = "";
    /** o pinyin aparece sem as marcas de tom: lembrar delas é a pergunta */
    boolean toneless;
    /** o que está escrito na tira de papel que tapa a resposta; vazio = nada tapado */
    String cover = "";
    /** a menor largura do meio da folha: numa pergunta de cabeça ela não pode dizer de quantas sílabas é a resposta */
    int least;
    /** as sílabas, uma por coluna, com o molde de cada tom; vazio = uma linha só, sem molde */
    List<Pinyin.Syl> syls = List.of();
    private int[] tones = {};
    /** ouvindo agora */
    Listening live;
    /** a linha da última escuta, que fica parada no lugar quando ela acaba */
    LiveCurve.View drawn = LiveCurve.View.EMPTY;
    /** a fala julgada: a voz de cada sílaba e a cor dela */
    ToneCheck.Result result;
    /** no bilhete embaixo da folha: o que saiu errado e o que fazer, do mais grave para o menos */
    List<Text> lines = List.of();
    /** não veio nada do microfone: as gotas do volume continuam na folha, vazias, porque o bilhete fala delas */
    private boolean unheard;

    /** o microfone aparece? */
    boolean mic() { return live != null || unheard; }

    LiveCurve.View view() { return live != null ? live.view() : drawn; }

    /** a resposta escrita por extenso, com a linha única embaixo */
    void write(String zh, String py) { this.zh = zh; this.py = py; syls = List.of(); }

    /** a resposta em colunas, uma por sílaba, com os moldes dos tons. A linha única que ele tivesse desenhado não cabe nelas */
    void columns(String zh, String py) {
        write(zh, py); drawn = LiveCurve.View.EMPTY;
        syls = Pinyin.parse(py); tones = Pinyin.expected(zh, syls);
    }

    LiveCurve curve(int syllables) { return syls.isEmpty() ? LiveCurve.free(syllables) : LiveCurve.overMoulds(syls, tones); }

    /** o que saiu da escuta: a linha que ele desenhou e o que dizer, com a sílaba na cor dela */
    void heard(Listening.Done d, List<Advice.Line> advice) {
        drawn = d.drawn(); unheard = d.verdict().outcome() == Outcome.SILENT;
        lines = advice.stream().map(x -> (Text) (x.syl().isEmpty() ? Text.literal(x.text())
                : Text.empty().append(Text.literal(x.syl()).withColor(Folha.ink(x.grade()) & 0xFFFFFF)).append(" " + x.text()))).toList();
    }

    /**
     * o que ele disse, julgado: as colunas são as do que ele disse. Se foi um apelido da palavra, ou só o número, o bilhete
     * começa com a resposta inteira (zh, py), depois de what
     */
    void judged(Verdict v, String what, String zh, String py) {
        columns(v.said().zh(), v.said().py());
        toneless = false; cover = ""; result = v.tones();
        if (v.said().zh().equals(zh)) return;
        lines = new ArrayList<>(lines);
        lines.add(0, Text.literal(what + ": ").append(Hud.kai(zh, Hud.KAI)).append(" " + Pinyin.pretty(py)));
    }

    /** o tom do molde da coluna i */
    int mould(int i) { return Pinyin.shown(result == null ? tones[i] : result.syls().get(i).expected(), syls.get(i).tone()); }

    /** a tinta da sílaba i: preta até ser julgada */
    int ink(int i) { return result == null ? Folha.INK : Folha.ink(result.syls().get(i).grade()); }

    /** o pinyin por extenso ("sānshísān gēn mùtou"), com cada sílaba na cor do resultado */
    Text pinyin() {
        if (toneless) return Text.literal(Pinyin.noTones(py));
        if (result == null) return Text.literal(Pinyin.pretty(py));
        MutableText t = Text.empty();
        List<String> parts = Pinyin.pieces(py);
        for (int i = 0; i < parts.size(); i++) t.append(Text.literal(parts.get(i)).withColor(ink(i) & 0xFFFFFF));
        return t;
    }
}
