package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.MandarimCraft;
import com.tales.mandarimcraft.Vocab;
import com.tales.mandarimcraft.core.Word;
import com.tales.mandarimcraft.net.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

/** Lado do cliente: liga as mensagens do servidor, as teclas, o quadro na tela, a dica dos itens e o comando /hanyu. */
public final class MandarimClient implements ClientModInitializer {
    static KeyBinding keyDict;
    private static KeyBinding keyReplay, keySettings;

    static String version() { return FabricLoader.getInstance().getModContainer(MandarimCraft.MOD_ID).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?"); }

    @Override public void onInitializeClient() {
        Vocab.lexicon();
        ClientConfig.get();
        Speech.start();

        ClientPlayNetworking.registerGlobalReceiver(Payloads.Challenge.ID, (payload, context) -> context.client().execute(() -> Desafio.onChallenge(payload)));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Cancel.ID, (payload, context) -> context.client().execute(() -> Desafio.onCancel(payload)));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Progress.ID, (payload, context) -> context.client().execute(() -> Progresso.world = payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> { Desafio.reset(); Progresso.world = null; }));

        // dá para trocar em Opções → Controles → Mandarim Craft
        keyDict = key("dicionario", GLFW.GLFW_KEY_H);
        keyReplay = key("ouvir", GLFW.GLFW_KEY_J);
        keySettings = key("ajustes", GLFW.GLFW_KEY_UNKNOWN);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Desafio.tick(client);
            while (keyDict.wasPressed()) if (client.currentScreen == null) client.setScreen(new DicionarioScreen(null));
            while (keySettings.wasPressed()) if (client.currentScreen == null) client.setScreen(new AjustesScreen(null));
            while (keyReplay.wasPressed()) {
                String why = Desafio.replay();
                if (why != null && client.player != null) client.player.sendMessage(Text.literal(why).formatted(Formatting.GRAY), true);
            }
        });

        HudRenderCallback.EVENT.register((ctx, tickCounter) -> { if (MinecraftClient.getInstance().currentScreen == null) Hud.render(ctx); });
        // com um inventário ou baú aberto a tela do jogo fica escurecida atrás dele: aí é desenhado por cima
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> Hud.renderOnTop(ctx)));
        // 汉字 e pinyin na dica do item: dá para aprender a palavra antes da pergunta
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (!ClientConfig.get().names || lines.isEmpty()) return;
            Word w = Vocab.of(stack);
            if (w == null || Desafio.secret(w)) return;
            lines.add(1, Text.empty().append(Hud.kai(w.zh, Hud.KAI).formatted(Formatting.GOLD)).append(Text.literal("  " + w.pretty()).formatted(Formatting.GRAY)));
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> HanyuCommand.register(dispatcher));
    }

    private static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.mandarimcraft." + name, InputUtil.Type.KEYSYM, code, "key.categories.mandarimcraft"));
    }
}
