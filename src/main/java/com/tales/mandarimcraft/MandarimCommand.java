package com.tales.mandarimcraft;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.tales.mandarimcraft.core.Player;
import com.tales.mandarimcraft.core.Rules;
import com.tales.mandarimcraft.core.Word;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static com.tales.mandarimcraft.MandarimCraft.button;
import static com.tales.mandarimcraft.MandarimCraft.data;
import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** /mandarim: ligar, pausar, ritmo, palavras (o que é do mundo; o que é do computador do jogador fica no /hanyu) */
final class MandarimCommand {
    private MandarimCommand() {}

    static void register(CommandDispatcher<ServerCommandSource> d) {
        d.register(literal("mandarim").executes(MandarimCommand::help)
                .then(literal("comecar").executes(c -> power(c, true)))
                .then(literal("começar").executes(c -> power(c, true)))
                .then(literal("continuar").executes(c -> power(c, true)))
                .then(literal("pausar").executes(c -> power(c, false)))
                .then(literal("ritmo").then(argument("segundos", IntegerArgumentType.integer(Rules.GAP_MIN, Rules.GAP_MAX)).executes(MandarimCommand::pace)))
                .then(literal("palavras").executes(MandarimCommand::list))
                .then(literal("faltam").executes(MandarimCommand::missing))
                .then(literal("trazer").executes(MandarimCommand::bring))
                .then(literal("esquecer")
                        // greedyString: word() só aceita a-z, 0-9 e _-.+, então 钻石 nem chegava ao comando
                        .then(argument("palavra", StringArgumentType.greedyString()).suggests(MandarimCommand::suggestLearned).executes(MandarimCommand::forget))));
    }

    private static int help(CommandContext<ServerCommandSource> c) {
        c.getSource().sendFeedback(() -> Text.literal(
                "Mandarim Craft: /mandarim comecar · pausar · continuar · ritmo <segundos entre perguntas> · palavras · faltam · trazer (as de outros mundos) · esquecer <palavra|tudo>\n" +
                "Item novo: errou, perde a pilha perguntada, e a palavra descansa alguns minutos.\n" +
                "A cada " + Rules.COUNT_EVERY_MINUTES + " min: \"quantos você tem?\" (número + classificador: 六十四根木头); errou, perde 1/4 da pilha.\n" +
                "Palavra aprendida volta em revisão (10 min, 30 min, 2 h, 6 h de jogo), com menos dica; errou, perde 1/4 da pilha.\n" +
                "No seu jogo: tecla H = dicionário e treino · /hanyu ajustes (microfone e opções)"), false);
        return 1;
    }

    private static int power(CommandContext<ServerCommandSource> c, boolean on) throws CommandSyntaxException {
        ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
        Player pd = data.get(p.getUuid());
        if (on && !pd.paused) { c.getSource().sendFeedback(() -> Text.literal("O mod já está ligado neste mundo."), false); return 1; }
        boolean first = on && !pd.started;
        if (on) Rules.protect(pd, Bag.stacks(p, true));   // o que já está com ele também vira pergunta, mas errar não tira
        if (!on) MandarimCraft.cancel(p, false);
        pd.started |= on;
        pd.paused = !on;
        data.save();
        MandarimCraft.sendProgress(p);
        c.getSource().sendFeedback(() -> on
                ? Text.literal("Mandarim Craft ligado. Item novo no inventário vira pergunta. O que você já carrega também, mas errar a palavra nova não tira esses. ").formatted(Formatting.GREEN).append(button("Testar o microfone", "/hanyu ajustes", "Mostra se o mod está ouvindo você."))
                : Text.literal("Mandarim Craft pausado. ").formatted(Formatting.GRAY).append(button("Continuar", "/mandarim continuar", "As perguntas voltam.")), false);
        long outside = data.known(p.getUuid()).keySet().stream().filter(w -> Vocab.get(w) != null && !pd.learned.containsKey(w)).count();
        if (first && outside > 0) c.getSource().sendFeedback(() -> Text.literal("Você já aprendeu " + outside + (outside == 1 ? " palavra" : " palavras") + " em outros mundos. ").formatted(Formatting.GRAY)
                .append(button("Trazer para este mundo", "/mandarim trazer", "Elas voltam como revisão, com só 1/4 da pilha em jogo.")), false);
        return 1;
    }

