package com.tales.mandarimcraft.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

/**
 * As regras do jogo: o que perguntar agora e o que acontece quando a pessoa acerta ou erra. Sem nada do Minecraft: o
 * servidor mostra o inventário, pergunta o que fazer e obedece.
 *
 * Errar sempre custa, mas com justiça: o que se pode perder é a pilha perguntada, que aparece na tela antes; a palavra
 * errada descansa em vez de voltar na hora (antes 工作台 vinha dez vezes seguidas em três minutos); entre duas perguntas
 * há um sossego; e palavra nova errada não leva o que a pessoa já carregava ao ligar o mod.
 */
public final class Rules {
    private Rules() {}

    /** uma pilha do inventário, já com a palavra que ela pede; special = encantada, com nome, cheia: não é igual às outras do mesmo item */
    public record Stack(String word, String item, int count, boolean special) {
        public Stack(String word, String item, int count) { this(word, item, count, false); }
    }

    /** NEW = palavra que ele ainda não acertou; COUNT = "quantos você tem?"; REVIEW = palavra aprendida, com menos dica */
    public enum Kind { NEW, COUNT, REVIEW }

    /**
     * Uma pergunta. count = tamanho da pilha (na quantidade é a resposta); stake = quantos itens se perde ao errar;
     * level = quanta dica tirar: 0 = pinyin com os tons, 1 = menos, 2 = nada. Sobe quando acerta e desce quando erra:
     * errar nunca deixa mais difícil. Palavra nova é sempre 0.
     */
    public record Ask(Kind kind, String word, String item, int count, int level, int stake) {}

    /**
     * O que aconteceu com a resposta. lose = quantos itens sair do inventário; restMinutes = quanto a palavra errada
     * descansa; kept = errou, mas o item já era dele; mastered = virou dominada agora; newAgain = voltou a ser palavra nova.
     */
    public record Outcome(int lose, int restMinutes, boolean kept, boolean mastered, boolean newAgain) {}

    private static final long MINUTE = 60 * 20;

    /** sossego entre o fim de uma pergunta e o começo da próxima, em segundos (dá para mudar com /mandarim ritmo) */
    public static final int GAP_SECONDS = 30, GAP_MIN = 5, GAP_MAX = 600;
    /** de quanto em quanto tempo de jogo vem um "quantos você tem?" */
    public static final int COUNT_EVERY_MINUTES = 20;
    /** a maior pilha que se pergunta: até onde vai a gramática dos números */
    static final int COUNT_MAX = 64;
    /** até acertar tantas, a pergunta de quantidade prefere números de 2 a 9 */
    static final int COUNT_EASY = 4;
    /**
     * Palavra nova errada: minutos de descanso conforme os erros seguidos. O primeiro é curto, para tentar de novo com o
     * que acabou de ouvir ainda na cabeça; depois da segunda seguida ele quase não acertava mais (3 de 20 nos registros).
     */
    static final int[] REST_MINUTES = {1, 3, 6, 10};
    /** revisão: minutos até a próxima, conforme o degrau: cada acerto sobe um e cada erro desce um */
    static final int[] REVIEW_MINUTES = {10, 30, 120, 360};
    /** neste degrau a palavra conta como dominada (o dicionário mostra a estrela) */
    public static final int MASTERED_STAGE = 3;

    /** passou este tempo de jogo com o mod ligado */
    public static void time(Player p, int ticks, List<Stack> inv) {
        p.playTicks += ticks;
        p.countTicks += ticks;
        // arquivo antigo, que não guardava quantos: o que ele carrega ao trocar de versão continua dele, mesmo o que mudou de palavra
        if (!p.counted) protect(p, inv);
    }

    /** a próxima pergunta, ou null se é hora de sossego ou não há o que perguntar. random(n) = sorteio de 0 a n-1 */
    public static Ask next(Player p, List<Stack> inv, IntUnaryOperator random) {
        if (p.playTicks - p.lastAnswerTick < p.gapSeconds * 20L) return null;
        // quantidade e revisão têm o próprio intervalo e vão na frente: atrás das palavras novas elas nunca tinham vez
        Ask a = quantity(p, inv, random);
        if (a == null) a = review(p, inv);
        return a != null ? a : fresh(p, inv);
    }

