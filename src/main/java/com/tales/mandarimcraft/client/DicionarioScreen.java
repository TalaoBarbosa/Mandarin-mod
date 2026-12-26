package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.Vocab;
import com.tales.mandarimcraft.core.Lexicon;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.Rules;
import com.tales.mandarimcraft.core.Word;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * O dicionário (tecla H): todas as palavras do mod com o item, 汉字, pinyin e português, quais o jogador já aprendeu
 * neste mundo e quais já dominou. Clicar numa palavra toca a pronúncia; com o botão direito abre o treino dela.
 */
public final class DicionarioScreen extends Screen {
    private static final int CELL_MIN = 138, CELL_MAX = 160, CELL_H = 30, GAP = 4, TOP = 58, BACK = 0xA0100010;
    private static final List<String> FILTERS = List.of("todas", "aprendidas", "faltam", "mais erradas");

    private final Screen parent;
    private final Map<Word, ItemStack> icons = new HashMap<>();
    private TextFieldWidget search;
    private String filter = FILTERS.get(0), query = "";
    private List<Word> shown = List.of();
    private double scroll;
    private int cols, cellW, gridX, gridW, bottom;

    public DicionarioScreen(Screen parent) {
        super(Text.literal("词典 · Dicionário"));
        this.parent = parent;
    }

