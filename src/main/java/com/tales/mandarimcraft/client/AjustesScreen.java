package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.MandarimCraft;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.Recording;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * Os ajustes (/hanyu ajustes, ou pelo dicionário): escolher o microfone vendo o volume e a linha da voz ao vivo, ligar e
 * pausar o mod neste mundo e mudar o que também dá para mudar por comando. Enquanto a tela está aberta nenhuma pergunta começa.
 */
public final class AjustesScreen extends Screen {
    private static final int W = 310, HALF = (W - 6) / 2, ROW = 22, TEST = 34, BACK = 0xA0100010;

    private final Screen parent;
    /** microfones que o Java enxerga; "" = o padrão do sistema. A lista chega depois: no Windows demora */
    private List<String> devices = new ArrayList<>(List.of(""));
    private boolean asked;
    private int top;

    // o teste do microfone: o som não vai para lugar nenhum, só para o volume e a linha
    private Mic mic;
    private String error;
    private int failing;
    private volatile Recording rec = new Recording();
    private volatile LiveCurve curve = LiveCurve.free(3);
    /** o volume desenhado: sobe na hora e desce devagar, para dar para ler */
    private float shown;

    public AjustesScreen(Screen parent) {
        super(Text.literal("Mandarim Craft: ajustes"));
        this.parent = parent;
        if (!ClientConfig.get().mic.isEmpty()) devices.add(ClientConfig.get().mic);
    }

    // ------------------------------------------------------------ microfone

    private void openMic() {
        closeMic();
        error = null;
        if (Desafio.busy()) return;   // a pergunta está usando
        mic = new Mic(ClientConfig.get().mic, x -> {
            Recording r = rec;
            if (r.silentMs() > 1500 || r.frames() > 700) { rec = r = new Recording(); curve = LiveCurve.free(3); }   // calou: a próxima fala começa outra linha
            r.add(x, x.length);
            curve.update(r);
        });
    }

    private void closeMic() { if (mic != null) mic.close(); mic = null; }

    private void askDevices() {
        asked = true;
        ClientConfig k = ClientConfig.get();
        Util.getIoWorkerExecutor().execute(() -> {
            List<String> found = new ArrayList<>(List.of(""));
            try { found.addAll(Mic.devices()); } catch (Throwable t) { MandarimCraft.LOG.warn("Não deu para listar os microfones", t); }
            if (!found.contains(k.mic)) found.add(k.mic);   // o escolhido está desligado agora: continua na lista
            client.execute(() -> { devices = found; if (client.currentScreen == this) clearAndInit(); });
        });
    }

    @Override public void tick() {
        if (still > 0 && --still == 0) flush();
        if (mic == null) openMic();
        else if (Desafio.busy()) closeMic();
        else {
            String e = mic.check(50);
            if (e != null && ++failing % 40 == 0) openMic();   // ele pode ter acabado de ligar o microfone: tenta de novo a cada 2 s
            if (e != null || !mic.opening()) error = e;        // enquanto abre, o aviso fica: senão pisca
        }
    }

    // ------------------------------------------------------------ botões

