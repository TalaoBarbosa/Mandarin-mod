package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.Vocab;
import com.tales.mandarimcraft.core.Advice;
import com.tales.mandarimcraft.core.Counting;
import com.tales.mandarimcraft.core.Judge.Outcome;
import com.tales.mandarimcraft.core.Judge.Verdict;
import com.tales.mandarimcraft.core.LiveCurve;
import com.tales.mandarimcraft.core.Pinyin;
import com.tales.mandarimcraft.core.Question;
import com.tales.mandarimcraft.core.Word;
import com.tales.mandarimcraft.net.Payloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Uma pergunta do servidor, do começo ao fim: espera um momento calmo, toca a pronúncia se a palavra é nova, ouve, mostra
 * o que saiu, dá a segunda chance e responde. Tudo na thread do jogo.
 */
public final class Desafio {
    private Desafio() {}

    /** HEAR = tocando a pronúncia antes; RETRY = mostrando o que saiu antes de ouvir de novo; SHOW = o resultado final */
    private enum St { IDLE, HEAR, LISTEN, RETRY, SHOW }

    /** a pergunta que está na tela */
    private static final class Round {
        Payloads.Challenge c;
        final Word word;
        Question question;
        /** a tentativa de agora, das que contam */
        int attempt = 1;
        /** ainda tem a vez que não conta: tom que não deu para medir, só metade da palavra, classificador trocado */
        boolean free = true;
        /** a análise falhou por dentro: na 2ª vez desiste, sem castigo */
        int errors;
        /** o que faltou no tom na tentativa de antes; só existe se ele disse a palavra certa, e aí a resposta já apareceu */
        String remind = "";

        Round(Payloads.Challenge c, Word word) { this.word = word; set(c); }

        void set(Payloads.Challenge c) {
            this.c = c;
            question = count() ? Question.count(Vocab.lexicon(), word, c.count()) : Question.word(Vocab.lexicon(), word);
        }
        boolean count() { return c.kind() == Payloads.COUNT; }
        boolean review() { return c.kind() == Payloads.REVIEW; }
        /** a resposta inteira: 六十四根木头 (com o 1º classificador), ou só a palavra */
        String zh() { return count() ? Counting.zhCount(c.count()) + word.mw.get(0).zh() + word.zh : word.zh; }
        String py() { return count() ? Counting.pyCount(c.count()) + " " + word.mw.get(0).py() + " " + word.py : word.py; }
        String pt() { return count() ? c.count() + " × " + word.pt : word.pt; }
        String hint() { return hintFor(c.level()); }
    }

    private static St state = St.IDLE;
    private static Round cur;
    /** chegou e espera um momento calmo; o servidor pode mandar de novo, com a pilha atualizada */
    private static Payloads.Challenge pending;
    /** o que falta para a pergunta que espera começar; null = nada espera */
    private static String waiting;
    private static Listening listening;
    private static Quadro panel;
    /** o relógio do mod, em ms: para junto com o jogo pausado, senão a segunda chance começaria no menu de pausa */
    private static long clock, tickAt;
    private static boolean paused;
    /** quando o quadro entrou; e, em HEAR, RETRY e SHOW, até quando fica (no relógio do mod) */
    private static long shownAt, until;
    private static String say;
    private static long sayAt, aliveAt;
    private static String lastKey;
    /** palavra → o que faltou no tom da última vez, para lembrar quando ela voltar */
    private static final Map<String, String> REMIND = new HashMap<>();

    private static ClientConfig cfg() { return ClientConfig.get(); }

    static long now() { return clock + sinceTick(); }
    private static long sinceTick() { return paused ? 0 : Math.min(250, System.currentTimeMillis() - tickAt); }

    // ------------------------------------------------------------ o que o Hud e as outras telas perguntam

    /** o que mostrar; null = nada */
    static Quadro panel() { return panel; }
    static long shownAt() { return shownAt; }
    /** o resultado está saindo da tela, e quando some; Long.MAX_VALUE = não está */
    static long leavingAt() { return state == St.SHOW && pending == null ? until : Long.MAX_VALUE; }
    static String waiting() { return state == St.IDLE && pending != null ? waiting : null; }
    /** no meio de uma pergunta: uma pronúncia tocada agora entraria no microfone, e o treino disputaria o microfone com ela */
    static boolean busy() { return cur != null; }