    @Override protected void init() {
        cols = Math.max(1, Math.min(4, (width - 24 + GAP) / (CELL_MIN + GAP)));
        cellW = Math.min(CELL_MAX, (width - 24 + GAP) / cols - GAP);
        gridW = cols * (cellW + GAP) - GAP;
        gridX = (width - gridW) / 2;
        bottom = height - 34;

        // a busca não começa selecionada: assim o texto de exemplo aparece, e H fecha o dicionário em vez de escrever "h"
        int fw = Math.min(110, gridW / 3);
        search = new TextFieldWidget(textRenderer, gridX, 32, gridW - fw - 6, 18, Text.literal("Procurar"));
        String example = "procurar: madeira, mutou, 木头…";
        search.setPlaceholder(Text.literal(textRenderer.getWidth(example) <= search.getWidth() - 10 ? example : "procurar…").formatted(Formatting.GRAY));
        search.setText(query);
        search.setChangedListener(s -> { query = s; scroll = 0; refresh(); });
        addDrawableChild(search);
        addDrawableChild(CyclingButtonWidget.<String>builder(Text::literal).values(FILTERS).initially(filter).omitKeyText()
                .build(gridX + gridW - fw, 31, fw, 20, Text.literal("Mostrar"), (b, v) -> { filter = v; scroll = 0; refresh(); }));

        int bw = Math.min(120, (gridW - 12) / 3), x = (width - 3 * bw - 12) / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("Treinar estas"), b -> { if (!shown.isEmpty()) TreinoScreen.open(client, this, shown, 0); }).dimensions(x, height - 26, bw, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Ajustes"), b -> client.setScreen(new AjustesScreen(parent))).dimensions(x + bw + 6, height - 26, bw, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Pronto"), b -> close()).dimensions(x + 2 * bw + 12, height - 26, bw, 20).build());
        refresh();
    }

    /** as palavras que passam no filtro e na busca */
    private void refresh() {
        List<Word> out = new ArrayList<>();
        for (Word w : Vocab.all()) {
            boolean ok = switch (FILTERS.indexOf(filter)) {
                case 1 -> Progresso.isLearned(w.key);
                case 2 -> !Progresso.isLearned(w.key);
                case 3 -> Progresso.fails(w.key) > 0;
                default -> true;
            };
            if (ok && Lexicon.matches(w, query)) out.add(w);
        }
        if (filter.equals(FILTERS.get(3))) out.sort(Comparator.comparingInt(w -> -Progresso.fails(w.key)));
        shown = out;
    }

    private int maxScroll() {
        int rows = (shown.size() + cols - 1) / cols;
        return Math.max(0, rows * (CELL_H + GAP) - GAP - (bottom - TOP));
    }

    /** o número da palavra embaixo do mouse; -1 = nenhuma */
    private int at(double mx, double my) {
        if (my < TOP || my >= bottom || mx < gridX) return -1;
        int col = (int) ((mx - gridX) / (cellW + GAP)), row = (int) ((my - TOP + scroll) / (CELL_H + GAP));
        if (col >= cols || (mx - gridX) - col * (cellW + GAP) >= cellW || (my - TOP + scroll) - row * (CELL_H + GAP) >= CELL_H) return -1;
        int i = row * cols + col;
        return i < shown.size() ? i : -1;
    }

    /** o chinês só aparece se não for a resposta da pergunta de agora e, nas que faltam, se ele deixa o nome aparecer nos itens (senão seria colar) */
    private static boolean reveal(Word w) { return !Desafio.secret(w) && (Progresso.isLearned(w.key) || ClientConfig.get().names); }

    @Override public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderBackground(ctx, mouseX, mouseY, delta);
        ctx.fill(gridX - 8, 3, gridX + gridW + 12, height - 2, BACK);   // sem isto as letras somem no céu claro
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        if (Desafio.waiting() == null) ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, Hud.WHITE);   // senão ali está o aviso dela
        String head = !Progresso.known() ? "Entre num mundo com o mod para ver o seu progresso."
                : Progresso.learnedCount() + " de " + Vocab.all().size() + " aprendidas · " + Progresso.masteredCount() + " dominadas ★" + (Progresso.active() ? "" : " · mod desligado neste mundo");
        if (textRenderer.getWidth(head) > gridW + 16) head = Progresso.learnedCount() + " de " + Vocab.all().size() + " aprendidas · " + Progresso.masteredCount() + " ★";
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(head), width / 2, 19, Hud.GRAY);

        int over = at(mouseX, mouseY);
        ctx.enableScissor(0, TOP, width, bottom);
        for (int i = 0; i < shown.size(); i++) {
            int x = gridX + (i % cols) * (cellW + GAP), y = TOP + (i / cols) * (CELL_H + GAP) - (int) scroll;
            if (y + CELL_H >= TOP && y <= bottom) cell(ctx, x, y, shown.get(i), i == over);
        }
        ctx.disableScissor();
        if (shown.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("Nenhuma palavra aqui."), width / 2, TOP + 20, Hud.GRAY);

        int max = maxScroll();
        if (max > 0) {   // barrinha de rolagem
            int x = gridX + gridW + 4, h = bottom - TOP, thumb = Math.max(12, h * h / (h + max)), y = TOP + (int) ((h - thumb) * scroll / max);
            ctx.fill(x, TOP, x + 3, bottom, 0x40FFFFFF);
            ctx.fill(x, y, x + 3, y + thumb, 0xC0FFFFFF);
        }
        if (over >= 0) ctx.drawTooltip(textRenderer, tooltip(shown.get(over)), mouseX, mouseY);
    }

    private void cell(DrawContext ctx, int x, int y, Word w, boolean over) {
        boolean learned = Progresso.isLearned(w.key), mastered = Progresso.isMastered(w.key);
        int border = over ? 0xFFFFFFFF : mastered ? 0xC0FFAA00 : learned ? 0x9055FF55 : 0x50FFFFFF;
        ctx.fill(x, y, x + cellW, y + CELL_H, over ? 0xE0202030 : 0xC0100010);
        ctx.drawBorder(x, y, cellW, CELL_H, border);
        ItemStack icon = icons.computeIfAbsent(w, Vocab::icon);
        if (!icon.isEmpty()) ctx.drawItem(icon, x + 5, y + 7);
        int tx = x + 26;
        if (reveal(w)) {
            Text zh = Hud.kai(w.zh, Hud.KAI);
            ctx.drawTextWithShadow(textRenderer, zh, tx, y + 4, learned ? Hud.WHITE : Hud.GRAY);
            int px = tx + textRenderer.getWidth(zh) + 5;
            if (px + textRenderer.getWidth(w.pretty()) <= x + cellW - 14) ctx.drawTextWithShadow(textRenderer, w.pretty(), px, y + 5, learned ? Hud.GOLD : Hud.GRAY);
        } else ctx.drawTextWithShadow(textRenderer, "？？", tx, y + 5, Hud.GRAY);
        ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(w.pt, cellW - 30), tx, y + 17, learned ? Hud.GRAY : Hud.DARK);
        String mark = mastered ? "★" : learned ? "✓" : "";
        ctx.drawTextWithShadow(textRenderer, mark, x + cellW - 4 - textRenderer.getWidth(mark), y + 4, mastered ? Hud.GOLD : Hud.GREEN);
    }

    private static List<Text> tooltip(Word w) {
        List<Text> t = new ArrayList<>();
        boolean learned = Progresso.isLearned(w.key), mastered = Progresso.isMastered(w.key);
        if (reveal(w)) {
            t.add(Text.empty().append(Hud.kai(w.zh, Hud.KAI).formatted(Formatting.GOLD)).append(Text.literal("  " + w.pretty()).formatted(Formatting.WHITE)));
            t.add(Text.literal(w.pt).formatted(Formatting.GRAY));
            Word.Form mw = w.mw.get(0);
            // o 一 muda de tom conforme o que vem depois: yí antes do 4º tom, yì antes dos outros
            String yi = Pinyin.parse(mw.py()).get(0).tone() == 4 ? "yi2 " : "yi4 ";
            t.add(Text.literal("contar: ").formatted(Formatting.GRAY).append(Hud.kai("一" + mw.zh() + w.zh, Hud.KAI).formatted(Formatting.GRAY))
                    .append(Text.literal("  " + Pinyin.pretty(yi + mw.py())).formatted(Formatting.GRAY)));
        } else {
            t.add(Text.literal(w.pt).formatted(Formatting.WHITE));
            t.add(Text.literal(Desafio.secret(w) ? "É a resposta da pergunta de agora!" : "Nome escondido: ligue \"Nome nos itens\" nos ajustes.").formatted(Formatting.GRAY));
        }
        if (Progresso.known()) {
            int stage = Progresso.stage(w.key), fails = Progresso.fails(w.key);
            t.add(Text.literal(!learned ? "ainda não aprendida" : mastered ? "★ dominada" : "aprendida · revisões: " + stage + " de " + Rules.MASTERED_STAGE)
                    .formatted(!learned ? Formatting.GRAY : mastered ? Formatting.GOLD : Formatting.GREEN));
            if (fails > 0) t.add(Text.literal("errou " + fails + (fails == 1 ? " vez" : " vezes")).formatted(Formatting.RED));
        }
        if (reveal(w)) t.add(Text.literal("clique: ouvir · botão direito: treinar").formatted(Formatting.DARK_GRAY, Formatting.ITALIC));
        return t;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int i = at(mouseX, mouseY);
        if (i < 0 || !reveal(shown.get(i)) || button > 1) return super.mouseClicked(mouseX, mouseY, button);
        if (button == 1) TreinoScreen.open(client, this, shown, i);
        else if (!Desafio.busy()) Som.word(shown.get(i).key);
        return true;
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - verticalAmount * (CELL_H + GAP)));
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (!search.isFocused() && MandarimClient.keyDict.matchesKey(key, scan)) { close(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