    @Override protected void init() {
        if (!asked) askDevices();
        ClientConfig k = ClientConfig.get();
        int x = (width - W) / 2, y = top = Math.max(32, (height - 7 * ROW - TEST - 4) / 2 + 12);
        addDrawableChild(CyclingButtonWidget.<String>builder(v -> Text.literal(v.isEmpty() ? "padrão do sistema" : textRenderer.trimToWidth(v, W - 80)))
                .values(devices).initially(devices.contains(k.mic) ? k.mic : "")
                .build(x, y, W, 20, Text.literal("Microfone"), (b, v) -> { k.mic = v; k.save(); openMic(); }));
        y += ROW + TEST;

        // o que é deste mundo vai para o servidor, pelos mesmos comandos do chat
        boolean here = Progresso.known();
        TreeSet<Integer> gaps = new TreeSet<>(List.of(10, 20, 30, 60, 120, 300));
        if (here) gaps.add(Progresso.world.gap());
        row(x, y, toggle("Neste mundo", "ligado", "desligado", power != null ? power : Progresso.active(), "Liga ou pausa as perguntas neste mundo. Ao ligar, errar palavra nova não tira o que você já carrega.", v -> { power = v; still = 10; }),
                CyclingButtonWidget.<Integer>builder(v -> Text.literal(v % 60 != 0 ? v + " s" : v / 60 + " min")).values(new ArrayList<>(gaps)).initially(gap != null ? gap : here ? Progresso.world.gap() : 30)
                        .tooltip(v -> Tooltip.of(Text.literal("O sossego entre uma pergunta e a outra.")))
                        .build(0, 0, HALF, 20, Text.literal("Entre perguntas"), (b, v) -> { gap = v; still = 10; }), here);
        y += ROW;
        row(x, y, cycle("Tons", List.of("rigido", "normal", "leve"), List.of("rígido", "normal", "leve"), k.tones, "Quanto a voz pode fugir do tom.", v -> k.tones = v),
                new SliderWidget(0, 0, HALF, 20, Text.empty(), (k.seconds - 3) / 17.0) {
                    { updateMessage(); }
                    private int seconds() { return 3 + (int) Math.round(value * 17); }
                    @Override protected void updateMessage() { setMessage(Text.literal("Tempo para falar: " + seconds() + " s")); }
                    @Override protected void applyValue() { k.seconds = seconds(); }
                }, true);
        y += ROW;
        row(x, y, cycle("Dica", List.of("auto", "pinyin", "hanzi", "nenhuma"), List.of("automática", "sempre pinyin", "só 汉字", "nenhuma"), k.hint, "Automática: palavra nova mostra tudo; a dica só some depois que você acerta.", v -> k.hint = v),
                cycle("Chances extras", List.of("0", "1", "2"), List.of("0", "1", "2"), String.valueOf(k.retries), "Quantas vezes dá para tentar de novo antes de valer.", v -> k.retries = Integer.parseInt(v)), true);
        y += ROW;
        row(x, y, toggle("Linha ao vivo", "sim", "não", k.live, "Desenha a sua voz enquanto você fala: subindo, reta ou caindo.", v -> k.live = v),
                toggle("Escutar antes", "sim", "não", k.hearFirst, "Palavra nova: toca a pronúncia antes de você falar.", v -> k.hearFirst = v), true);
        y += ROW;
        row(x, y, toggle("Nome nos itens", "sim", "não", k.names, "汉字 e pinyin na dica dos itens do inventário.", v -> k.names = v),
                toggle("Guardar gravações", "sim", "não", k.saveAudio, "Guarda o áudio de cada tentativa (as " + Gravacoes.KEEP + " últimas) na pasta do jogo, em " + Gravacoes.dir().getFileName() + ": dá para ouvir o que o mod ouviu e mandar junto com o log.", v -> k.saveAudio = v), true);
        y += ROW + 4;
        int third = (W - 12) / 3;
        addDrawableChild(ButtonWidget.builder(Text.literal("Treinar"), b -> TreinoScreen.open(client, this, TreinoScreen.byNeed(), 0)).dimensions(x, y, third, 20).tooltip(Tooltip.of(Text.literal("Sem perder nada. Começa pelas palavras em que você mais erra."))).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Dicionário"), b -> client.setScreen(new DicionarioScreen(parent))).dimensions(x + third + 6, y, third, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Pronto"), b -> close()).dimensions(x + 2 * (third + 6), y, third, 20).build());
    }

    private void row(int x, int y, ClickableWidget a, ClickableWidget b, boolean on) {
        a.setPosition(x, y); b.setPosition(x + HALF + 6, y);
        a.active = b.active = on;
        addDrawableChild(a); addDrawableChild(b);
    }

    private static ClickableWidget cycle(String name, List<String> values, List<String> labels, String now, String tip, Consumer<String> set) {
        return CyclingButtonWidget.<String>builder(v -> Text.literal(labels.get(values.indexOf(v)))).values(values).initially(now)
                .tooltip(v -> Tooltip.of(Text.literal(tip))).build(0, 0, HALF, 20, Text.literal(name), (b, v) -> set.accept(v));
    }

    private static ClickableWidget toggle(String name, String yes, String no, boolean now, String tip, Consumer<Boolean> set) {
        return cycle(name, List.of("1", "0"), List.of(yes, no), now ? "1" : "0", tip, v -> set.accept(v.equals("1")));
    }

    /** o que ele mudou deste mundo e o servidor ainda não sabe (null = nada) */
    private Boolean power;
    private Integer gap;
    private int still;

    /**
     * Manda só a última escolha, meio segundo depois de ele parar de mexer, ou ao fechar: cada volta da roda do mouse em cima
     * do botão era um comando, e um servidor derruba quem manda muitos seguidos.
     */
    private void flush() {
        if (power != null && power != Progresso.active()) send(power ? "continuar" : "pausar");
        if (gap != null) send("ritmo " + gap);
        power = null; gap = null; still = 0;
    }

    private void send(String command) { if (client.getNetworkHandler() != null) client.getNetworkHandler().sendChatCommand("mandarim " + command); }

    // ------------------------------------------------------------ desenho

    @Override public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderBackground(ctx, mouseX, mouseY, delta);
        ctx.fill((width - W) / 2 - 8, top - 28, (width + W) / 2 + 8, top + 7 * ROW + TEST + 8, BACK);
    }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        if (Desafio.waiting() == null) ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, top - 24, Hud.WHITE);   // senão ali pode estar o aviso dela
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("reconhecimento: " + Speech.status() + " · versão " + MandarimClient.version()), width / 2, top - 12, Hud.GRAY);

        int x = (width - W) / 2, y = top + ROW, bw = 128, left = W - bw - 8;
        float level = mic == null || error != null ? 0 : rec.level();
        shown = Math.max(level, shown - 0.02f);
        ctx.fill(x, y + 2, x + left, y + 6, 0x60FFFFFF);
        ctx.fill(x, y + 2, x + Math.round(left * shown), y + 6, shown > 0.12f ? Hud.GREEN : Hud.GRAY);
        String msg = Desafio.busy() ? "Uma pergunta está usando o microfone." : error != null ? error : mic == null || mic.opening() ? "Abrindo o microfone…"
                : rec.speaking() ? "Ouvindo você. Ao lado, a linha da sua voz." : "Fale algo: a barra tem que mexer.";
        for (OrderedText t : Hud.wrap(textRenderer, List.of(Text.literal(msg)), left, 2)) { ctx.drawTextWithShadow(textRenderer, t, x, y + 10, error != null ? Hud.RED : Hud.GRAY); y += 10; }
        Quadro q = new Quadro();
        q.syls = List.of(); q.drawn = curve.view();
        Hud.tones(ctx, textRenderer, q, x + W - bw, top + ROW, bw, TEST - 4, false);
    }

    @Override public void removed() { ClientConfig.get().save(); flush(); closeMic(); }
    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
