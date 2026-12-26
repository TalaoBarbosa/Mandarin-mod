package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.client.mixin.BossBarHudAccessor;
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
 * Onde e quando a folha da pergunta (veja Folha) aparece: no alto da tela, deslizando para dentro e para fora, sem ficar por
 * baixo das barras de chefe nem dos avisos do Minecraft. Aqui ficam também a fonte chinesa e as cores das outras telas.
 */
public final class Hud {
    private Hud() {}

    // cores de texto do Minecraft (§7 §a §e §c §6 §f), para as telas de fundo escuro
    static final int GRAY = 0xFFAAAAAA, GREEN = 0xFF55FF55, YELLOW = 0xFFFFFF55, RED = 0xFFFF5555, GOLD = 0xFFFFAA00, WHITE = 0xFFFFFFFF, DARK = 0xFF8A8A8A;

    /** fonte chinesa (recorte da LXGW WenKai GB, em assets/mandarimcraft/font), de 10, 16 e 20; o que ela não tem cai na do Minecraft */
    static final Identifier KAI = Identifier.of("mandarimcraft", "kai"), KAI_MID = Identifier.of("mandarimcraft", "kai_mid"), KAI_BIG = Identifier.of("mandarimcraft", "kai_big");

    static MutableText kai(String s, Identifier font) { return Text.literal(s).setStyle(Style.EMPTY.withFont(font)); }

    // ------------------------------------------------------------ entradas

    /** sem tela aberta: a folha grande */
    static void render(DrawContext ctx) {
        if (MinecraftClient.getInstance().options.hudHidden) return;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, 5000);   // à frente do F3 e da lista de jogadores: eles escondiam o texto e deixavam só o papel
        waiting(ctx);
        if (Desafio.panel() != null) place(ctx, Folha.full(ctx, Desafio.panel(), Folha.GAME, least(ctx, 0)), top(ctx), 0);
        ctx.getMatrices().pop();
    }

    /**
     * Por cima de uma tela aberta (inventário, baú…), à frente dos itens como uma dica: uma tira baixa, porque tirar um
     * item de um baú é o jeito mais comum de uma pergunta começar e a folha grande taparia os slots.
     */
    static void renderOnTop(DrawContext ctx) {
        if (MinecraftClient.getInstance().currentScreen instanceof TreinoScreen) return;   // tem a folha dela
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, 400);
        waiting(ctx);
        if (Desafio.panel() != null) place(ctx, Folha.strip(ctx, Desafio.panel(), room(ctx), least(ctx, 1)), 2, 1);
        ctx.getMatrices().pop();
    }

    /** pergunta esperando um momento calmo: uma linha discreta, para ele saber por que ainda não começou */
    private static void waiting(DrawContext ctx) {
        if (Desafio.waiting() == null) return;
        Folha.Sheet s = Folha.tag(ctx, Text.literal("Pergunta esperando: " + Desafio.waiting()));
        s.paint((ctx.getScaledWindowWidth() - s.w()) / 2, top(ctx) - 2);
    }

    /** a folha no lugar dela, ou a caminho: desliza ao entrar e ao sair */
    private static void place(DrawContext ctx, Folha.Sheet s, int top, int which) {
        if (!Desafio.panel().pt.isEmpty()) WIDEST[which] = Math.max(WIDEST[which], s.w());
        s.paint(left(ctx, s.w()), top - Math.round((1 - slide()) * (s.h() + top + 2)));
    }

    /** a maior largura que a folha (0) e a tira (1) já tiveram nesta pergunta: elas só crescem, para nada pular de lugar no meio dela */
    private static final int[] WIDEST = new int[2];
    private static int least(DrawContext ctx, int which) { enter(); return Math.min(WIDEST[which], ctx.getScaledWindowWidth() - 8); }

    /**
     * onde a folha começa: no alto da tela, ou logo abaixo das barras de chefe (dragão, Wither, invasão), que o
     * Minecraft desenha ali (a 1ª em y = 12, 19 de altura cada, até 1/3 da tela)
     */
    private static int top(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen != null) return 4;   // com uma tela aberta as barras ficam atrás dela
        int n = 0;
        try {
            int total = ((BossBarHudAccessor) mc.inGameHud.getBossBarHud()).mandarimcraft$bossBars().size();
            for (int j = 12; n < total; ) { n++; j += 19; if (j >= ctx.getScaledWindowHeight() / 3) break; }
        } catch (RuntimeException ignored) {}   // sem o acesso (outro mod mexeu nessa classe): fica no alto
        return n > 0 ? 19 * n + 3 : ctx.getScaledWindowHeight() < 260 ? 2 : 4;   // em janela baixa, mais longe da mira
    }

    /** o que um aviso do Minecraft ocupa no canto de cima, com uma folga */
    private static final int TOAST = 164, NARROW = 260;
    private static long placed = -1;
    private static boolean aside;
    /**
     * no meio da tela; mais para a esquerda se, quando a folha entrou, o canto tinha um aviso do Minecraft ("novas
     * receitas"), que aparece justo quando se pega um item novo e é desenhado por cima de tudo. Enquanto está na tela
     * ela não muda de lugar.
     */
    private static int left(DrawContext ctx, int w) {
        int x = (ctx.getScaledWindowWidth() - w) / 2;
        return aside ? Math.max(4, Math.min(x, ctx.getScaledWindowWidth() - TOAST - w)) : x;
    }

    /** a largura que a tira pode ter: com o aviso no canto, só até onde o aviso começa (numa janela estreita, um pouco por baixo dele) */
    private static int room(DrawContext ctx) {
        int w = ctx.getScaledWindowWidth() - 8;
        enter();
        return aside ? Math.min(w, Math.max(NARROW, w + 4 - TOAST)) : w;
    }

    /** uma pergunta entrou na tela? */
    private static void enter() {
        if (placed == Desafio.shownAt()) return;
        placed = Desafio.shownAt();
        WIDEST[0] = WIDEST[1] = 0;
        ToastManager tm = MinecraftClient.getInstance().getToastManager();
        aside = tm.getToast(RecipeToast.class, Toast.TYPE) != null || tm.getToast(AdvancementToast.class, Toast.TYPE) != null;
    }

    /** 0 = escondido acima da tela, 1 = no lugar: desliza ao entrar e ao sair */
    private static float slide() {
        long now = Desafio.now();
        return Math.min(ease((now - Desafio.shownAt()) / 180f), ease((Desafio.leavingAt() - now) / 180f));
    }

    static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    /** as frases quebradas na largura, até max linhas: a que não couber inteira fica de fora, com as que vêm depois. A cor de cada pedaço vem do texto */
    static List<OrderedText> wrap(TextRenderer tr, List<Text> lines, int width, int max) {
        List<OrderedText> out = new ArrayList<>();
        for (Text t : lines) {
            List<OrderedText> more = tr.wrapLines(t, width);
            if (!out.isEmpty() && out.size() + more.size() > max) break;
            out.addAll(more);
        }
        return out.size() > max ? out.subList(0, max) : out;
    }

    static void center(DrawContext ctx, TextRenderer tr, Text t, int x, int y, int color) { ctx.drawTextWithShadow(tr, t, x - tr.getWidth(t) / 2, y, color); }
}