    /** a pergunta ainda não apareceu na tela (esperava um momento calmo) e a pilha mudou: ela acompanha. null = não vale mais */
    public static Ask refresh(Player p, Ask a, List<Stack> inv) {
        Stack best = null;
        for (Stack s : inv) {
            if (!s.item.equals(a.item) || a.kind == Kind.COUNT && (s.count < 2 || s.count > COUNT_MAX)) continue;
            // a quantidade foi sorteada: fica na mesma pilha (a de tamanho mais parecido). Nas outras, a maior
            if (best == null || (a.kind == Kind.COUNT ? Math.abs(s.count - a.count) < Math.abs(best.count - a.count) : s.count > best.count)) best = s;
        }
        return best == null ? null : ask(p, a.kind, best, inv);
    }

    private static Ask ask(Player p, Kind kind, Stack s, List<Stack> inv) {
        int level = switch (kind) { case NEW -> 0; case COUNT -> p.countLevel.getOrDefault(s.word, 0); case REVIEW -> reviewOf(p, s.word).level; };
        return new Ask(kind, s.word, s.item, s.count, level, stake(p, kind, s, inv));
    }

    /** palavra nova: a pilha, menos o que ele já tinha; quantidade e revisão: 1/4 da pilha, para cima; ferramenta na revisão: nada (volta a ser nova) */
    private static int stake(Player p, Kind kind, Stack s, List<Stack> inv) {
        if (kind != Kind.NEW) return s.count < 2 ? 0 : (s.count + 3) / 4;
        return Math.min(s.count, free(p, s.word, s.item, inv));
    }

    /**
     * Quanto deste item não estava com ele quando o mod foi ligado. Conta pelo item e também pela palavra toda: o ouro bruto que
     * já era dele e virou barra (as duas coisas são 金子) continua dele. E se ele já tinha um destes e aparece outro encantado,
     * não dá para saber qual é o novo: só os comuns estão em jogo.
     */
    private static int free(Player p, String word, String item, List<Stack> inv) {
        Map<String, Integer> own = p.own.getOrDefault(word, Map.of());
        int same = -own.getOrDefault(item, 0), all = 0, plain = 0;
        for (int n : own.values()) all -= n;
        for (Stack s : inv) {
            if (!s.word.equals(word)) continue;
            all += s.count;
            if (!s.item.equals(item)) continue;
            same += s.count;
            if (!s.special) plain += s.count;
        }
        return Math.max(0, Math.min(Math.min(same, all), own.containsKey(item) ? plain : same));
    }

    /** uma pilha de algo que ele já aprendeu, sorteada; nas primeiras vezes, de preferência um número pequeno */
    private static Ask quantity(Player p, List<Stack> inv, IntUnaryOperator random) {
        if (p.countTicks < COUNT_EVERY_MINUTES * MINUTE) return null;
        List<Stack> all = new ArrayList<>(), easy = new ArrayList<>();
        for (Stack s : inv) if (s.count >= 2 && s.count <= COUNT_MAX && p.learned.containsKey(s.word)) {
            all.add(s);
            if (s.count < 10 || p.countsRight >= COUNT_EASY) easy.add(s);
        }
        List<Stack> from = easy.isEmpty() ? all : easy;
        return from.isEmpty() ? null : ask(p, Kind.COUNT, from.get(random.applyAsInt(from.size())), inv);
    }

