package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.client.mixin.BossBarHudAccessor;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.ToneArt;
import com.tales.mandarimcraft.core.ToneCheck;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.toast.AdvancementToast;
import net.minecraft.client.toast.RecipeToast;
import net.minecraft.client.toast.Toast;
import net.minecraft.client.toast.ToastManager;
import net.minecraft.text.MutableText;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Desenha o Quadro no jeito das dicas de item do Minecraft: fundo escuro translúcido com a borda roxa delas (verde,
 * amarela ou vermelha no resultado), o item grande à esquerda e o tempo numa barra de chefe. Falando, analisando e no
 * resultado tudo fica no mesmo lugar: a linha que a pessoa desenhou com a voz é a que ganha cor no fim.
 */
public final class Hud {
    private Hud() {}

    // cores de texto do Minecraft (§7 §a §e §c §6 §f §8)
    static final int GRAY = 0xFFAAAAAA, GREEN = 0xFF55FF55, YELLOW = 0xFFFFFF55, RED = 0xFFFF5555, GOLD = 0xFFFFAA00, WHITE = 0xFFFFFFFF, DARK = 0xFF8A8A8A, FAINT = 0xFF6A6A6A;

    /** o fundo das dicas de item, mais transparente; na faixa, por cima dos slots, quase opaco */
    private static final int BG = 0xB0100010, BG_STRIP = 0xF0100010;
    private static final int PAD = 6, ICON = 32, SIDE = PAD + ICON + 8, TEXT = 236, BAR = 182, TOP = 6;
    private static final String[] BAR_COLORS = {"blue", "yellow", "red"};
    private static final Identifier[] BAR_BG = new Identifier[BAR_COLORS.length], BAR_FG = new Identifier[BAR_COLORS.length];
    static {
        for (int i = 0; i < BAR_COLORS.length; i++) {
            BAR_BG[i] = Identifier.ofVanilla("boss_bar/" + BAR_COLORS[i] + "_background");
            BAR_FG[i] = Identifier.ofVanilla("boss_bar/" + BAR_COLORS[i] + "_progress");
        }
    }

    /** fonte chinesa (recorte da LXGW WenKai GB, em assets/mandarimcraft/font): normal e grande; o que ela não tem cai na do Minecraft */
    static final Identifier KAI = Identifier.of("mandarimcraft", "kai"), KAI_BIG = Identifier.of("mandarimcraft", "kai_big");

    static MutableText kai(String s, Identifier font) { return Text.literal(s).setStyle(Style.EMPTY.withFont(font)); }

    static int grade(ToneCheck.Grade g) { return switch (g) { case GOOD -> GREEN; case ROUGH -> YELLOW; case BAD -> RED; default -> GRAY; }; }

    // ------------------------------------------------------------ entradas

    /** sem tela aberta: o quadro grande */
    static void render(DrawContext ctx) {
        if (MinecraftClient.getInstance().options.hudHidden) return;
        waiting(ctx);
        if (Desafio.panel() != null) full(ctx, Desafio.panel());
    }