    /** esta palavra é a resposta de uma pergunta que não a mostra: a dica do item e o dicionário não podem entregar */
    static boolean secret(Word w) {
        Payloads.Challenge c = cur != null ? cur.c : pending;
        return w != null && c != null && c.word().equals(w.key) && !hintFor(c.level()).equals("pinyin");
    }

    /**
     * A dica automática segue o nível que o servidor manda: 0 = pinyin inteiro, 1 = sem as marcas de tom (na quantidade:
     * só o classificador), 2 = nada. Só sobe quando ele acerta. Os outros ajustes de dica valem sempre.
     */
    private static String hintFor(int level) {
        String h = cfg().hint;
        return !h.equals("auto") ? h : level <= 0 ? "pinyin" : level == 1 ? "sem-tom" : "nenhuma";
    }

    /** tecla "ouvir de novo": a pronúncia da última palavra; null = tocou, senão por que não */
    static String replay() {
        if (state != St.IDLE && state != St.SHOW) return "espere a pergunta terminar para ouvir.";
        if (lastKey == null) return "ainda não teve palavra para ouvir de novo.";
        Som.word(lastKey);
        return null;
    }

    // ------------------------------------------------------------ entradas

    static void onChallenge(Payloads.Challenge c) {
        if (cur != null && cur.c.id() == c.id()) {   // a pilha mudou bem na hora em que a pergunta abria
            if (state == St.LISTEN && listening.phase() == Listening.Phase.SPEAKING) return;
            boolean other = cur.count() && cur.c.count() != c.count();
            cur.set(c);
            if (other && state == St.LISTEN) { listening.close(); listen(); }
            else if (state == St.LISTEN || state == St.HEAR) stake(panel, cur);
            return;
        }
        pending = c;
    }

    static void onCancel(Payloads.Cancel c) {
        if (pending != null && pending.id() == c.id()) { pending = null; waiting = null; }
        if (cur == null || cur.c.id() != c.id()) return;
        Quadro q = new Quadro();
        q.icon = panel.icon; q.title = Text.literal("Cancelado, sem perder nada");
        q.lines = List.of(Text.literal(c.gone() ? "O item saiu do inventário." : "Esta pergunta não vale mais."));
        close();
        finish(q, 3000);
    }

    static void reset() {
        close();
        pending = null; waiting = null; panel = null; state = St.IDLE;
    }

    /** larga a pergunta de agora */
    private static void close() {
        if (listening != null) listening.close();
        listening = null; cur = null; say = null;
        Som.stop();
    }

    // ------------------------------------------------------------ a cada tick

    static void tick(MinecraftClient mc) {
        clock += sinceTick(); tickAt = System.currentTimeMillis(); paused = mc.isPaused();
        long now = clock;
        Calma.track(mc, now);
        if (say != null && now >= sayAt) { Som.word(say); say = null; }
        switch (state) {
            case HEAR, RETRY -> { if (!paused && now >= until && say == null && !Som.talking()) listen(); }
            case LISTEN -> {
                String trouble = listening.tick(paused);
                if (trouble != null) broken("Não consegui ouvir", trouble);
            }
            case SHOW -> { if (now >= until) { state = St.IDLE; panel = null; } }
            case IDLE -> { if (pending != null && !paused) next(mc, now); }
        }
        // o servidor cancela, sem castigo, a pergunta de um cliente que sumiu
        if (tickAt - aliveAt >= 2000) alive();
    }

    private static void alive() {
        Payloads.Challenge c = cur != null ? cur.c : pending;
        if (c == null) return;
        aliveAt = tickAt;
        if (ClientPlayNetworking.canSend(Payloads.Alive.ID)) ClientPlayNetworking.send(new Payloads.Alive(c.id(), cur != null));
    }

    /** a pergunta que espera pode começar? */
    private static void next(MinecraftClient mc, long now) {
        Word w = Vocab.get(pending.word());
        if (w == null) { pending = null; return; }   // versão do mod diferente da do servidor
        waiting = Speech.failed() || Speech.ready() ? Calma.reason(mc, now) : Speech.status();
        if (waiting != null || Som.talking()) return;   // uma pronúncia ainda tocando entraria no microfone
        cur = new Round(pending, w);
        pending = null;
        alive();
        if (Speech.failed()) { broken("O reconhecimento de voz não carregou", Speech.status()); return; }
        // palavra nova: primeiro ouve. Nos registros dele, logo depois de ouvir a pronúncia os tons saíam certos quase duas vezes mais
        if (cur.c.kind() == Payloads.NEW && cfg().hearFirst && cur.hint().equals("pinyin")) {
            Quadro q = asked(Text.literal("Palavra nova:"));
            q.status = "♪ Escute a pronúncia…";
            show(q, St.HEAR, 400);
            Som.word(w.key);
        } else listen();
    }

