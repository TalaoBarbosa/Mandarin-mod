package com.tales.mandarimcraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.LiveCurve.Dir;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.ToneArt;
import com.tales.mandarimcraft.core.ToneCheck;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import java.util.Arrays;
import java.util.List;

/**
 * Desenha o Quadro como uma folha de caderno de caligrafia chinês (描红): cada sílaba é uma coluna com o 汉字, o pinyin e o
 * traço vermelho claro do tom, e a voz é a tinta que passa por cima dele. À direita fica o lugar do carimbo do professor:
 * esvazia com o tempo e, no fim, recebe 对 (certo), 再 (de novo) ou 错 (errado). O que corrigir vem num bilhete que sai de
 * baixo da folha, e numa pergunta de cabeça uma tira de papel tapa a resposta.
 *
 * Esperando, falando, analisando e no resultado nada muda de lugar.
 */
final class Folha {
    private Folha() {}

    /** as tintas: a preta, a aguada (o que importa menos) e as do resultado */
    static final int INK = 0xFF221B16, THIN = 0xFF6B563A, GOOD = 0xFF19692C, ROUGH = 0xFF865400, BAD = 0xFFA8221B;
    /** o papel atrás da sílaba que ele está dizendo, e a cor do papel dentro dos carimbos cheios */
    private static final int LIT = 0xFFFBF3DC, PALE = 0xFFF7ECCF;

    static int ink(ToneCheck.Grade g) { return switch (g) { case GOOD -> GOOD; case ROUGH -> ROUGH; case BAD -> BAD; default -> THIN; }; }

    // as figuras (assets/mandarimcraft/textures/gui/sprites/caderno)
    private static final Identifier PAPER = sprite("papel"), SLIP = sprite("tapa"), FULL = sprite("tempo"), SPENT = sprite("tempo_gasto"),
            SOLID_SEAL = sprite("carimbo"), OPEN_SEAL = sprite("carimbo_vazado"),
            MIC = sprite("microfone"), DROP = sprite("gota"), NO_DROP = sprite("gota_vazia"), BRUSH = sprite("pincel");

    private static Identifier sprite(String name) { return Identifier.of("mandarimcraft", "caderno/" + name); }

    /** o papel deixa ver um pouco do mundo atrás dele. Só um pouco: numa caverna ele escurece, e as tintas deixam de se ler */
    private static final float SEE_THROUGH = 0.94f, OVER_SLOTS = 0.97f;

    /** cell = a largura de uma coluna, staff = a altura da pauta */
    record Size(int cell, int staff) {}
    static final Size GAME = new Size(46, 24);

    /** a folha já medida, e como pintá-la a partir do canto de cima */
    record Sheet(int w, int h, Painter painter) {
        void paint(int x, int y) { painter.at(x, y); RenderSystem.disableBlend(); }   // como o jogo deixa, para o que vier desenhado depois
    }
    interface Painter { void at(int x, int y); }

    /** o item e o que está em jogo ficam numa margem, o carimbo e o microfone na outra */
    private static final int SIDE = 50, SEAL = 32, NARROWEST = 72;
    /** da borda de cima até a pauta, e da pauta até a borda de baixo */
    private static final int HEAD = 48, FOOT = 13;

    // ------------------------------------------------------------ a folha