    private static int pace(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
        int s = IntegerArgumentType.getInteger(c, "segundos");
        data.get(p.getUuid()).gapSeconds = s;
        data.save();
        MandarimCraft.sendProgress(p);
        c.getSource().sendFeedback(() -> Text.literal("Entre uma pergunta e outra: pelo menos " + s + " s."), false);
        return 1;
    }

    private static int bring(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
        Map<String, Integer> known = new HashMap<>(data.known(p.getUuid()));
        known.keySet().removeIf(w -> Vocab.get(w) == null);
        int n = Rules.bring(data.get(p.getUuid()), known);
        if (n > 0) MandarimCraft.cancel(p, false);   // a palavra perguntada pode ter acabado de virar revisão
        data.save();
        MandarimCraft.sendProgress(p);
        c.getSource().sendFeedback(() -> Text.literal(n == 0 ? "Não há palavras de outros mundos para trazer." : n + (n == 1 ? " palavra veio" : " palavras vieram") + " de outros mundos: agora elas aparecem como revisão."), false);
        return 1;
    }

    private static int list(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        Player pd = data.get(c.getSource().getPlayerOrThrow().getUuid());
        if (pd.learned.isEmpty()) { c.getSource().sendFeedback(() -> Text.literal("Nenhuma palavra ainda."), false); return 1; }
        MutableText t = Text.literal("Palavras aprendidas (" + pd.learned.size() + " de " + Vocab.all().size() + "):\n").formatted(Formatting.GOLD);
        for (String k : pd.learned.keySet()) {
            Word w = Vocab.get(k);
            if (w != null) t.append(Text.literal(w.zh + " " + w.pretty()).formatted(Formatting.WHITE)).append(Text.literal(" " + w.pt + "   ").formatted(Formatting.GRAY));
        }
        c.getSource().sendFeedback(() -> t, false);
        return 1;
    }

    private static int missing(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        Player pd = data.get(c.getSource().getPlayerOrThrow().getUuid());
        List<String> miss = new ArrayList<>();
        for (Word w : Vocab.all()) if (!pd.learned.containsKey(w.key)) miss.add(w.pt);
        c.getSource().sendFeedback(() -> Text.literal("Faltam " + miss.size() + ": " + String.join(", ", miss)).formatted(Formatting.GRAY), false);
        return 1;
    }

    /** sugere as palavras que o jogador já aprendeu ou já errou (em 汉字) e "tudo" */
    private static CompletableFuture<Suggestions> suggestLearned(CommandContext<ServerCommandSource> c, SuggestionsBuilder b) {
        Set<String> opts = new LinkedHashSet<>();
        ServerPlayerEntity p = c.getSource().getPlayer();
        if (p != null && data != null) {
            Player pd = data.get(p.getUuid());
            for (Set<String> keys : List.of(pd.learned.keySet(), pd.fails.keySet())) for (String k : keys) { Word w = Vocab.get(k); if (w != null) opts.add(w.zh); }
        }
        opts.add("tudo");
        return CommandSource.suggestMatching(opts, b);
    }

    /** a palavra (汉字 ou português) volta a ser nova, com o pinyin de novo e os erros zerados, aqui e na lista geral */
    private static int forget(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
        Player pd = data.get(p.getUuid());
        String arg = StringArgumentType.getString(c, "palavra").trim();
        List<Rules.Stack> held = Bag.stacks(p, true);
        int n = 0;
        Word one = Vocab.lexicon().find(arg);
        for (Word w : arg.equalsIgnoreCase("tudo") ? Vocab.all() : one == null ? List.<Word>of() : List.of(one)) {
            boolean elsewhere = data.known(p.getUuid()).remove(w.key) != null;
            if (Rules.forget(pd, w.key, held) | elsewhere) n++;
        }
        if (n > 0) MandarimCraft.cancel(p, false);
        data.save();
        MandarimCraft.sendProgress(p);
        final int fn = n;
        c.getSource().sendFeedback(() -> Text.literal(fn == 0 ? "Não achei essa palavra entre as que você já viu." : fn + (fn == 1 ? " palavra esquecida." : " palavras esquecidas.")), false);
        return fn;
    }
}