    // ------------------------------------------------------------ ouvir

    private static void show(Quadro q, St st, long ms) {
        if (panel == null) shownAt = now();
        panel = q; state = st; until = now() + ms;
    }

    private static void finish(Quadro q, long ms) { listening = null; show(q, St.SHOW, ms); }

    private static void listen() {
        Round r = cur;
        // na primeira vez, o lembrete do outro dia só vem se os tons já estão à mostra
        String last = r.hint().equals("pinyin") && !r.count() ? REMIND.get(r.word.key) : null;
        boolean again = r.attempt > 1 || !r.free;
        Quadro q = asked(again ? r.remind.isEmpty() ? Text.literal("Mais uma vez:") : orders("De novo! ", r.remind) : last != null ? orders("Lembre! ", last) : title(r));
        Supplier<LiveCurve> curve = q.syls != null && !q.syls.isEmpty() ? () -> LiveCurve.overMoulds(q.syls, q.tones) : () -> LiveCurve.free(r.question.syllables);
        listening = new Listening(r.question, curve, Desafio::onDone);
        q.live = listening;
        show(q, St.LISTEN, 0);
    }

    private static Text title(Round r) {
        String hint = cfg().hint.equals("auto") ? r.hint() : "";
        if (r.count()) return Text.literal(hint.equals("nenhuma") ? "Quantos você tem? De cabeça!" : hint.equals("sem-tom") ? "Quantos você tem? O número é com você:" : "Quantos você tem? Diga em chinês:");
        if (r.review()) return Text.literal(hint.equals("nenhuma") ? "Revisão, de cabeça:" : hint.equals("sem-tom") ? "Revisão: lembre dos tons" : "Revisão: diga em chinês");
        return Text.literal("Diga em chinês:");
    }

    private static Text orders(String head, String remind) { return Text.literal(head).append(Text.literal(remind).formatted(Formatting.YELLOW)); }

    /** a pergunta na tela, com o que o nível da dica deixa ver */
    private static Quadro asked(Text title) {
        Round r = cur;
        Quadro q = new Quadro();
        q.title = title; q.pt = r.pt();
        // na quantidade o ícone leva o número da pilha, como no inventário
        q.icon = new ItemStack(Registries.ITEM.get(Identifier.of(r.c.item())), r.count() ? r.c.count() : 1);
        stake(q, r);
        q.syls = List.of();
        switch (r.hint()) {
            case "pinyin" -> {
                q.zh = r.zh(); q.py = Text.literal(Pinyin.pretty(r.py()));
                if (!r.count()) q.moulds(r.zh(), r.py());   // na quantidade ele pode dizer com ou sem o nome: uma linha só
            }
            case "hanzi" -> q.zh = r.zh();
            case "sem-tom" -> { Word.Form f = r.count() ? r.word.mw.get(0) : r.word.forms.get(0); q.zh = f.zh(); q.py = Text.literal(Pinyin.noTones(f.py())); }
            default -> {}
        }
        if (!cfg().live && q.syls.isEmpty()) q.syls = null;
        return q;
    }

    private static void stake(Quadro q, Round r) { q.stakeLabel = "em jogo"; q.stake = r.c.stake(); }

    // ------------------------------------------------------------ resultado

    private static void onDone(Listening.Done d) {
        Verdict v = d.verdict();
        if (d.mute()) { broken("O microfone só mandou silêncio", "Ele está mudo, ou bloqueado para o Minecraft no sistema?"); return; }
        if (v.tones() != null) Progresso.judged(v.tones());
        if (v.outcome() == Outcome.ERROR) {   // não gasta tentativa: ouve de novo uma vez e, se repetir, desiste
            if (++cur.errors > 1) broken("Tive um erro ao analisar a fala", "Não foi você (veja o logs/latest.log)."); else again(d, true, 2000);
            return;
        }
        if (v.pass()) { right(d); return; }
        cur.remind = v.syllablesOk() ? Advice.reminder(v.tones()) : "";
        if (!cur.remind.isEmpty() && !cur.count()) REMIND.put(cur.word.key, cur.remind);   // na quantidade ele fala do número
        boolean soft = switch (v.outcome()) { case CLOSE, UNMEASURED, TIP, HALF, UNCLEAR -> true; default -> false; };
        if (soft && cur.free) { cur.free = false; again(d, true, 2800); }
        else if (cur.attempt <= cfg().retries) { cur.attempt++; again(d, false, v.syllablesOk() ? 2800 : 2400); }
        else wrong(d);
    }

