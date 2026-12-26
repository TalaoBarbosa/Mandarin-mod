package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.core.Rules;
import com.tales.mandarimcraft.core.ToneCheck;
import com.tales.mandarimcraft.net.Payloads;

/** O que o jogador já sabe: as palavras deste mundo, como o servidor mandou por último, e como andam os tons dele. Só na thread do jogo. */
public final class Progresso {
    private Progresso() {}

    /** a última mensagem do servidor; null = fora de um mundo, ou o servidor não tem o mod */
    static Payloads.Progress world;

    static boolean known() { return world != null; }
    /** o mod está ligado neste mundo (/mandarim comecar) */
    static boolean active() { return known() && world.active(); }
    static boolean isLearned(String key) { return known() && world.learned().containsKey(key); }
    /** o degrau da revisão: cada acerto sobe um e cada erro desce um */
    static int stage(String key) { return known() ? world.learned().getOrDefault(key, 0) : 0; }
    static boolean isMastered(String key) { return stage(key) >= Rules.MASTERED_STAGE; }
    static int fails(String key) { return known() ? world.fails().getOrDefault(key, 0) : 0; }
    static int learnedCount() { return known() ? world.learned().size() : 0; }
    static int masteredCount() { return known() ? (int) world.learned().values().stream().filter(s -> s >= Rules.MASTERED_STAGE).count() : 0; }

    /** a conta dos tons olha só as últimas falas: passando disto, o que é antigo pesa metade */
    private static final int WINDOW = 40, ENOUGH = 5;

    static void judged(ToneCheck.Result r) {
        ClientConfig k = ClientConfig.get();
        for (ToneCheck.SylResult s : r.syls()) {
            if (!s.checked() || s.unmeasured()) continue;
            int t = s.expected();
            if (k.toneSeen[t] >= WINDOW) { k.toneSeen[t] /= 2; k.toneRight[t] /= 2; }
            k.toneSeen[t]++;
            if (s.ok()) k.toneRight[t]++;
        }
        k.save();
    }

    /** de 0 a 100: quanto deste tom (1 a 4) sai certo ultimamente; -1 = ainda não dá para dizer */
    static int tone(int t) {
        ClientConfig k = ClientConfig.get();
        return k.toneSeen[t] < ENOUGH ? -1 : Math.round(100f * k.toneRight[t] / k.toneSeen[t]);
    }
}