    /**
     * A palavra aprendida mais atrasada para o intervalo dela. Quanto mais palavras vencidas na mão, menor o intervalo
     * entre revisões: com 10 min fixos, metade nunca era revisada em 10 h de jogo e nenhuma chegava a dominada.
     */
    private static Ask review(Player p, List<Stack> inv) {
        Stack best = null; double bestLate = 0; Set<String> due = new HashSet<>();
        for (Stack s : inv) {
            if (!p.learned.containsKey(s.word)) continue;
            Player.Review r = reviewOf(p, s.word);
            if (r.due > p.playTicks) continue;
            due.add(s.word);
            double late = (p.playTicks - r.due) / (double) reviewDelay(r.stage);
            // a mesma palavra em vários lugares: vale a pilha maior, senão uma pedra solta decide por cinco pilhas
            if (best == null || late > bestLate || late == bestLate && s.count > best.count) { best = s; bestLate = late; }
        }
        long gap = due.size() <= 2 ? 10 : due.size() <= 6 ? 5 : 3;
        return best == null || p.playTicks - p.lastPeriodicTick < gap * MINUTE ? null : ask(p, Kind.REVIEW, best, inv);
    }

    /**
     * palavra que ele ainda não acertou e não está descansando: primeiro o que ele acabou de pegar (tem algo em jogo), depois
     * o que já carregava; entre essas, a que errou menos, com a pilha que tem mais em jogo
     */
    private static Ask fresh(Player p, List<Stack> inv) {
        Ask best = null; int bestStreak = 0;
        for (Stack s : inv) {
            if (p.learned.containsKey(s.word) || p.rest.getOrDefault(s.word, 0L) > p.playTicks) continue;
            int streak = p.streak.getOrDefault(s.word, 0);
            Ask a = ask(p, Kind.NEW, s, inv);
            boolean first = best == null || a.stake > 0 && best.stake == 0, after = best != null && a.stake == 0 && best.stake > 0;
            if (first || !after && (streak < bestStreak || s.word.equals(best.word) && a.stake > best.stake)) { best = a; bestStreak = streak; }
        }
        return best;
    }

    /** a revisão de uma palavra aprendida; quem aprendeu antes de existir revisão começa agora */
    public static Player.Review reviewOf(Player p, String word) {
        return p.review.computeIfAbsent(word, k -> { Player.Review r = new Player.Review(); r.due = p.playTicks + reviewDelay(0); return r; });
    }

    private static long reviewDelay(int stage) { return REVIEW_MINUTES[Math.max(0, Math.min(REVIEW_MINUTES.length - 1, stage))] * MINUTE; }

    /** a resposta chegou: muda o que ele sabe e diz quanto perde. inv = o inventário de agora */
    public static Outcome answer(Player p, Ask a, boolean ok, List<Stack> inv) {
        p.lastAnswerTick = p.playTicks;
        if (!ok && a.kind != Kind.COUNT) p.fails.merge(a.word, 1, Integer::sum);
        return switch (a.kind) {
            case NEW -> fresh(p, a, ok, inv);
            case COUNT -> {
                p.countTicks = 0;
                if (ok) p.countsRight++;
                p.countLevel.merge(a.word, ok ? 1 : 0, (l, x) -> Math.max(0, Math.min(2, l + (ok ? 1 : -1))));
                yield new Outcome(ok ? 0 : a.stake, 0, false, false, false);
            }
            case REVIEW -> review(p, a, ok);
        };
    }

    private static Outcome fresh(Player p, Ask a, boolean ok, List<Stack> inv) {
        if (ok) {
            learn(p, a.word);
            return new Outcome(0, 0, false, false, false);
        }
        int streak = p.streak.merge(a.word, 1, Integer::sum), rest = REST_MINUTES[Math.min(streak, REST_MINUTES.length) - 1];
        p.rest.put(a.word, p.playTicks + rest * MINUTE);
        // ele pode ter gastado itens enquanto falava: o que já era dele continua fora do que se perde
        return new Outcome(Math.min(a.stake, free(p, a.word, a.item, inv)), rest, a.stake == 0, false, false);
    }

    private static void learn(Player p, String word) {
        p.learned.put(word, System.currentTimeMillis());
        p.streak.remove(word); p.rest.remove(word); p.review.remove(word);
        reviewOf(p, word);
    }

