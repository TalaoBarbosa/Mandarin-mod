package com.tales.mandarimcraft.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.tales.mandarimcraft.Vocab;
import com.tales.mandarimcraft.core.Word;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.command.CommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/** /hanyu: o que é deste computador (microfone, tempo, dica, treino); o que é do mundo fica no /mandarim */
final class HanyuCommand {
    private HanyuCommand() {}

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(literal("hanyu").executes(HanyuCommand::help)
                .then(literal("ajustes").executes(c -> open(c, () -> new AjustesScreen(null))))
                .then(literal("dicionario").executes(c -> open(c, () -> new DicionarioScreen(null))))
                .then(literal("treinar").executes(c -> train(c, TreinoScreen.byNeed(), 0))
                        .then(argument("palavra", StringArgumentType.greedyString()).executes(c -> word(c, w -> {
                            if (Desafio.secret(w)) { c.getSource().sendError(Text.literal("Espere a pergunta terminar para treinar.")); return; }
                            List<Word> all = List.copyOf(Vocab.all());
                            train(c, all, all.indexOf(w));
                        }))))
                .then(literal("teste").executes(c -> train(c, List.of(), 0)))
                .then(literal("ouvir").then(argument("palavra", StringArgumentType.greedyString()).executes(c -> word(c, w -> {
                    if (Desafio.busy()) { c.getSource().sendError(Text.literal("Espere a pergunta terminar.")); return; }
                    Som.word(w.key);
                    say(c, w.zh + " " + w.pretty() + " (" + w.pt + ")");
                }))))
                .then(choice("tons", List.of("rigido", "normal", "leve"), (k, v) -> k.tones = v, "Tons: "))
                .then(choice("dica", List.of("auto", "nenhuma", "hanzi", "pinyin"), (k, v) -> k.hint = v, "Dica na pergunta: "))
                .then(number("tempo", 3, 20, (k, v) -> k.seconds = v, "Segundos para falar: "))
                .then(number("chances", 0, 2, (k, v) -> k.retries = v, "Chances extras quando erra: "))
                .then(yesNo("linha", (k, v) -> k.live = v, "Linha do tom enquanto fala: "))
                .then(yesNo("escutar", (k, v) -> k.hearFirst = v, "Palavra nova toca a pronúncia antes: "))
                .then(yesNo("nomes", (k, v) -> k.names = v, "Nome em chinês na dica dos itens: "))
                .then(yesNo("gravar", (k, v) -> k.saveAudio = v, "Guardar o áudio das últimas " + Gravacoes.KEEP + " tentativas em " + Gravacoes.dir().getFileName() + ": ")));
    }

    private static int help(CommandContext<FabricClientCommandSource> c) {
        ClientConfig k = ClientConfig.get();
        say(c, "Mandarim Craft " + MandarimClient.version() + " · reconhecimento: " + Speech.status() + " · microfone: " + (k.mic.isEmpty() ? "padrão do sistema" : k.mic)
                + "\ntons " + k.tones + " · tempo " + k.seconds + " s · dica " + k.hint + " · chances extras " + k.retries + " · linha " + yn(k.live) + " · escutar antes " + yn(k.hearFirst) + " · nomes " + yn(k.names) + " · gravar " + yn(k.saveAudio)
                + "\n/hanyu ajustes · dicionario (tecla " + MandarimClient.keyDict.getBoundKeyLocalizedText().getString() + ") · treinar [palavra] · teste (qualquer palavra do dicionário) · ouvir <palavra>"
                + "\n/hanyu tons · tempo · dica · chances · linha · escutar · nomes · gravar: mudam um ajuste");
        return 1;
    }

    private static String yn(boolean b) { return b ? "sim" : "nao"; }
    private static void say(CommandContext<FabricClientCommandSource> c, String s) { c.getSource().sendFeedback(Text.literal(s).formatted(Formatting.GRAY)); }

    /** a tela do chat fecha depois do comando: abrir a nossa tem que ficar para o passo seguinte */
    private static int open(CommandContext<FabricClientCommandSource> c, Supplier<Screen> s) { MinecraftClient mc = c.getSource().getClient(); mc.send(() -> mc.setScreen(s.get())); return 1; }
    private static int train(CommandContext<FabricClientCommandSource> c, List<Word> words, int at) { MinecraftClient mc = c.getSource().getClient(); mc.send(() -> TreinoScreen.open(mc, null, words, at)); return 1; }

    private static int word(CommandContext<FabricClientCommandSource> c, Consumer<Word> then) {
        Word w = Vocab.lexicon().search(StringArgumentType.getString(c, "palavra"));
        if (w == null) { c.getSource().sendError(Text.literal("Não achei essa palavra. Vale o português, o pinyin ou o 汉字.")); return 0; }
        then.accept(w);
        return 1;
    }

    /** um ajuste que só aceita as palavras desta lista */
    private static LiteralArgumentBuilder<FabricClientCommandSource> choice(String name, List<String> values, BiConsumer<ClientConfig, String> set, String text) {
        return literal(name).then(argument("valor", StringArgumentType.word()).suggests((c, b) -> CommandSource.suggestMatching(values, b)).executes(c -> {
            String v = StringArgumentType.getString(c, "valor");
            if (!values.contains(v)) { c.getSource().sendError(Text.literal("Use " + String.join(", ", values) + ".")); return 0; }
            set.accept(ClientConfig.get(), v);
            ClientConfig.get().save();
            say(c, text + v);
            return 1;
        }));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> yesNo(String name, BiConsumer<ClientConfig, Boolean> set, String text) {
        return choice(name, List.of("sim", "nao"), (k, v) -> set.accept(k, v.equals("sim")), text);
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> number(String name, int min, int max, BiConsumer<ClientConfig, Integer> set, String text) {
        return literal(name).then(argument("valor", IntegerArgumentType.integer(min, max)).executes(c -> {
            int v = IntegerArgumentType.getInteger(c, "valor");
            set.accept(ClientConfig.get(), v);
            ClientConfig.get().save();
            say(c, text + v);
            return 1;
        }));
    }
}
