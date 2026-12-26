package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.Vocab;
import com.tales.mandarimcraft.core.Advice;
import com.tales.mandarimcraft.core.Judge.Outcome;
import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.Question;
import com.tales.mandarimcraft.core.ToneArt;
import com.tales.mandarimcraft.core.Word;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * O treino: a mesma escuta da pergunta, com as caixas maiores e sem nada em jogo. Dá para ouvir a pronúncia, falar quantas
 * vezes quiser e ouvir a própria voz seguida da certa. Abre com o botão direito numa palavra do dicionário ou com
 * /hanyu treinar. Enquanto ele está aberto nenhuma pergunta começa.
 */
public final class TreinoScreen extends Screen {
    private static final int BTN = 92, GAP = 6;

    private final Screen parent;
    /** por onde "próxima" anda; vazia = treino livre: vale qualquer palavra do dicionário */
    private final List<Word> words;
    private int at;
    private Quadro q;
    private Listening listening;
    /** a última fala, para comparar com a pronúncia */
    private float[] mine;
    private ButtonWidget compare, speak;
    /** o espaço continua apertado: o jogo repete a tecla, e uma escuta nova apagaria o resultado */
    private boolean held;

    private TreinoScreen(Screen parent, List<Word> words, int at) {
        super(Text.literal("Treino"));
        this.parent = parent; this.words = words; this.at = at;
        q = blank();
        if (!words.isEmpty() && ClientConfig.get().hearFirst) Som.word(word().key);
    }

    /** abre o treino destas palavras, a partir da de número at; no meio de uma pergunta não abre (o microfone é um só) */
    static void open(MinecraftClient mc, Screen parent, List<Word> words, int at) {
        List<Word> open = words.stream().filter(w -> !Desafio.secret(w)).toList();   // a resposta da pergunta que está esperando não aparece aqui
        boolean hidden = open.isEmpty() && !words.isEmpty();
        if (!Desafio.busy() && !hidden) mc.setScreen(new TreinoScreen(parent, open, words.isEmpty() ? 0 : Math.max(0, open.indexOf(words.get(at)))));
        else if (mc.player != null) mc.player.sendMessage(Text.literal("Espere a pergunta terminar para treinar.").formatted(Formatting.GRAY), true);
    }

    /** as palavras na ordem de quem mais precisa: as mais erradas primeiro e, entre iguais, as que têm o tom em que ele mais falha */
    static List<Word> byNeed() {
        int worst = 0;
        for (int t = 1; t <= 4; t++) if (Progresso.tone(t) >= 0 && (worst == 0 || Progresso.tone(t) < Progresso.tone(worst))) worst = t;
        int tone = worst;
        List<Word> out = new ArrayList<>(Vocab.all());
        out.sort(Comparator.comparingInt((Word w) -> -Progresso.fails(w.key)).thenComparing(w -> Pinyin.parse(w.py).stream().noneMatch(s -> s.tone() == tone)));
        return out;
    }

    private Word word() { return words.isEmpty() ? null : words.get(at); }

    // ------------------------------------------------------------ andamento

    /** a tela antes de falar */
    private Quadro blank() {
        Quadro n = new Quadro();
        Word w = word();
        n.syls = List.of();
        if (w == null) n.pt = "Diga qualquer palavra do dicionário";
        else describe(n, w);
        n.status = Speech.ready() ? "Aperte espaço e fale" : Speech.status() + "…";
        return n;
    }

    private static void describe(Quadro n, Word w) {
        n.icon = Vocab.icon(w); n.zh = w.zh; n.py = Text.literal(w.pretty()); n.pt = w.pt;
        n.moulds(w.zh, w.py);
    }

    private void go(int step) {
        if (words.isEmpty()) return;
        stop();
        at = Math.floorMod(at + step, words.size());
        mine = null;
        q = blank();
        if (ClientConfig.get().hearFirst) Som.word(word().key);
    }

    private void hear() { stop(); if (q.zh.isEmpty()) return; Som.word((word() == null ? Vocab.lexicon().find(q.zh) : word()).key); }

    private void speak() {
        if (listening != null || !Speech.ready() || Desafio.busy()) return;
        Som.stop();
        Quadro n = blank();
        Question question = word() == null ? Question.any(Vocab.lexicon()) : Question.word(Vocab.lexicon(), word());
        listening = new Listening(question, () -> n.syls.isEmpty() ? LiveCurve.free(3) : LiveCurve.overMoulds(n.syls, n.tones), d -> done(question, d));
        n.live = listening;
        q = n;
    }

    private void done(Question question, Listening.Done d) {
        listening = null;
        Verdict v = d.verdict();
        Quadro n = blank();
        n.status = ""; n.drawn = d.drawn();
        if (d.mute()) { trouble("O microfone só mandou silêncio: ele está mudo, ou bloqueado para o Minecraft no sistema?"); return; }
        mine = d.audio();
        if (word() == null && v.word() != null) describe(n, v.word());
        if (v.syllablesOk()) {
            Progresso.judged(v.tones());
            n.result = v.tones(); n.py = Quadro.colored(v.word().py, n.result);
        }
        boolean other = v.outcome() == Outcome.SYLLABLES && word() != null;   // ouviu, e era outra palavra; o resto (não ouviu, só metade…) não é erro
        n.color = v.pass() ? Hud.GREEN : other ? Hud.RED : Hud.YELLOW;
        n.title = Text.literal(v.pass() ? "✓ Certo!" : v.syllablesOk() ? "Quase: a palavra é essa, o tom não" : other ? "Não foi essa" : "De novo:");
        n.advice(Advice.of(Vocab.lexicon(), question, v));
        q = n;
        if (v.pass()) Som.effect(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.2f, 0.5f);
    }