    /** ainda tem chance: mostra o que saiu e volta a ouvir; free = esta não contou */
    private static void again(Listening.Done d, boolean free, long ms) {
        Verdict v = d.verdict();
        Quadro q = asked(Text.empty());
        q.color = Hud.YELLOW;
        q.title = Text.literal(switch (v.outcome()) {
            case TONES -> "Quase! O tom ainda não:";
            case CLOSE -> free ? "Foi por pouco! Esta não contou" : "Foi por pouco!";
            case UNMEASURED, TIP, HALF -> free ? "Quase! Esta não contou" : "Quase!";
            case SILENT -> "Mais uma chance:";   // a linha embaixo diz que não ouviu nada
            case ERROR -> "Esta não contou";
            case UNCLEAR -> free ? "Esta não contou" : "Não entendi";
            default -> "Não foi essa";
        });
        outcome(q, d);
        if (v.syllablesOk() || v.outcome() == Outcome.TIP) answer(q, v);   // já disse a palavra: mostra como ela é
        if (v.syllablesOk() && !cur.count()) { say = cur.word.key; sayAt = now() + 300; }
        listening = null;
        show(q, St.RETRY, ms);
    }

    private static void right(Listening.Done d) {
        Quadro q = asked(Text.literal(cur.review() ? "✓ Lembrou!" : "✓ Acertou!"));
        q.color = Hud.GREEN; q.stakeLabel = ""; q.stake = 0;
        outcome(q, d); answer(q, d.verdict());
        REMIND.remove(cur.word.key);
        send(Payloads.RIGHT);
        finish(q, 3500);
        Som.effect(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.6f, 0.6f);
    }

    private static void wrong(Listening.Done d) {
        Quadro q = asked(Text.literal("✗ Não foi dessa vez"));
        q.color = Hud.RED;
        // os que já eram dele ficam: se gastou alguns enquanto falava, o servidor tira só o que passa deles
        int mine = cur.c.kind() == Payloads.NEW ? cur.c.count() - cur.c.stake() : 0;
        q.stake = Math.max(0, Math.min(cur.c.stake(), held(q.icon.getItem()) - mine));
        q.stakeLabel = q.stake > 0 ? "perdeu" : "";
        outcome(q, d); answer(q, d.verdict());
        Som.effect(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 0.7f);
        if (!cur.count()) { say = cur.word.key; sayAt = now() + 900; }
        send(Payloads.WRONG);
        finish(q, 6500);
    }

    /** quantos destes ainda estão com ele: enquanto falava pode ter gastado ou guardado, e o servidor só tira o que está */
    private static int held(Item item) {
        ClientPlayerEntity me = MinecraftClient.getInstance().player;
        if (me == null) return 0;
        ItemStack cursor = me.currentScreenHandler.getCursorStack();
        return me.getInventory().count(item) + (cursor.isOf(item) ? cursor.getCount() : 0);
    }

    /** a linha que ele desenhou, a curva julgada e o que dizer */
    private static void outcome(Quadro q, Listening.Done d) {
        q.drawn = d.drawn();
        if (d.verdict().syllablesOk()) q.result = d.verdict().tones();
        q.advice(Advice.of(Vocab.lexicon(), cur.question, d.verdict()));
        if (!cfg().live) q.syls = q.result == null ? null : q.syls == null ? List.of() : q.syls;   // a curva julgada aparece sempre
    }

    private static void answer(Quadro q, Verdict v) { q.zh = cur.zh(); q.py = Quadro.colored(cur.py(), q.result); }

    /** microfone, modelo de voz ou erro do mod: nunca tira item; o servidor pausa */
    private static void broken(String what, String detail) {
        Quadro q = new Quadro();
        q.color = Hud.RED; q.icon = new ItemStack(Items.BARRIER); q.title = Text.literal(what);
        q.lines = List.of(Text.literal(detail), Text.literal("Sem castigo: o mod ficou pausado."));
        send(Payloads.BROKEN);
        close();
        finish(q, 7000);
    }

    private static void send(int result) {
        lastKey = cur.word.key;
        if (ClientPlayNetworking.canSend(Payloads.Answer.ID)) ClientPlayNetworking.send(new Payloads.Answer(cur.c.id(), result));
        cur = null;
    }
}