    /** least = a largura que ela já teve nesta pergunta */
    static Sheet full(DrawContext ctx, Quadro q, Size s, int least) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        if (q.pt.isEmpty()) return notice(ctx, tr, q, 2);
        int[] cells = cells(tr, q, s.cell, Math.max(q.least, NARROWEST + 100));
        int text = Math.max(tr.getWidth(q.pt), q.syls.isEmpty() ? Math.max(tr.getWidth(Hud.kai(q.zh, Hud.KAI_BIG)), tr.getWidth(q.pinyin())) : 0) + 4;
        int middle = Math.max(Math.max(Math.max(NARROWEST, q.least), least - 2 * SIDE), Math.max(text, Arrays.stream(cells).sum())) + 1 & ~1;
        int w = middle + 2 * SIDE, h = HEAD + s.staff + FOOT;
        List<OrderedText> note = Hud.wrap(tr, q.lines, Math.min(290, ctx.getScaledWindowWidth() - 22), 3);
        return new Sheet(w, h + noteHeight(note), (x, y) -> {
            note(ctx, tr, q, note, x, y + h - 1, w, SEE_THROUGH);
            paper(ctx, PAPER, x, y, w, h, SEE_THROUGH);
            int cx = x + w / 2, staff = y + HEAD;

            // na margem esquerda, o item e o que está em jogo; na direita, o tempo, que vira o carimbo, e o microfone
            int lx = x + SIDE / 2 + 1, rx = x + w - SIDE / 2 - 1 - SEAL / 2;
            icon(ctx, tr, q, lx - 16, y + 7, 2);
            if (!q.stakeLabel.isEmpty()) {
                boolean lost = q.seal == Quadro.Seal.WRONG;
                center(ctx, tr, Text.literal(q.stakeLabel), lx, y + HEAD, lost ? BAD : THIN);
                center(ctx, tr, Text.literal(q.stake > 0 ? String.valueOf(q.stake) : "nada"), lx, y + HEAD + 10, lost ? BAD : INK);
            }
            corner(ctx, tr, q, rx, y + 7, SEAL);
            if (q.mic()) drops(ctx, q, rx + (SEAL - DROPS) / 2, y + HEAD + 1);

            center(ctx, tr, Text.literal(q.pt), cx, y + 5, THIN);
            int[] at = cells.length == 0 ? new int[]{cx - middle / 2, middle} : new int[]{cx - Arrays.stream(cells).sum() / 2, 0};
            int now = now(q);
            if (now >= 0) ctx.fill(at[0] + before(cells, now), y + 15, at[0] + before(cells, now + 1), staff + s.staff, LIT);
            tones(ctx, tr, q, ToneArt.boxes(cells, at[0], staff, at[1], s.staff));
            if (cells.length > 0) for (int i = 0, c = at[0]; i < cells.length; c += cells[i++]) {
                center(ctx, tr, Hud.kai(q.zh.substring(i, i + 1), Hud.KAI_BIG), c + cells[i] / 2, y + 15, INK);
                center(ctx, tr, Text.literal(label(tr, q, i, cells[i])), c + cells[i] / 2 + 1, y + 37, q.ink(i));
            } else {
                // de cabeça a resposta fica tapada; na quantidade "o número é com você" só o classificador fica de fora
                int left = cx - middle / 2, shown = q.zh.isEmpty() ? 0 : q.cover.isEmpty() ? middle : 46;
                if (!q.cover.isEmpty()) {
                    paper(ctx, SLIP, left, y + 16, middle - shown, 28, 1);
                    center(ctx, tr, Text.literal(q.cover), left + (middle - shown) / 2, y + 26, INK);
                }
                center(ctx, tr, Hud.kai(q.zh, Hud.KAI_BIG), left + middle - shown / 2, y + 15, INK);
                center(ctx, tr, q.pinyin(), left + middle - shown / 2 + 1, y + 37, INK);
            }
            Say say = say(q);
            say(ctx, tr, say, cx - say.width(tr) / 2, staff + s.staff + 2);
        });
    }

    /** sem palavra: só um aviso */
    private static Sheet notice(DrawContext ctx, TextRenderer tr, Quadro q, int scale) {
        int size = 16 * scale, side = 10 + size + 8;
        List<OrderedText> lines = Hud.wrap(tr, q.lines, Math.min(230, ctx.getScaledWindowWidth() - side - 24), 4);
        int text = 10 + 10 * lines.size() - 2, w = side + Math.max(tr.getWidth(q.title), widest(tr, lines)) + 12, h = Math.max(size, text) + 14;
        return new Sheet(w, h, (x, y) -> {
            paper(ctx, PAPER, x, y, w, h, scale > 1 ? SEE_THROUGH : OVER_SLOTS);
            icon(ctx, tr, q, x + 10, y + (h - size) / 2, scale);
            int ty = y + (h - text) / 2;
            ctx.drawText(tr, q.title, x + side, ty, q.trouble ? BAD : INK, false);
            for (OrderedText t : lines) ctx.drawText(tr, t, x + side, ty += 10, THIN, false);
        });
    }

    // ------------------------------------------------------------ a tira por cima de uma tela aberta

    private static final int STRIP = 30, SMALL_SEAL = 22, STAFF = 14;
    /** a pauta da tira: 102 de largura, e 18 por sílaba; se faltar espaço, 60 e 14, mas nunca menos que o pinyin */
    private static final int TONES = 102, CELL = 18, TIGHT = 60, TIGHT_CELL = 14;
    /** o lugar do que ele deve fazer ou do que saiu: cabe o mais comprido, para a tira não mudar de largura no meio da pergunta */
    private static final int SAY = 121;

    /**
     * a mesma folha numa tira baixa, que não tapa os slots. max = a largura que há (só passa dela se nem o 汉字, o pinyin e o que
     * ele deve fazer couberem); least = a que ela já teve nesta pergunta
     */
    static Sheet strip(DrawContext ctx, Quadro q, int max, int least) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        if (q.pt.isEmpty()) return notice(ctx, tr, q, 1);
        Text zh = Hud.kai(q.zh, Hud.KAI_MID);
        Say say = say(q);
        int n = q.syls.size(), rest = 26 + 5 + 5 + SMALL_SEAL + 5, room = max - rest;
        int hanzi = q.zh.isEmpty() ? 0 : tr.getWidth(zh) + 5, slip = q.cover.isEmpty() ? 0 : tr.getWidth(q.cover) + 17, pt = tr.getWidth(q.pt);
        // ao lado do 汉字 fica o que ele tem que fazer, e embaixo o português. Sem lugar para isso eles trocam, e o português
        // vai até por cima do papel que tapa a resposta: ele é a pergunta
        int need = Math.max(Math.max(TIGHT, TIGHT_CELL * n), tr.getWidth(q.pinyin())), most = room - need;
        boolean wide = slip + hanzi + SAY <= most;
        int text = wide ? Math.min(most, Math.max(slip + hanzi + SAY, pt + 6 + DROPS))
                : Math.max(Math.max(SAY, hanzi), Math.min(most, Math.max(SAY + 6 + DROPS, (slip > 0 ? 17 : 0) + hanzi + pt)));
        int area = Math.max(need, Math.min(Math.max(TONES, CELL * n), room - text));

        int[] cells = new int[n];
        Arrays.fill(cells, n == 0 ? 0 : Math.min(50, area / n));
        // muitas sílabas: o pinyin vai por extenso em cima da pauta, em vez de um por coluna
        boolean each = n > 0;
        for (int i = 0; i < n; i++) each &= tr.getWidth(label(tr, q, i, 0)) <= cells[i];
        boolean perCell = each;
        int staff = n == 0 ? area : Arrays.stream(cells).sum(), tones = perCell ? staff : Math.max(staff, tr.getWidth(q.pinyin()));
        int w = Math.max(least, rest + text + tones), tw = w - rest - tones;
        List<OrderedText> note = Hud.wrap(tr, q.lines, Math.min(290, max - 14), 4);   // mais estreito que o da folha grande: uma das linhas pode quebrar
        return new Sheet(w, STRIP + noteHeight(note), (x, y) -> {
            note(ctx, tr, q, note, x, y + STRIP - 1, w, OVER_SLOTS);
            paper(ctx, PAPER, x, y, w, STRIP, OVER_SLOTS);
            icon(ctx, tr, q, x + 5, y + 2, 1);
            if (!q.stakeLabel.isEmpty()) center(ctx, tr, Text.literal("-" + q.stake), x + 13, y + 21, q.seal == Quadro.Seal.WRONG ? BAD : THIN);   // o que se perde ao errar

            int tx = x + 26, end = tx + tw, at = tx;
            if (slip > 0) {
                String on = cut(tr, wide ? q.cover : q.pt, tw - hanzi - 17);
                paper(ctx, SLIP, tx, y + 3, tr.getWidth(on) + 12, 15, 1);
                ctx.drawText(tr, on, tx + 6, y + 7, INK, false);
                at += tr.getWidth(on) + 17;
            }
            ctx.drawText(tr, zh, at, y + 3, INK, false);
            at += hanzi;
            boolean mic = q.mic() && (wide || say.width(tr) + 6 + DROPS <= tw);
            if (mic) drops(ctx, q, end - DROPS, y + 19);
            say(ctx, tr, say, wide ? at : tx, wide ? y + 7 : y + 19);
            if (wide) ctx.drawText(tr, cut(tr, q.pt, tw - (mic ? DROPS + 6 : 0)), tx, y + 19, THIN, false);
            else if (slip == 0) ctx.drawText(tr, cut(tr, q.pt, end - at), at, y + 7, THIN, false);

            int sx = end + 5, left = sx + (tones - staff) / 2, now = now(q);
            if (now >= 0) ctx.fill(left + before(cells, now), y + 3, left + before(cells, now + 1), y + 27, LIT);
            tones(ctx, tr, q, ToneArt.boxes(cells, left, y + 13, staff, STAFF));
            if (perCell) for (int i = 0, c = left; i < n; c += cells[i++]) center(ctx, tr, Text.literal(label(tr, q, i, 0)), c + cells[i] / 2 + 1, y + 4, q.ink(i));
            else center(ctx, tr, q.pinyin(), sx + tones / 2 + 1, y + 4, INK);
            corner(ctx, tr, q, x + w - 5 - SMALL_SEAL, y + 4, SMALL_SEAL);
        });
    }

    /** o texto até onde cabe, com reticências; sem lugar nem para o começo dele, nada */
    private static String cut(TextRenderer tr, String s, int w) { return tr.getWidth(s) <= w ? s : w < 24 ? "" : tr.trimToWidth(s, w - 6).stripTrailing() + "…"; }

    // ------------------------------------------------------------ outras folhas

    /** uma etiqueta de papel com uma linha */
    static Sheet tag(DrawContext ctx, Text t) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int w = tr.getWidth(t) + 14;
        return new Sheet(w, 16, (x, y) -> { paper(ctx, PAPER, x, y, w, 16, SEE_THROUGH); ctx.drawText(tr, t, x + 7, y + 4, INK, false); });
    }

    /** só a pauta com a linha da voz, para o teste do microfone nos ajustes */
    static void voice(DrawContext ctx, LiveCurve.View v, int x, int y, int w, int h) {
        paper(ctx, PAPER, x, y, w, h, OVER_SLOTS);
        ToneArt.Box[] boxes = ToneArt.boxes(new int[0], x + 4, y + 4, w - 8, h - 8);
        ctx.draw(() -> { ToneArt.staff(ctx::fill, boxes); if (!v.boxes().isEmpty()) ToneArt.live(ctx::fill, boxes[0], v.boxes().get(0), INK); });
    }

    // ------------------------------------------------------------ peças

    /** as larguras das colunas: iguais quando cabem; senão conforme o pinyin de cada uma, enchendo o espaço */
    private static int[] cells(TextRenderer tr, Quadro q, int each, int room) {
        int n = q.syls.size();
        int[] w = new int[n];
        Arrays.fill(w, each);
        if (n * each <= room) return w;
        for (int i = 0; i < n; i++) w[i] = Math.max(22, tr.getWidth(label(tr, q, i, 0)) + 4);
        int more = Math.max(0, room - Arrays.stream(w).sum()) / n;
        for (int i = 0; i < n; i++) w[i] += more;
        return w;
    }

    private static int before(int[] cells, int i) { return Arrays.stream(cells, 0, i).sum(); }

    /** o pinyin da coluna. O 3º tom antes de outro 3º se escreve huǒ e se fala huó: se cabe, os dois. "?" = não deu para medir */
    private static String label(TextRenderer tr, Quadro q, int i, int room) {
        Pinyin.Syl s = q.syls.get(i);
        String name = Pinyin.mark(s.base(), s.tone());
        if (s.tone() == 3 && q.mould(i) == 2) { String both = name + "→" + Pinyin.mark(s.base(), 2); if (tr.getWidth(both) <= room) return both; }
        return q.result != null && q.result.syls().get(i).unmeasured() ? name + " ?" : name;
    }

    /** a sílaba que ele está dizendo; -1 = não está falando, ou as sílabas não aparecem */
    private static int now(Quadro q) {
        return !q.syls.isEmpty() && q.live != null && q.live.phase() == Listening.Phase.SPEAKING && ClientConfig.get().live ? q.view().box() : -1;
    }

    /** a pauta, o traço claro de cada tom e, por cima, a voz: preta enquanto fala, na cor do resultado depois */
    private static void tones(DrawContext ctx, TextRenderer tr, Quadro q, ToneArt.Box[] boxes) {
        int n = q.syls.size();
        LiveCurve.View v = ClientConfig.get().live ? q.view() : LiveCurve.View.EMPTY;
        // cada fill sozinho é uma ida à placa de vídeo, e aqui são centenas: vão todos juntos
        ctx.draw(() -> {
            ToneArt.staff(ctx::fill, boxes);
            for (int i = 0; i < n; i++) ToneArt.guide(ctx::fill, boxes[i], q.mould(i), ToneCheck.pos(i, n));
            if (q.result != null) for (int i = 0; i < n; i++) {
                ToneCheck.SylResult s = q.result.syls().get(i);
                ToneArt.voice(ctx::fill, boxes[i], s.curve(), ink(s.grade()), switch (s.grade()) { case ROUGH -> ToneArt.ROUGH; case BAD -> ToneArt.BAD; default -> ToneArt.SOLID; });
            } else for (int i = 0; i < Math.min(boxes.length, v.boxes().size()); i++) ToneArt.live(ctx::fill, boxes[i], v.boxes().get(i), INK);
        });
        for (int i = 0; i < n; i++) {
            ToneCheck.SylResult s = q.result == null ? null : q.result.syls().get(i);
            // o tom neutro não tem molde: é só leve e curto. E o 3º tom que foi tão fundo que a voz rachou está certo, mas não tem linha para mostrar
            String word = s == null ? q.syls.get(i).tone() == 5 && i >= v.boxes().size() ? "leve" : "" : s.checked() && s.ok() && s.curve().length == 0 && !s.unmeasured() ? "rouco" : "";
            if (!word.isEmpty() && tr.getWidth(word) < boxes[i].w()) center(ctx, tr, Text.literal(word), boxes[i].x() + boxes[i].w() / 2 + 1, boxes[i].y() + (boxes[i].h() < 20 ? 3 : boxes[i].h() / 2 + 2), s == null ? THIN : ink(s.grade()));
        }
        // o pincel, na ponta da linha; na tira não cabe
        if (q.live == null || q.live.phase() != Listening.Phase.SPEAKING || v.tip() == null || v.box() >= boxes.length || boxes[0].h() < 20) return;
        int[] tip = ToneArt.tip(boxes[v.box()], v.tip());
        RenderSystem.enableBlend();
        ctx.drawGuiTexture(BRUSH, tip[0], tip[1] - 11, 13, 12);
    }

    /** a linha do momento: um texto, com uma seta antes se a voz está indo para algum lado */
    private record Say(Text text, Dir dir, int ink) {
        int width(TextRenderer tr) { return tr.getWidth(text) + (dir == Dir.NONE ? 0 : ToneArt.ARROW + 3); }
    }

    private static Say say(Quadro q) {
        if (q.live == null) return new Say(q.title, Dir.NONE, q.trouble ? BAD : q.seal.ink);
        if (MinecraftClient.getInstance().isPaused()) return new Say(Text.literal("Pausado: o tempo parou"), Dir.NONE, THIN);
        Dir dir = ClientConfig.get().live ? q.view().dir() : Dir.NONE;
        return switch (q.live.phase()) {
            case OPENING -> new Say(Text.literal("Abrindo o microfone…"), Dir.NONE, THIN);
            case WAITING -> new Say(q.title, Dir.NONE, INK);
            case SPEAKING -> new Say(Text.literal(switch (dir) { case UP -> "subindo"; case DOWN -> "caindo"; case FLAT -> "reto"; case NONE -> "Ouvindo…"; }), dir, INK);
            case THINKING -> new Say(Text.literal("Analisando…"), Dir.NONE, THIN);
        };
    }

    private static void say(DrawContext ctx, TextRenderer tr, Say s, int x, int y) {
        if (s.dir != Dir.NONE) ctx.draw(() -> ToneArt.arrow(ctx::fill, x, y, s.dir, s.ink));
        ctx.drawText(tr, s.text, x + s.width(tr) - tr.getWidth(s.text), y, s.ink, false);
    }

    /** o lugar do carimbo: enquanto corre, o tempo esvazia o modelo dele; no fim, o carimbo bate ali */
    private static void corner(DrawContext ctx, TextRenderer tr, Quadro q, int x, int y, int size) {
        RenderSystem.enableBlend();
        if (q.seal != Quadro.Seal.NONE) { stamp(ctx, tr, q, x, y, size); return; }
        boolean running = q.live != null && q.live.phase() != Listening.Phase.OPENING;
        int left = 2 + Math.round((size - 4) * (running ? q.live.left() : 1));
        ctx.drawGuiTexture(SPENT, x, y, size, size);
        ctx.enableScissor(x, y + size - left, x + size, y + size);
        ctx.drawGuiTexture(FULL, x, y, size, size);
        ctx.disableScissor();
        if (!running) return;
        String secs = String.valueOf(q.live.seconds());
        int k = tr.getWidth(secs) * 2 <= size ? 2 : 1;
        scaled(ctx, x + (size - k * (tr.getWidth(secs) - 1)) / 2, y + (size - 7 * k) / 2, k, () -> ctx.drawText(tr, secs, 0, 0, q.live.seconds() > 3 ? INK : BAD, false));
    }

    /** quanto o carimbo leva para bater */
    private static final float STAMP = 140;

    private static void stamp(DrawContext ctx, TextRenderer tr, Quadro q, int x, int y, int size) {
        float t = Math.max(0, Math.min(1, (Desafio.now() - q.since) / STAMP)), k = 1 + 0.6f * (1 - t) * (1 - t);
        Text zh = Hud.kai(q.seal.zh, size == SEAL ? Hud.KAI_BIG : Hud.KAI_MID);
        int half = size == SEAL ? 9 : 7, ink = q.seal.ink;
        boolean open = q.seal == Quadro.Seal.AGAIN;
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(x + size / 2f, y + size / 2f, 0);
        m.scale(k, k, 1);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-4));   // carimbado à mão: um pouco torto
        ctx.setShaderColor((ink >> 16 & 255) / 255f, (ink >> 8 & 255) / 255f, (ink & 255) / 255f, 0.2f + 0.8f * t);   // a figura é branca: a tinta é a do resultado
        ctx.drawGuiTexture(open ? OPEN_SEAL : SOLID_SEAL, -size / 2, -size / 2, size, size);
        ctx.setShaderColor(1, 1, 1, 1);
        ctx.drawText(tr, zh, -tr.getWidth(zh) / 2, -half, open ? ink : PALE, false);
        m.pop();
    }

    /** a largura do microfone com as gotas */
    private static final int DROPS = 35;

    /** o microfone, e o volume dele em quatro gotas que se enchem de tinta */
    private static void drops(DrawContext ctx, Quadro q, int x, int y) {
        float level = q.live == null ? 0 : q.live.level() * 4;
        RenderSystem.enableBlend();
        ctx.drawGuiTexture(MIC, x, y, 7, 7);
        for (int i = 0; i < 4; i++) ctx.drawGuiTexture(level > i + 0.1f ? DROP : NO_DROP, x + 9 + 7 * i, y, 5, 7);
    }

    private static int noteHeight(List<OrderedText> lines) { return lines.isEmpty() ? 0 : 10 * lines.size() + 4; }

    /** o bilhete do professor: sai de baixo da folha (que vai de x a x + w e acaba em edge) */
    private static void note(DrawContext ctx, TextRenderer tr, Quadro q, List<OrderedText> lines, int x, int edge, int w, float alpha) {
        if (lines.isEmpty()) return;
        int nw = widest(tr, lines) + 14, nh = noteHeight(lines) + 1, win = ctx.getScaledWindowWidth();
        int nx = Math.max(4, Math.min(win - 4 - nw, x + (w - nw) / 2)), up = Math.round(nh * (1 - Hud.ease((Desafio.now() - q.since) / 200f)));
        // o papel deixa ver através: a parte que fica debaixo da folha não é pintada, senão a folha escureceria ali
        int[][] seen = {{x + 1, edge, x + w - 1, edge + nh}, {nx, edge - 7, x + 1, edge + nh}, {x + w - 1, edge - 7, nx + nw, edge + nh}};
        for (int[] r : seen) {
            if (r[0] >= r[2]) continue;
            ctx.enableScissor(r[0], r[1], r[2], r[3]);
            paper(ctx, PAPER, nx, edge - 7 - up, nw, nh + 7, alpha);
            ctx.disableScissor();
        }
        ctx.fill(Math.max(x + 2, nx + 2), edge + 1, Math.min(x + w, nx + nw) - 2, edge + 2, 0x40402A10);   // a sombra da folha em cima dele
        ctx.enableScissor(nx, edge + 1, nx + nw, edge + nh);
        for (int i = 0; i < lines.size(); i++) ctx.drawText(tr, lines.get(i), nx + 7, edge + 4 + 10 * i - up, INK, false);
        ctx.disableScissor();
    }

    private static void paper(DrawContext ctx, Identifier what, int x, int y, int w, int h, float alpha) {
        RenderSystem.enableBlend();
        ctx.setShaderColor(1, 1, 1, alpha);
        ctx.drawGuiTexture(what, x, y, w, h);
        ctx.setShaderColor(1, 1, 1, 1);
    }

    private static void icon(DrawContext ctx, TextRenderer tr, Quadro q, int x, int y, int scale) {
        if (q.icon.isEmpty()) return;
        scaled(ctx, x, y, scale, () -> ctx.drawItem(q.icon, 0, 0));
        if (q.icon.getCount() < 2) return;
        // o tamanho da pilha, no "quantos você tem?": no canto do ícone, como no inventário, e com contorno para se ler no papel claro.
        // No ícone grande, um pouco para fora dele, senão tapa o bloco
        OrderedText n = Text.literal(String.valueOf(q.icon.getCount())).asOrderedText();
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(x + 3 * (scale - 1), y + 3 * (scale - 1), 200 * scale);
        m.scale(scale, scale, 1);
        tr.drawWithOutline(n, 17 - tr.getWidth(n), 9, 0xFFFFFFFF, 0xFF2A2018, m.peek().getPositionMatrix(), ctx.getVertexConsumers(), LightmapTextureManager.MAX_LIGHT_COORDINATE);
        m.pop();
        ctx.draw();
    }

    private static void scaled(DrawContext ctx, int x, int y, int k, Runnable draw) {
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x, y, 0);
        ctx.getMatrices().scale(k, k, k);   // na profundidade também: senão a luz nos blocos muda
        draw.run();
        ctx.getMatrices().pop();
    }

    private static void center(DrawContext ctx, TextRenderer tr, Text t, int x, int y, int ink) { ctx.drawText(tr, t, x - tr.getWidth(t) / 2, y, ink, false); }

    private static int widest(TextRenderer tr, List<OrderedText> lines) { return lines.stream().mapToInt(tr::getWidth).max().orElse(0); }
}
