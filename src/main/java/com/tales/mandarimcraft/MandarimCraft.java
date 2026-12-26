package com.tales.mandarimcraft;

import com.tales.mandarimcraft.core.Counting;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.Player;
import com.tales.mandarimcraft.core.Rules;
import com.tales.mandarimcraft.core.Word;
import com.tales.mandarimcraft.net.Payloads;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lado do servidor (também roda no mundo de um jogador só): olha o inventário, manda a pergunta para o cliente ouvir e
 * aplica o resultado. O que perguntar e quanto custa errar está em Rules.
 */
public class MandarimCraft implements ModInitializer {
    public static final String MOD_ID = "mandarimcraft";
    public static final Logger LOG = LoggerFactory.getLogger("Mandarim Craft");

    /** de quantos em quantos ticks olha o inventário */
    private static final int EVERY = 5;
    /**
     * sem sinal do cliente por este tempo de servidor (20 s), a pergunta é cancelada sem castigo. Em ticks, não em
     * relógio: com o jogo de um jogador só pausado o servidor para, e o tempo não corre.
     */
    private static final int ALIVE_TIMEOUT_TICKS = 400;

    static WorldData data;
    private static final Map<UUID, Active> ACTIVE = new HashMap<>();
    /** quem está no criativo ou no espectador: ao voltar, o que tem na mão não se perde */
    private static final Set<UUID> CREATIVE = new HashSet<>();
    private static int nextId;

    /** a pergunta em aberto de um jogador */
    private static final class Active {
        final int id = ++nextId;
        Rules.Ask ask;
        /** já está na tela: a partir daí a pilha perguntada não muda mais */
        boolean open;
        int silentTicks;
        Active(Rules.Ask ask) { this.ask = ask; }
    }

