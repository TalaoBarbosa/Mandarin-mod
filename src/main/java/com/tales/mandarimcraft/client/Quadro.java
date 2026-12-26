package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.core.Advice;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.ToneCheck;
import net.minecraft.item.ItemStack;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

import java.util.List;
import java.util.stream.Collectors;

/**
 * O que está na tela num momento da pergunta. Quem monta é o Desafio (ou o treino); quem desenha é o Hud, no quadro
 * grande ou na faixa por cima de uma tela aberta. Falando, analisando e no resultado os campos são os mesmos, então nada
 * muda de lugar.
 */
final class Quadro {
    /** a borda e o título: Hud.GRAY neutro, GREEN acertou, YELLOW quase, RED errou */
    int color = Hud.GRAY;
    Text title = Text.empty();
    ItemStack icon = ItemStack.EMPTY;
    /** o que se perde ao errar, embaixo do ícone: "em jogo" e 12; sem o nome, não aparece */
    String stakeLabel = "";
    int stake;
    String pt = "";
    /** a resposta, 汉字 e pinyin; vazios = escondidos (aí o português fica no lugar grande) */
    String zh = "";
    Text py = Text.empty();
    /** as caixinhas dos tons: null = sem elas; vazio = uma linha só, sem molde; senão uma por sílaba */
    List<Pinyin.Syl> syls;
    int[] tones;
    /** ouvindo agora */
    Listening live;
    /** a linha da última escuta, que fica parada no lugar quando ela acaba */
    LiveCurve.View drawn = LiveCurve.View.EMPTY;
    /** a fala julgada: a voz de cada sílaba e a cor dela */
    ToneCheck.Result result;
    /** embaixo: o que saiu errado e o que fazer (enquanto ouve, ali ficam o tempo e o microfone) */
    List<Text> lines = List.of();
    /** embaixo, no lugar de "Fale agora", quando ainda não está ouvindo */
    String status = "";

    LiveCurve.View view() { return live != null ? live.view() : drawn; }

    /** quantas caixas de sílaba; 0 = a linha única */
    int boxes() { return result != null ? result.syls().size() : syls.size(); }

    void moulds(String zh, String py) { syls = Pinyin.parse(py); tones = Pinyin.expected(zh, syls); }
    /** o tom do molde da caixa i */
    int mould(int i) {
        ToneCheck.SylResult s = result == null ? null : result.syls().get(i);
        return s != null ? Pinyin.shown(s.expected(), s.syl().tone()) : Pinyin.shown(tones[i], syls.get(i).tone());
    }

    /** as linhas do resultado, com a sílaba na cor dela */
    void advice(List<Advice.Line> l) {
        lines = l.stream().map(x -> (Text) (x.syl().isEmpty() ? Text.literal(x.text())
                : Text.empty().append(Text.literal(x.syl()).withColor(Hud.grade(x.grade()) & 0xFFFFFF)).append(" " + x.text()))).toList();
    }

    /** o pinyin numerado com cada sílaba na cor do resultado; se ele disse a palavra de outro jeito, tudo da mesma cor */
    static Text colored(String py, ToneCheck.Result r) {
        String said = r == null ? "" : r.syls().stream().map(s -> s.syl().base()).collect(Collectors.joining(" "));
        if (!said.equals(Pinyin.toneless(py))) return Text.literal(Pinyin.pretty(py));
        MutableText t = Text.empty();
        List<String> parts = Pinyin.pieces(py);
        for (int i = 0; i < parts.size(); i++) t.append(Text.literal(parts.get(i)).withColor(Hud.grade(r.syls().get(i).grade()) & 0xFFFFFF));
        return t;
    }
}