    /**
     * Acertou: a próxima demora mais e vem com menos dica. Errou: a dica e o intervalo voltam um passo, e ela volta em no
     * máximo meia hora. Item único (ferramenta, armadura) não some na hora: a palavra volta a ser nova e é pedida de novo
     * com o pinyin, aí sim valendo o item.
     */
    private static Outcome review(Player p, Ask a, boolean ok) {
        p.lastPeriodicTick = p.playTicks;
        Player.Review r = reviewOf(p, a.word);
        if (ok) {
            r.stage++;
            r.level = Math.min(2, r.level + 1);
            r.due = p.playTicks + reviewDelay(r.stage);
            return new Outcome(0, 0, false, r.stage == MASTERED_STAGE, false);
        }
        if (a.stake == 0) { forget(p, a.word); return new Outcome(0, 0, false, false, true); }
        r.stage = Math.max(0, r.stage - 1);
        r.level = Math.max(0, r.level - 1);
        r.due = p.playTicks + reviewDelay(Math.min(1, r.stage));
        return new Outcome(a.stake, 0, false, false, false);
    }

    /** a pergunta estava na tela e acabou sem resposta (o item saiu do inventário, pausa): sem castigo, mas com o sossego */
    public static void interrupted(Player p) { p.lastAnswerTick = p.playTicks; }

    /** a palavra volta a ser nova; true se ele a sabia */
    private static boolean forget(Player p, String word) {
        p.review.remove(word); p.streak.remove(word); p.rest.remove(word); p.countLevel.remove(word);
        return p.learned.remove(word) != null;
    }

    /** /mandarim esquecer: também zera os erros, e o que ele tem agora fica protegido */
    public static boolean forget(Player p, String word, List<Stack> inv) {
        boolean had = forget(p, word) | p.fails.remove(word) != null;
        if (had) protect(p, inv, Set.of(word));
        return had;
    }

    /**
     * Errar uma palavra nova não leva o que ele carrega agora: ao ligar o mod, ao continuar, ao sair do criativo. Vale também
     * para as que ele já sabe, porque uma revisão errada pode fazer delas palavra nova outra vez.
     */
    public static void protect(Player p, List<Stack> inv) {
        p.counted = true; p.grace.clear();
        Set<String> words = new HashSet<>();
        for (Stack s : inv) words.add(s.word);
        protect(p, inv, words);
    }

    private static void protect(Player p, List<Stack> inv, Set<String> words) {
        for (String w : words) {
            Map<String, Integer> have = new HashMap<>();
            for (Stack s : inv) if (s.word.equals(w)) have.merge(s.item, s.count, Integer::sum);
            Map<String, Integer> old = p.own.computeIfAbsent(w, k -> new HashMap<>());
            have.forEach((item, n) -> old.merge(item, n, Math::max));
        }
    }

    /**
     * Palavras que ele já sabe de outros mundos: entram como aprendidas, com a revisão já vencida, então aparecem como
     * revisão (com a dica de volta) em vez de palavra nova. known = palavra → o degrau da revisão.
     * @return quantas entraram
     */
    public static int bring(Player p, Map<String, Integer> known) {
        int n = 0;
        for (Map.Entry<String, Integer> e : known.entrySet()) {
            if (p.learned.containsKey(e.getKey())) continue;
            learn(p, e.getKey());
            Player.Review r = reviewOf(p, e.getKey());
            r.stage = Math.max(0, e.getValue() - 1); r.level = r.stage == 0 ? 0 : 1; r.due = p.playTicks;
            n++;
        }
        return n;
    }

    /** o que ele sabe deste mundo, para levar a outro: palavra → o degrau da revisão */
    public static Map<String, Integer> known(Player p) {
        Map<String, Integer> out = new HashMap<>();
        for (String w : p.learned.keySet()) { Player.Review r = p.review.get(w); out.put(w, r == null ? 0 : r.stage); }
        return out;
    }
}