    /**
     * Por cima de uma tela aberta (inventário, baú…), à frente dos itens como uma dica: uma faixa baixa, porque tirar um
     * item de um baú é o jeito mais comum de uma pergunta começar e o quadro grande taparia os slots.
     */
    static void renderOnTop(DrawContext ctx) {
        if (MinecraftClient.getInstance().currentScreen instanceof TreinoScreen) return;   // tem o quadro dela
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, 400);
        waiting(ctx);
        if (Desafio.panel() != null) strip(ctx, Desafio.panel());
        ctx.getMatrices().pop();
    }

    /** pergunta esperando um momento calmo: uma linha discreta, para ele saber por que ainda não começou */
    private static void waiting(DrawContext ctx) {
        if (Desafio.waiting() == null) return;
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        Text s = Text.literal("Pergunta esperando: " + Desafio.waiting());
        int w = tr.getWidth(s) + 12, x = (ctx.getScaledWindowWidth() - w) / 2, y = top(ctx) - 4;
        panel(ctx, x, y, w, 15, GRAY, BG);
        ctx.drawTextWithShadow(tr, s, x + 6, y + 4, GRAY);
    }

    /**
     * onde o quadro começa: no alto da tela, ou logo abaixo das barras de chefe (dragão, Wither, invasão), que o
     * Minecraft desenha ali (a 1ª em y = 12, 19 de altura cada, até 1/3 da tela)
     */
    private static int top(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen != null) return TOP;   // com uma tela aberta as barras ficam atrás dela
        int n = 0;
        try {
            int total = ((BossBarHudAccessor) mc.inGameHud.getBossBarHud()).mandarimcraft$bossBars().size();
            for (int j = 12; n < total; ) { n++; j += 19; if (j >= ctx.getScaledWindowHeight() / 3) break; }
        } catch (RuntimeException ignored) {}   // sem o acesso (outro mod mexeu nessa classe): fica no alto
        return n == 0 ? TOP : 19 * n + 3;
    }

    /** o que um aviso do Minecraft ocupa no canto de cima, com uma folga */
    private static final int TOAST = 164;
    private static long placed = -1;
    private static boolean aside;
    /**
     * no meio da tela; mais para a esquerda se, quando o quadro entrou, o canto tinha um aviso do Minecraft ("novas
     * receitas"), que aparece justo quando se pega um item novo e é desenhado por cima de tudo. Enquanto está na tela o
     * quadro não muda de lugar.
     */
    private static int left(DrawContext ctx, int w) {
        int x = (ctx.getScaledWindowWidth() - w) / 2;
        return aside() ? Math.max(4, Math.min(x, ctx.getScaledWindowWidth() - TOAST - w)) : x;
    }

    /** a largura que ele pode ter: com o aviso no canto, só até onde o aviso começa (numa janela estreita, um pouco por baixo dele) */
    private static int room(DrawContext ctx) {
        int w = ctx.getScaledWindowWidth() - 8;
        return aside() ? Math.min(w, Math.max(SIDE + TEXT - 23, w + 4 - TOAST)) : w;
    }

    private static boolean aside() {
        if (placed == Desafio.shownAt()) return aside;
        placed = Desafio.shownAt();
        ToastManager tm = MinecraftClient.getInstance().getToastManager();
        return aside = tm.getToast(RecipeToast.class, Toast.TYPE) != null || tm.getToast(AdvancementToast.class, Toast.TYPE) != null;
    }

    /** 0 = escondido acima da tela, 1 = no lugar: desliza ao entrar e ao sair */
    private static float slide() {
        long now = Desafio.now();
        return Math.min(ease((now - Desafio.shownAt()) / 180f), ease((Desafio.leavingAt() - now) / 180f));
    }

    private static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    // ------------------------------------------------------------ o quadro grande

    private static void full(DrawContext ctx, Quadro q) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int w = Math.min(room(ctx), SIDE + TEXT + PAD), room = w - SIDE - PAD;
        // em tela baixa as caixas encolhem, para o quadro não chegar na mira; com barra de chefe por cima, vão sem o nome embaixo
        int top = top(ctx), below = q.lines.isEmpty() ? 0 : 1;
        boolean low = ctx.getScaledWindowHeight() < 260, names = !low || top == TOP;
        int bh = q.syls == null ? 0 : low ? 24 : 32, boxes = bh == 0 ? 0 : bh + (names ? 12 : 3);
        List<OrderedText> lines = wrap(tr, q.lines, room, 3);
        boolean word = !q.zh.isEmpty() || !q.pt.isEmpty();   // sem palavra é só um aviso
        int h = Math.max(PAD + ICON + PAD, PAD + 11 + (word ? 20 : 0) + boxes + Math.max(q.live != null || q.syls != null ? 22 : 0, lines.size() * 11 + below) + 4);
        int x = left(ctx, w), y = top - Math.round((1 - slide()) * (h + top + 2));
        panel(ctx, x, y, w, h, q.color, BG);
        icon(ctx, tr, q, x + PAD, y + PAD + 2, 2);
        if (!q.stakeLabel.isEmpty()) {
            boolean lost = q.color == RED;
            center(ctx, tr, Text.literal(q.stakeLabel), x + PAD + ICON / 2 + 1, y + PAD + ICON + 7, lost ? RED : GRAY);
            center(ctx, tr, Text.literal(q.stake > 0 ? String.valueOf(q.stake) : "nada"), x + PAD + ICON / 2 + 1, y + PAD + ICON + 17, lost ? RED : WHITE);
        }

        int tx = x + SIDE, ty = y + PAD;
        // "De novo! zhāng: alto e reto · …": no quadro estreito, sem o "De novo!"
        Text title = tr.getWidth(q.title) > room && !q.title.getSiblings().isEmpty() ? q.title.getSiblings().get(0) : q.title;
        ctx.drawTextWithShadow(tr, title, tx, ty, q.color);
        ty += 11;
        if (word) {
            if (!q.zh.isEmpty()) {
                int free = room - tr.getWidth(title) - 8;
                if (tr.getWidth(q.pt) <= free) ctx.drawTextWithShadow(tr, q.pt, tx + room - tr.getWidth(q.pt), ty - 11, WHITE);
                int pyW = tr.getWidth(q.py);
                Text zh = kai(q.zh, KAI_BIG);
                boolean big = tr.getWidth(zh) + 6 + pyW <= room;   // as quantidades mais compridas só cabem na fonte menor
                if (!big) zh = kai(q.zh, KAI);
                ctx.drawTextWithShadow(tr, zh, tx, ty + (big ? 0 : 4), WHITE);
                ctx.drawTextWithShadow(tr, q.py, tx + tr.getWidth(zh) + 6, ty + 5, GOLD);
            } else ctx.drawTextWithShadow(tr, q.pt, tx, ty + 4, WHITE);   // resposta escondida: a pergunta é o português
            ty += 20;
        }
        if (bh > 0) {
            int bw = ToneArt.width(q.boxes(), room);
            tones(ctx, tr, q, tx, ty, bw, bh, names);
            ty += boxes;
        }
        if (q.live != null || !q.status.isEmpty()) status(ctx, tr, q, tx, ty + 1, Math.min(BAR, room));
        else for (OrderedText t : lines) { ctx.drawTextWithShadow(tr, t, tx, ty + 1, WHITE); ty += 11; }
    }

    // ------------------------------------------------------------ a faixa

    private static void strip(DrawContext ctx, Quadro q) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int max = room(ctx);
        boolean word = !q.zh.isEmpty() || !q.pt.isEmpty(), busy = q.live != null || !q.status.isEmpty();
        // em cima o nome (ou a ordem, na segunda chance), embaixo a resposta
        String mark = q.color == GREEN ? "✓ " : q.color == RED ? "✗ " : "";
        Text head = !word ? q.title : busy && q.title.getSiblings().isEmpty() || !busy ? Text.literal(mark + q.pt) : q.title;
        Text zh = kai(q.zh, KAI);
        int answerW = q.zh.isEmpty() ? 0 : tr.getWidth(zh) + 5 + tr.getWidth(q.py), textW = Math.max(tr.getWidth(head), answerW);
        int n = q.syls == null ? -1 : q.boxes(), bw = n < 0 ? 0 : ToneArt.width(n, 150), fixed = 5 + 20 + textW + 8 + 5, need = busy ? 120 : 110;
        // a linha única (nas quantidades, que são compridas) encolhe para tudo caber numa linha só, ou ao menos na tela
        if (n == 0) bw = Math.max(24, Math.min(bw, max - fixed - 8 - (max - fixed - 8 - 40 >= need ? need : 0)));
        // as caixas das sílabas não encolhem: se não cabem ao lado do nome, descem para uma fileira só delas
        int row = n > 0 && fixed + ToneArt.total(n, bw) > max ? 27 : 0;
        int boxesW = n < 0 || row > 0 ? 0 : ToneArt.total(n, bw) + 8, used = fixed + boxesW, side = Math.min(busy ? 120 : 214, max - used);
        // o que não cabe ao lado vai para baixo
        List<OrderedText> lines = busy ? List.of() : wrap(tr, q.lines, Math.max(60, side), 9);
        boolean under = row > 0 || side < need || lines.size() > 3;
        if (under) { side = Math.min(max - 10, busy ? BAR : 300); lines = busy ? lines : wrap(tr, q.lines, side, 3); }
        int step = lines.size() > 2 ? 9 : 10;
        int linesW = 0;
        for (OrderedText t : lines) linesW = Math.max(linesW, tr.getWidth(t));
        int last = busy ? side : linesW, h = 30 + row + (!under ? 0 : busy ? 22 : lines.isEmpty() ? 0 : lines.size() * step + 3);
        int w = Math.min(max, !under ? used + last : Math.max(Math.max(used - 8, last + 10), row > 0 ? ToneArt.total(n, bw) + 10 : 0)), x = left(ctx, w), y = 2 - Math.round((1 - slide()) * (h + 4));
        panel(ctx, x, y, w, h, q.color, BG_STRIP);
        icon(ctx, tr, q, x + 5, y + (q.stake > 0 ? 3 : 7), 1);
        if (q.stake > 0) center(ctx, tr, Text.literal("-" + q.stake), x + 13, y + 20, q.color == RED ? RED : GRAY);   // o que se perde ao errar
        int tx = x + 25;
        ctx.drawTextWithShadow(tr, head, tx, y + (answerW > 0 ? 5 : 11), q.color == GRAY ? WHITE : q.color);
        if (answerW > 0) {
            ctx.drawTextWithShadow(tr, zh, tx, y + 15, WHITE);
            ctx.drawTextWithShadow(tr, q.py, tx + tr.getWidth(zh) + 5, y + 16, GOLD);
        }
        tx += textW + 8;
        if (n >= 0) { tones(ctx, tr, q, row > 0 ? x + 5 : tx, y + 3 + row, bw, 24, false); tx += boxesW; }
        int ty = under ? y + 31 + row : busy ? y + 5 : y + 1 + (30 - lines.size() * step) / 2;
        if (under) tx = x + 5;
        if (busy) status(ctx, tr, q, tx, ty, side);
        for (OrderedText t : lines) { ctx.drawTextWithShadow(tr, t, tx, ty, WHITE); ty += step; }
    }

    // ------------------------------------------------------------ peças

    /** as linhas quebradas na largura, até max delas; a cor de cada pedaço vem do texto */
    static List<OrderedText> wrap(TextRenderer tr, List<Text> lines, int width, int max) {
        List<OrderedText> out = new ArrayList<>();
        for (Text t : lines) out.addAll(tr.wrapLines(t, width));
        return out.size() > max ? out.subList(0, max) : out;
    }

    private static void icon(DrawContext ctx, TextRenderer tr, Quadro q, int x, int y, int scale) {
        if (q.icon.isEmpty()) return;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x, y, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        ctx.drawItem(q.icon, 0, 0);
        ctx.drawItemInSlot(tr, q.icon, 0, 0);   // o número da pilha, no "quantos você tem?" (com 1 não desenha nada)
        ctx.getMatrices().pop();
    }

    static void center(DrawContext ctx, TextRenderer tr, Text t, int x, int y, int color) { ctx.drawTextWithShadow(tr, t, x - tr.getWidth(t) / 2, y, color); }

    /** as caixinhas dos tons: o molde de cada sílaba e, por cima, a voz (azul enquanto fala, na cor do resultado depois) */
    static void tones(DrawContext ctx, TextRenderer tr, Quadro q, int x, int y, int w, int h, boolean labels) {
        int n = q.boxes();
        LiveCurve.View v = q.view();
        ToneArt.Box[] boxes = ToneArt.boxes(n, x, y, w, h);
        boolean speaking = q.live != null && q.live.phase() == Listening.Phase.SPEAKING;
        // cada fill sozinho é uma ida à placa de vídeo, e aqui são centenas: vão todos juntos
        ctx.draw(() -> {
            ToneArt.Ink g = ctx::fill;
            for (int i = 0; i < boxes.length; i++) {
                ToneArt.box(g, boxes[i], speaking && v.box() == i);
                if (q.result != null) {
                    ToneCheck.SylResult s = q.result.syls().get(i);
                    ToneArt.mould(g, boxes[i], q.mould(i), ToneCheck.pos(i, n));
                    ToneArt.voice(g, boxes[i], s.curve(), grade(s.grade()));
                    continue;
                }
                if (n > 0) ToneArt.mould(g, boxes[i], q.mould(i), ToneCheck.pos(i, n));
                if (ClientConfig.get().live && i < v.boxes().size()) ToneArt.live(g, boxes[i], v.boxes().get(i), speaking && v.box() == i ? v.tip() : null);
            }
        });
        // o tom neutro não tem molde: é só leve e curto
        if (q.result == null) for (int i = 0; i < n; i++) if (q.syls.get(i).tone() == 5 && i >= v.boxes().size() && w > 24) center(ctx, tr, Text.literal("leve"), boxes[i].x() + w / 2, y + h / 2 - 4, FAINT);
        // o 3º tom que foi tão fundo que a voz rachou está certo, mas não tem linha para mostrar
        if (q.result != null) for (int i = 0; i < n; i++) {
            ToneCheck.SylResult s = q.result.syls().get(i);
            if (s.checked() && s.ok() && s.curve().length == 0 && !s.unmeasured()) center(ctx, tr, Text.literal("rouco"), boxes[i].x() + w / 2, y + h / 2 - 4, grade(s.grade()));
        }
        if (!labels) return;
        if (n == 0) { ctx.drawTextWithShadow(tr, "a linha da sua voz", x + 1, y + h + 2, DARK); return; }
        for (int i = 0; i < n; i++) {
            ToneCheck.SylResult s = q.result == null ? null : q.result.syls().get(i);
            Pinyin.Syl syl = s == null ? q.syls.get(i) : s.syl();
            String name = Pinyin.mark(syl.base(), syl.tone()), said = Pinyin.mark(syl.base(), q.mould(i));
            // 3º antes de 3º: escreve-se huǒ e fala-se huó
            if (syl.tone() == 3 && q.mould(i) == 2 && tr.getWidth(name + "→" + said) <= w) name += "→" + said;
            center(ctx, tr, Text.literal(name + (s != null && s.unmeasured() ? " ?" : "")), boxes[i].x() + w / 2 + 1, y + h + 2, s == null ? GRAY : grade(s.grade()));
        }
    }

    /** "Fale agora", ou para onde a voz está indo; o tempo e o volume do microfone */
    static void status(DrawContext ctx, TextRenderer tr, Quadro q, int x, int y, int width) {
        if (q.live == null) { ctx.drawTextWithShadow(tr, q.status, x, y, GREEN); return; }
        Listening.Phase p = q.live.phase();
        boolean paused = MinecraftClient.getInstance().isPaused();
        LiveCurve.Dir dir = p == Listening.Phase.SPEAKING && ClientConfig.get().live ? q.view().dir() : LiveCurve.Dir.NONE;
        if (paused) ctx.drawTextWithShadow(tr, "Pausado: o tempo parou", x, y, GRAY);
        else if (dir != LiveCurve.Dir.NONE) {
            ctx.draw(() -> ToneArt.arrow(ctx::fill, x, y, dir, ToneArt.LIVE));
            ctx.drawTextWithShadow(tr, switch (dir) { case UP -> "subindo"; case DOWN -> "caindo"; default -> "reto"; }, x + ToneArt.ARROW + 4, y, ToneArt.LIVE);
        } else ctx.drawTextWithShadow(tr, switch (p) {
            case OPENING -> "Abrindo o microfone…";
            case WAITING -> "Fale agora";
            case SPEAKING -> "♪ Ouvindo…";
            case THINKING -> "Analisando…";
        }, x, y, p == Listening.Phase.WAITING ? WHITE : p == Listening.Phase.SPEAKING ? GREEN : GRAY);
        if (p != Listening.Phase.OPENING && !paused) {
            Text secs = Text.literal(q.live.seconds() + " s");
            ctx.drawTextWithShadow(tr, secs, x + width - tr.getWidth(secs), y, GRAY);
        }
        // o tempo: uma barra de chefe, azul → amarela → vermelha
        float left = q.live.left();
        int c = left > 0.4f ? 0 : left > 0.2f ? 1 : 2, fill = Math.round(width * left);
        ctx.drawGuiTexture(BAR_BG[c], BAR, 5, 0, 0, x, y + 11, width, 5);   // a textura tem 182 de largura: mais curta, corta a ponta
        if (fill > 0) ctx.drawGuiTexture(BAR_FG[c], BAR, 5, 0, 0, x, y + 11, fill, 5);
        ctx.fill(x, y + 18, x + width, y + 20, 0x40FFFFFF);
        ctx.fill(x, y + 18, x + Math.round(width * q.live.level()), y + 20, p == Listening.Phase.SPEAKING ? GREEN : GRAY);
    }

    /** fundo e borda como os das dicas de item; a borda pega a cor do momento (roxa = a das dicas, neutra) */
    static void panel(DrawContext ctx, int x, int y, int w, int h, int color, int bg) {
        int top, bottom;
        if (color == GREEN) { top = 0xC055FF55; bottom = 0x70207A20; }
        else if (color == YELLOW) { top = 0xC0FFFF55; bottom = 0x707A7A20; }
        else if (color == RED) { top = 0xC0FF5555; bottom = 0x707A2020; }
        else { top = 0x805000FF; bottom = 0x8028007F; }
        ctx.fill(x + 1, y, x + w - 1, y + h, bg);
        ctx.fill(x, y + 1, x + 1, y + h - 1, bg);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, bg);
        ctx.fillGradient(x + 1, y + 1, x + 2, y + h - 1, top, bottom);
        ctx.fillGradient(x + w - 2, y + 1, x + w - 1, y + h - 1, top, bottom);
        ctx.fill(x + 2, y + 1, x + w - 2, y + 2, top);
        ctx.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, bottom);
    }
}