    private void trouble(String why) { stop(); q.color = Hud.RED; q.status = ""; q.lines = List.of(Text.literal(why)); }

    private void stop() {
        if (listening != null) { listening.close(); listening = null; q = blank(); }
        Som.stop();
    }

    @Override public void tick() {
        if (listening != null) {
            String why = listening.tick(client.isPaused());
            if (why != null) trouble(why);
        } else if (!q.status.isEmpty()) q.status = Speech.ready() ? "Aperte espaço e fale" : Speech.status() + "…";
        compare.active = mine != null && listening == null && !q.zh.isEmpty();
        speak.active = listening == null && Speech.ready();
    }

    // ------------------------------------------------------------ tela

    @Override protected void init() {
        int x = (width - 3 * BTN - 2 * GAP) / 2, y = height - 48;
        addDrawableChild(ButtonWidget.builder(Text.literal("♪ Ouvir"), b -> hear()).dimensions(x, y, BTN, 20).build());
        speak = addDrawableChild(ButtonWidget.builder(Text.literal("Falar (espaço)"), b -> speak()).dimensions(x + BTN + GAP, y, BTN, 20).build());
        compare = addDrawableChild(ButtonWidget.builder(Text.literal("Comparar"), b -> { if (mine != null) Som.compare(mine, (word() == null ? Vocab.lexicon().find(q.zh) : word()).key); })
                .dimensions(x + 2 * (BTN + GAP), y, BTN, 20).tooltip(Tooltip.of(Text.literal("Toca a sua voz e, logo depois, a pronúncia certa."))).build());
        y += 24;
        if (words.size() > 1) {
            addDrawableChild(ButtonWidget.builder(Text.literal("‹ Anterior"), b -> go(-1)).dimensions(x, y, BTN, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Próxima ›"), b -> go(1)).dimensions(x + BTN + GAP, y, BTN, 20).build());
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("Pronto"), b -> close()).dimensions(x + 2 * (BTN + GAP), y, BTN, 20).build());
        tick();
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int n = q.boxes(), room = Math.min(width - 24, 340), bh = height < 260 ? 48 : 64;
        int bw = n == 0 ? Math.min(room, 220) : Math.min(90, (room + 5) / n - 5), boxes = ToneArt.total(n, bw);
        int h = 12 + 26 + bh + 14 + 33, w = Math.max(room, boxes) + 16, x = (width - w) / 2, y = Math.max(20, (height - 56 - h) / 2 + 6), cx = width / 2;
        String count = words.size() > 1 ? " · " + (at + 1) + " de " + words.size() : "";
        Hud.center(ctx, textRenderer, Text.literal("Treino: nada em jogo" + count), cx, 6, Hud.GRAY);
        Hud.panel(ctx, x, y, w, h + 8, q.color, 0xD0100010);
        y += 6;
        Hud.center(ctx, textRenderer, q.title.getString().isEmpty() ? tones() : q.title, cx, y, q.color == Hud.GRAY ? Hud.DARK : q.color);
        y += 13;
        if (q.zh.isEmpty()) Hud.center(ctx, textRenderer, Text.literal(q.pt), cx, y + 5, Hud.WHITE);
        else {
            Text zh = Hud.kai(q.zh, Hud.KAI_BIG), pt = Text.literal(q.pt).formatted(Formatting.GRAY);
            int zw = textRenderer.getWidth(zh), pw = textRenderer.getWidth(q.py), all = 22 + zw + 6 + pw + 10 + textRenderer.getWidth(pt), tx = cx - Math.min(all, w - 12) / 2;
            ctx.drawItem(q.icon, tx, y + 1); tx += 22;
            ctx.drawTextWithShadow(textRenderer, zh, tx, y, Hud.WHITE); tx += zw + 6;
            ctx.drawTextWithShadow(textRenderer, q.py, tx, y + 5, Hud.GOLD); tx += pw + 10;
            ctx.drawTextWithShadow(textRenderer, pt, tx, y + 5, Hud.GRAY);
        }
        y += 25;
        Hud.tones(ctx, textRenderer, q, cx - boxes / 2, y, bw, bh, true);
        y += bh + 14;
        if (listening != null) Hud.status(ctx, textRenderer, q, cx - 91, y, 182);
        else if (!q.status.isEmpty()) Hud.center(ctx, textRenderer, Text.literal(q.status), cx, y + 4, Hud.WHITE);
        else for (OrderedText t : Hud.wrap(textRenderer, q.lines, w - 16, 3)) { ctx.drawTextWithShadow(textRenderer, t, cx - textRenderer.getWidth(t) / 2, y, Hud.WHITE); y += 11; }
        if (Desafio.waiting() != null) Hud.center(ctx, textRenderer, Text.literal("Uma pergunta espera você fechar o treino."), cx, height - 60, Hud.YELLOW);
    }

    /** "seus tons: 1º 92% · 2º 61% …", das últimas falas */
    static Text tones() {
        StringBuilder b = new StringBuilder();
        for (int t = 1; t <= 4; t++) if (Progresso.tone(t) >= 0) b.append(b.isEmpty() ? "Seus tons: " : " · ").append(t).append("º ").append(Progresso.tone(t)).append('%');
        return Text.literal(b.toString());
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> { if (!held) speak(); held = true; }   // antes dos botões: o último clicado fica selecionado e pegaria o espaço
            case GLFW.GLFW_KEY_RIGHT -> go(1);
            case GLFW.GLFW_KEY_LEFT -> go(-1);
            default -> { return super.keyPressed(key, scan, mods); }
        }
        return true;
    }

    @Override public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) held = false;
        return super.keyReleased(key, scan, mods);
    }

    @Override public void removed() { stop(); }
    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
