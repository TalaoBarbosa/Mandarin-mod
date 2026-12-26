package com.tales.mandarimcraft.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** O que um jogador já aprendeu num mundo, do jeito que vai para o arquivo (os nomes dos campos são os do JSON). */
public final class Player {
    /** revisão espaçada de uma palavra aprendida */
    public static final class Review {
        public int stage = 0;      // o degrau: cada revisão certa sobe um e cada errada desce um; decide o intervalo até a próxima
        public int level = 1;      // dica da próxima: 0 pinyin inteiro, 1 sem as marcas de tom, 2 nada
        public long due = 0;       // quando vem a próxima, em playTicks
    }

    public boolean paused = true;          // começa pausado: só pergunta depois de /mandarim comecar
    public boolean started = false;
    public Map<String, Long> learned = new LinkedHashMap<>();     // palavra -> quando aprendeu
    public Map<String, Review> review = new HashMap<>();          // palavra aprendida -> a revisão dela
    public Map<String, Integer> fails = new HashMap<>();          // palavra -> quantas vezes errou
    public Map<String, Integer> streak = new HashMap<>();         // palavra nova -> erros seguidos
    public Map<String, Long> rest = new HashMap<>();              // palavra nova que errou -> descansa até este playTicks
    public Map<String, Map<String, Integer>> own = new HashMap<>(); // palavra -> item -> quantos já tinha: errar uma palavra nova não tira esses
    public Map<String, Integer> countLevel = new HashMap<>();     // palavra -> dica do "quantos você tem?": 0 tudo, 1 só o classificador, 2 nada
    public int countsRight = 0;                                   // quantas vezes acertou "quantos você tem?"
    public int itemsLost = 0;
    public int gapSeconds = Rules.GAP_SECONDS;                    // sossego entre duas perguntas (/mandarim ritmo)
    public long playTicks = 0;                                    // tempo jogado com o mod ligado: o relógio de tudo aqui
    public int countTicks = 0;                                    // tempo jogado desde a última pergunta de quantidade
    public long lastPeriodicTick = 0;                             // quando foi a última revisão
    public long lastAnswerTick = -1_000_000;                      // quando acabou a última pergunta
    /** own já conta itens; false = arquivo de antes disso (veja Rules.time) */
    public boolean counted;
    /** só nos arquivos antigos: palavras protegidas, sem dizer quantos itens */
    public Set<String> grace = new HashSet<>();

    /** campo apagado ou "null" no arquivo (editado à mão) não pode derrubar o servidor depois */
    public Player fix() {
        if (learned == null) learned = new LinkedHashMap<>();
        if (review == null) review = new HashMap<>();
        if (fails == null) fails = new HashMap<>();
        if (streak == null) streak = new HashMap<>();
        if (rest == null) rest = new HashMap<>();
        if (own == null) own = new HashMap<>();
        if (countLevel == null) countLevel = new HashMap<>();
        if (grace == null) grace = new HashSet<>();
        for (Map<?, ?> m : List.of(learned, review, fails, streak, rest, own, countLevel)) new ArrayList<>(m.entrySet()).forEach(e -> { if (e.getValue() == null) m.remove(e.getKey()); });
        own.values().forEach(m -> m.values().removeIf(Objects::isNull));
        gapSeconds = Math.max(Rules.GAP_MIN, Math.min(Rules.GAP_MAX, gapSeconds));
        return this;
    }
}