    @Override
    public void onInitialize() {
        Vocab.lexicon();
        PayloadTypeRegistry.playS2C().register(Payloads.Challenge.ID, Payloads.Challenge.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Cancel.ID, Payloads.Cancel.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Progress.ID, Payloads.Progress.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Answer.ID, Payloads.Answer.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Alive.ID, Payloads.Alive.CODEC);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            data = new WorldData(server.getSavePath(WorldSavePath.ROOT).resolve("mandarimcraft.json"), FabricLoader.getInstance().getConfigDir().resolve("mandarimcraft-palavras.json"));
            ACTIVE.clear(); CREATIVE.clear();
            Vocab.clearCache();
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, rm, ok) -> Vocab.clearCache());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> { if (data != null) data.save(); ACTIVE.clear(); });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> { if (data != null) onJoin(handler.getPlayer()); });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> { ACTIVE.remove(handler.getPlayer().getUuid()); CREATIVE.remove(handler.getPlayer().getUuid()); });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (data != null && server.getTicks() % EVERY == 0) for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) tick(p);
        });
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Answer.ID, (payload, context) -> onAnswer(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Alive.ID, (payload, context) -> {
            Active a = ACTIVE.get(context.player().getUuid());
            if (a != null && a.id == payload.id()) { a.silentTicks = 0; a.open |= payload.open(); }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> MandarimCommand.register(dispatcher));
        LOG.info("Mandarim Craft pronto");
    }

    // ---------------------------------------------------------------- texto do chat

    static MutableText prefix() { return Text.literal("[Mandarim Craft] ").formatted(Formatting.GOLD); }

    /** um botão no chat: clicar roda o comando */
    static MutableText button(String label, String command, String tip) {
        return Text.literal("[" + label + "]").styled(s -> s.withColor(Formatting.YELLOW).withUnderline(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(tip + "\n" + command))));
    }

    private static MutableText gray(String s) { return Text.literal(s).formatted(Formatting.GRAY); }

    private static void onJoin(ServerPlayerEntity p) {
        if (!ServerPlayNetworking.canSend(p, Payloads.Challenge.ID)) return;   // um amigo sem o mod: não há o que ligar
        Player pd = data.get(p.getUuid());
        data.remember(p.getUuid());
        if (data.recovered != null) p.sendMessage(prefix().append(Text.literal(data.recovered
                ? "O arquivo de progresso deste mundo estava estragado: recuperei a gravação anterior."
                : "O arquivo de progresso deste mundo estava estragado e não deu para recuperar (guardei uma cópia, mandarimcraft.json.com-erro, na pasta do mundo).").formatted(Formatting.YELLOW)), false);
        if (!pd.started) {
            p.sendMessage(prefix().append(Text.literal("Quando um item novo entra no inventário, diga o nome dele em chinês, com os tons certos. Errou: perde o item. ").formatted(Formatting.WHITE))
                    .append(button("Ligar neste mundo", "/mandarim comecar", "Errar palavra nova não tira o que você já carrega.")).append(" ")
                    .append(button("Testar o microfone", "/hanyu ajustes", "Mostra se o mod está ouvindo você.")), false);
        } else if (pd.paused) {
            p.sendMessage(prefix().append(gray("Pausado neste mundo. ")).append(button("Continuar", "/mandarim continuar", "As perguntas voltam.")), false);
        }
        sendProgress(p);
    }

    // ---------------------------------------------------------------- perguntas

    private static void tick(ServerPlayerEntity p) {
        Player pd = data.get(p.getUuid());
        boolean creative = p.isCreative() || p.isSpectator();
        if (creative) CREATIVE.add(p.getUuid());
        if (pd.paused || creative || !ServerPlayNetworking.canSend(p, Payloads.Challenge.ID)) { cancel(p, false); return; }
        List<Rules.Stack> inv = Bag.stacks(p, false);
        Rules.time(pd, EVERY, inv);
        if (CREATIVE.remove(p.getUuid())) Rules.protect(pd, inv);
        Active a = ACTIVE.get(p.getUuid());
        if (a == null) {
            Rules.Ask q = Rules.next(pd, inv, p.getRandom()::nextInt);
            if (q != null) { ACTIVE.put(p.getUuid(), a = new Active(q)); send(p, a); }
            return;
        }
        a.silentTicks += EVERY;
        if (a.silentTicks > ALIVE_TIMEOUT_TICKS) { cancel(p, false); return; }
        List<Rules.Stack> held = Bag.stacks(p, true);
        if (a.open) {
            for (Rules.Stack s : held) if (s.item().equals(a.ask.item())) return;
            cancel(p, true);
            return;
        }
        Rules.Ask now = Rules.refresh(pd, a.ask, held);
        if (now == null) cancel(p, true);
        else if (!now.equals(a.ask)) { a.ask = now; send(p, a); }
    }

    private static void send(ServerPlayerEntity p, Active a) {
        Rules.Ask q = a.ask;
        ServerPlayNetworking.send(p, new Payloads.Challenge(a.id, q.word(), q.item(), q.kind().ordinal(), q.level(), q.count(), q.stake()));
    }

    /** a pergunta em aberto acaba sem castigo; gone = porque o item saiu do inventário */
    static void cancel(ServerPlayerEntity p, boolean gone) {
        Active a = ACTIVE.remove(p.getUuid());
        if (a == null) return;
        if (a.open) Rules.interrupted(data.get(p.getUuid()));
        if (ServerPlayNetworking.canSend(p, Payloads.Cancel.ID)) ServerPlayNetworking.send(p, new Payloads.Cancel(a.id, gone));
    }

    private static void onAnswer(ServerPlayerEntity p, Payloads.Answer ans) {
        Active a = ACTIVE.get(p.getUuid());
        if (a == null || a.id != ans.id()) return;   // repetida, ou de uma pergunta que já acabou
        ACTIVE.remove(p.getUuid());
        Player pd = data.get(p.getUuid());
        if (ans.result() == Payloads.BROKEN) {
            pd.paused = true;
            p.sendMessage(prefix().append(Text.literal("O microfone ou o reconhecimento de voz não funcionou, então pausei (sem perder nada). ").formatted(Formatting.YELLOW))
                    .append(button("Ver o microfone", "/hanyu ajustes", "Escolha o microfone e veja se a barra mexe.")).append(" ")
                    .append(button("Continuar", "/mandarim continuar", "As perguntas voltam.")), false);
        } else {
            Rules.Outcome o = Rules.answer(pd, a.ask, ans.result() == Payloads.RIGHT, Bag.stacks(p, true));
            if (o.newAgain()) data.known(p.getUuid()).remove(a.ask.word());   // senão o /mandarim trazer a devolveria sem ele dizer
            int lost = o.lose() > 0 ? Bag.remove(p, a.ask.item(), o.lose()) : 0;
            pd.itemsLost += lost;
            p.sendMessage(result(pd, a.ask, ans.result() == Payloads.RIGHT, o, lost), false);
        }
        data.remember(p.getUuid());
        data.save();
        sendProgress(p);
    }

    /** a linha do chat: a palavra certa e o que aconteceu */
    private static Text result(Player pd, Rules.Ask q, boolean ok, Rules.Outcome o, int lost) {
        Word w = Vocab.get(q.word());
        String zh = w.zh, py = w.pretty(), pt = w.pt;
        if (q.kind() == Rules.Kind.COUNT) {
            Word.Form mw = w.mw.get(0);
            zh = Counting.zhCount(q.count()) + mw.zh() + w.zh;
            py = Pinyin.pretty(Counting.pyCount(q.count()) + " " + mw.py() + " " + w.py);
            pt = q.count() + " × " + w.pt;
        }
        String review = q.kind() == Rules.Kind.REVIEW ? "Revisão: " : "";
        MutableText t = Text.literal(ok ? "✓ " : "✗ ").formatted(ok ? Formatting.GREEN : Formatting.RED)
                .append(Text.literal(review + (ok ? "" : "era ") + zh + " " + py).formatted(Formatting.WHITE)).append(gray(" (" + pt + ")"));
        if (ok) {
            if (q.kind() == Rules.Kind.NEW) t.append(gray(" · " + pd.learned.size() + (pd.learned.size() == 1 ? " palavra" : " palavras")));
            if (o.mastered()) t.append(Text.literal(" ★ dominada").formatted(Formatting.GOLD));
            return t;
        }
        if (lost > 0) t.append(Text.literal(" · perdeu " + (lost == q.count() ? lost + (lost == 1 ? " item" : " itens") : lost + " de " + q.count())).formatted(Formatting.RED));
        if (o.kept()) t.append(Text.literal(" · você já tinha " + w.zh + ": não perdeu").formatted(Formatting.YELLOW));
        if (o.newAgain()) t.append(Text.literal(" · voltou a ser palavra nova: vem de novo, com o pinyin").formatted(Formatting.YELLOW));
        if (o.restMinutes() > 0) t.append(gray(" · esta palavra descansa " + o.restMinutes() + " min" + (lost > 0 ? ": pode pegar o item de novo" : "")));
        return t;
    }

    /** conta para o cliente como o jogador está neste mundo */
    static void sendProgress(ServerPlayerEntity p) {
        Player pd = data.get(p.getUuid());
        if (ServerPlayNetworking.canSend(p, Payloads.Progress.ID)) ServerPlayNetworking.send(p, new Payloads.Progress(pd.started && !pd.paused, pd.gapSeconds, Rules.known(pd), new HashMap<>(pd.fails)));
    }
}
