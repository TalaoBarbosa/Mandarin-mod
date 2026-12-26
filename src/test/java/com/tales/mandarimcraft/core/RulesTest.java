package com.tales.mandarimcraft.core;

import com.google.gson.Gson;
import com.tales.mandarimcraft.core.Rules.Ask;
import com.tales.mandarimcraft.core.Rules.Kind;
import com.tales.mandarimcraft.core.Rules.Outcome;
import com.tales.mandarimcraft.core.Rules.Stack;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** as regras do jogo: o que se pergunta, quando, e quanto custa errar */
class RulesTest {
    private static final int MIN = 1200;
    private static Stack s(String word, int n) { return new Stack(word, "minecraft:" + word, n); }
    private static Stack s(String word, String item, int n) { return new Stack(word, item, n); }
    private static Player jogando() { Player p = new Player(); p.started = true; p.paused = false; return p; }
    /** já sabe estas palavras, com a 1ª revisão daqui a 10 min; sem perguntas de quantidade no meio do teste */
    private static Player sabe(String... words) { Player p = jogando(); p.countTicks = -1_000_000; for (String w : words) { p.learned.put(w, 1L); Player.Review r = new Player.Review(); r.due = 10 * MIN; p.review.put(w, r); } return p; }
    private static Ask pergunta(Player p, Stack... inv) { return Rules.next(p, List.of(inv), n -> 0); }
    private static void passa(Player p, int minutos) { Rules.time(p, minutos * MIN, List.of()); }

    @Test void itemNovoPerguntaNaHoraEErrarTiraAPilha() {
        Player p = jogando();
        Ask a = pergunta(p, s("shitou", 12));
        assertEquals(new Ask(Kind.NEW, "shitou", "minecraft:shitou", 12, 0, 12), a);
        Outcome o = Rules.answer(p, a, false, List.of(s("shitou", 12)));
        assertEquals(12, o.lose()); assertEquals(1, o.restMinutes()); assertEquals(1, p.fails.get("shitou"));
    }

    @Test void palavraErradaDescansaCadaVezMais() {
        Player p = jogando(); Stack mesa = s("gongzuotai", 1);
        for (int min : new int[]{1, 3, 6, 10, 10}) {
            Ask a = pergunta(p, mesa); assertNotNull(a);
            assertEquals(min, Rules.answer(p, a, false, List.of(mesa)).restMinutes());
            Rules.time(p, min * MIN - 20, List.of()); assertNull(pergunta(p, mesa), "ainda descansando");
            Rules.time(p, 20, List.of());
        }
        assertTrue(Rules.answer(p, pergunta(p, mesa), true, List.of(mesa)).lose() == 0 && p.learned.containsKey("gongzuotai"));
        assertTrue(p.streak.isEmpty() && p.rest.isEmpty());
    }

    @Test void enquantoUmaDescansaAsOutrasContinuam() {
        Player p = jogando(); Stack mesa = s("gongzuotai", 1), pau = s("gunzi", 4);
        Rules.answer(p, pergunta(p, mesa, pau), false, List.of(mesa, pau));
        Rules.time(p, 40 * 20, List.of()); assertEquals("gunzi", pergunta(p, mesa, pau).word());
        // descansada a mesa, vem antes a palavra que ele errou menos
        passa(p, 5); assertEquals("gunzi", pergunta(p, mesa, pau).word());
    }

    @Test void oItemNovoVemAntesDoQueEleJaCarregava() {
        Player p = jogando(); Stack terra = s("tu", 64), pao = s("mianbao", 8), pedra = s("shitou", 30), diamante = s("zuanshi", 2);
        Rules.protect(p, List.of(terra, pao, pedra));
        Ask a = pergunta(p, terra, pao, pedra, diamante);
        assertEquals("zuanshi", a.word()); assertEquals(2, a.stake());
        // mesmo se a palavra dele já saiu errada mais vezes que as outras
        Rules.answer(p, a, false, List.of(terra, pao, pedra, diamante)); passa(p, 5);
        assertEquals("zuanshi", pergunta(p, terra, pao, pedra, diamante).word());
        assertEquals("tu", pergunta(p, terra, pao, pedra).word());
    }

    @Test void sossegoEntreAsPerguntas() {
        Player p = jogando(); Stack a = s("tu", 5), b = s("hua", 1);
        Rules.answer(p, pergunta(p, a, b), true, List.of(a, b));
        Rules.time(p, 29 * 20, List.of()); assertNull(pergunta(p, a, b));
        Rules.time(p, 20, List.of()); assertEquals("hua", pergunta(p, a, b).word());
        p.gapSeconds = 5; Rules.answer(p, pergunta(p, a, b), true, List.of(a, b)); Stack c = s("cao", 1);
        Rules.time(p, 5 * 20, List.of()); assertEquals("cao", pergunta(p, a, b, c).word());
    }

    @Test void soSePerdeAPilhaPerguntada() {
        Player p = jogando(); List<Stack> inv = List.of(s("shitou", 3), s("shitou", 64), s("shitou", 64));
        Ask a = Rules.next(p, inv, n -> 0);
        assertEquals(64, a.stake()); assertEquals(64, Rules.answer(p, a, false, inv).lose());
        // três picaretas: só a perguntada
        Player q = jogando(); inv = List.of(s("gao", "iron_pickaxe", 1), s("gao", "diamond_pickaxe", 1), s("gao", "netherite_pickaxe", 1));
        a = Rules.next(q, inv, n -> 0);
        assertEquals("iron_pickaxe", a.item()); assertEquals(1, Rules.answer(q, a, false, inv).lose());
    }

    @Test void aPerguntaAcompanhaAPilhaAteAparecerNaTela() {
        Player p = jogando();
        Ask a = pergunta(p, s("shitou", 1));
        a = Rules.refresh(p, a, List.of(s("shitou", 40), s("shitou", 2)));
        assertEquals(40, a.stake());
        assertNull(Rules.refresh(p, a, List.of(s("tu", 9))), "o item saiu");
        Player q = sabe("muban"); q.countTicks = 20 * MIN;
        a = pergunta(q, s("muban", 64)); assertEquals(Kind.COUNT, a.kind());
        a = Rules.refresh(q, a, List.of(s("muban", 12), s("muban", 64))); assertEquals(64, a.count(), "a pilha sorteada continua lá");
        a = Rules.refresh(q, a, List.of(s("muban", 12))); assertEquals(12, a.count()); assertEquals(3, a.stake());
        a = Rules.refresh(q, a, List.of(s("muban", 64), s("muban", 13))); assertEquals(13, a.count(), "a que mudou de tamanho, não a maior");
        assertNull(Rules.refresh(q, a, List.of(s("muban", 1))), "um só não se conta");
    }

    @Test void oQueEleJaTinhaNaoSePerdePorMaisQueErre() {
        Player p = jogando(); List<Stack> tinha = List.of(s("zuanshi", 30), s("mutou", 64), s("gao", "diamond_pickaxe", 1));
        Rules.protect(p, tinha);
        for (int i = 0; i < 8; i++) {
            passa(p, 11);
            Ask a = Rules.next(p, tinha, n -> 0); assertEquals(0, a.stake());
            Outcome o = Rules.answer(p, a, false, tinha); assertTrue(o.kept()); assertEquals(0, o.lose());
        }
        // o que veio depois se perde, até onde era novo
        Player q = jogando(); Rules.protect(q, List.of(s("mutou", 30)));
        Ask a = pergunta(q, s("mutou", 42)); assertEquals(12, a.stake());
        assertEquals(12, Rules.answer(q, a, false, List.of(s("mutou", 42))).lose());
        // gastou parte enquanto falava: o que era dele continua protegido
        Player r = jogando(); Rules.protect(r, List.of(s("mutou", 30))); a = pergunta(r, s("mutou", 42));
        assertEquals(5, Rules.answer(r, a, false, List.of(s("mutou", 35))).lose());
        // com uma picareta protegida e outra nova, pergunta a que vale alguma coisa
        Player t = jogando(); Rules.protect(t, List.of(s("gao", "iron_pickaxe", 1)));
        assertEquals("diamond_pickaxe", pergunta(t, s("gao", "iron_pickaxe", 1), s("gao", "diamond_pickaxe", 1)).item());
    }

    /** ele já tinha uma espada encantada e achou outra: não dá para saber qual é a nova, e nenhuma sai. A comum que achou, sim */
    @Test void encantadoIgualAoQueEleJaTinhaNaoEntraEmJogo() {
        Stack encantada = new Stack("jian", "diamond_sword", 1, true), comum = s("jian", "diamond_sword", 1);
        Player p = jogando(); Rules.protect(p, List.of(encantada));
        assertEquals(0, pergunta(p, encantada, encantada).stake());
        Player q = jogando(); Rules.protect(q, List.of(encantada));
        assertEquals(1, pergunta(q, encantada, comum).stake());
        assertEquals(1, pergunta(jogando(), encantada).stake(), "sem nenhuma de antes, a encantada que ele achou vale");
    }

    @Test void oQueEleJaTinhaContinuaProtegidoDepoisDeAprender() {
        Stack dela = s("gao", "diamond_pickaxe", 1);
        // aprendeu, errou a revisão e a palavra voltou a ser nova: a picareta de antes do mod não entra em jogo
        Player p = jogando(); p.countTicks = -1_000_000; Rules.protect(p, List.of(dela));
        Rules.answer(p, pergunta(p, dela), true, List.of(dela)); passa(p, 11);
        assertTrue(Rules.answer(p, pergunta(p, dela), false, List.of(dela)).newAgain()); passa(p, 1);
        Ask a = pergunta(p, dela); assertEquals(Kind.NEW, a.kind()); assertEquals(0, a.stake());
        // já sabia a palavra quando ligou o mod: vale o mesmo
        Player q = sabe("gao"); Rules.protect(q, List.of(dela)); passa(q, 11);
        Rules.answer(q, pergunta(q, dela), false, List.of(dela)); passa(q, 1);
        assertEquals(0, pergunta(q, dela).stake());
    }

    /** ouro bruto e barra são a mesma palavra (金子): derreter o que já era dele não põe nada em jogo */
    @Test void oQueMudaDeItemSemMudarDePalavraContinuaDele() {
        Player p = jogando(); Rules.protect(p, List.of(s("jinzi", "raw_gold", 20)));
        Ask a = pergunta(p, s("jinzi", "gold_ingot", 20)); assertEquals(0, a.stake());
        assertEquals(0, Rules.answer(p, a, false, List.of(s("jinzi", "gold_ingot", 20))).lose()); passa(p, 2);
        // cinco barras novas ao lado do ouro de antes: só elas
        a = pergunta(p, s("jinzi", "raw_gold", 20), s("jinzi", "gold_ingot", 5)); assertEquals("gold_ingot", a.item()); assertEquals(5, a.stake());
        // um item de antes não protege uma pilha nova de outro item com a mesma palavra
        Player q = jogando(); Rules.protect(q, List.of(s("mutou", "oak_log", 1)));
        assertEquals(64, pergunta(q, s("mutou", "oak_log", 1), s("mutou", "birch_log", 64)).stake());
        // o que vira outra palavra é item novo
        assertEquals(20, pergunta(q, s("niupai", "cooked_beef", 20)).stake());
    }

    @Test void arquivoAntigoContinuaProtegido() {
        Player p = new Gson().fromJson("{\"paused\":false,\"started\":true,\"grace\":[\"zuanshi\"],\"learned\":{\"tu\":5},\"playTicks\":4000,\"review\":{\"tu\":{\"stage\":2,\"level\":1,\"due\":9000},\"hua\":null}}", Player.class).fix();
        List<Stack> inv = List.of(s("zuanshi", 30));
        Rules.time(p, 5, inv);
        assertTrue(p.grace.isEmpty()); assertEquals(2, p.review.get("tu").stage); assertFalse(p.review.containsKey("hua"));
        assertEquals(0, Rules.next(p, inv, n -> 0).stake()); assertEquals(Rules.GAP_SECONDS, p.gapSeconds);
        // estava pausado: "continuar" já protege, e a lista antiga não conta os mesmos itens outra vez
        Player q = new Gson().fromJson("{\"started\":true,\"grace\":[\"zuanshi\"]}", Player.class).fix();
        Rules.protect(q, inv); Rules.time(q, 5, inv);
        assertEquals(10, pergunta(q, s("zuanshi", 40)).stake());
        // o barril era 箱子, que ele já sabia, e na versão nova é 桶: os que ele carrega ao trocar de versão não entram em jogo
        Player b = new Gson().fromJson("{\"paused\":false,\"started\":true,\"learned\":{\"xiangzi\":5},\"playTicks\":4000}", Player.class).fix();
        Stack barris = s("tong_balde", "barrel", 16);
        Rules.time(b, 5, List.of(barris));
        assertEquals(0, pergunta(b, barris).stake()); assertEquals(4, pergunta(b, s("tong_balde", "barrel", 20)).stake());
        Rules.time(b, 5, List.of(s("tong_balde", "barrel", 20))); assertEquals(4, pergunta(b, s("tong_balde", "barrel", 20)).stake(), "só protege uma vez");
    }

    @Test void revisaoCobraUmQuartoEFicaMaisDificilSoQuandoAcerta() {
        Player p = sabe("shitou"); List<Stack> inv = List.of(s("shitou", 1), s("shitou", 64), s("shitou", 64));
        passa(p, 11);
        Ask a = Rules.next(p, inv, n -> 0);
        assertEquals(new Ask(Kind.REVIEW, "shitou", "minecraft:shitou", 64, 1, 16), a, "vale a pilha maior, não a pedra solta");
        Rules.answer(p, a, true, inv); assertEquals(2, p.review.get("shitou").level); assertEquals(1, p.review.get("shitou").stage);
        passa(p, 29); assertNull(Rules.next(p, inv, n -> 0));
        passa(p, 1); a = Rules.next(p, inv, n -> 0);
        assertEquals(16, Rules.answer(p, a, false, inv).lose()); assertEquals(1, p.review.get("shitou").level); assertEquals(0, p.review.get("shitou").stage);
        assertTrue(p.learned.containsKey("shitou"));
    }

    @Test void ferramentaErradaNaRevisaoVoltaASerPalavraNova() {
        Player p = sabe("gao"); Stack f = s("gao", "diamond_pickaxe", 1); passa(p, 11);
        Outcome o = Rules.answer(p, pergunta(p, f), false, List.of(f));
        assertTrue(o.newAgain()); assertEquals(0, o.lose()); assertFalse(p.learned.containsKey("gao"));
        passa(p, 1); Ask a = pergunta(p, f); assertEquals(Kind.NEW, a.kind()); assertEquals(1, a.stake()); assertEquals(0, a.level());
    }

    @Test void tresRevisoesDominamECadaErroDescontaUma() {
        Player p = sabe("hua"); Stack f = s("hua", 5); boolean dominou = false;
        for (int min : new int[]{10, 30, 120}) { passa(p, min); Ask a = pergunta(p, f); assertEquals(Kind.REVIEW, a.kind()); assertFalse(dominou); dominou = Rules.answer(p, a, true, List.of(f)).mastered(); }
        assertTrue(dominou);
        Player q = sabe("hua"); int n = 0;
        for (boolean ok : new boolean[]{true, true, false, true, true}) { passa(q, 121); n++; dominou = Rules.answer(q, pergunta(q, f), ok, List.of(f)).mastered(); assertEquals(n == 5, dominou, "revisão " + n); }
    }

    @Test void quantidadeAcadaVinteMinutosEComecaPequena() {
        Player p = sabe("shitou", "tu", "hua"); p.countTicks = 0; p.review.values().forEach(r -> r.due = Long.MAX_VALUE);
        Stack[] inv = {s("shitou", 64), s("tu", 1), s("hua", 5)};
        passa(p, 19); assertNull(pergunta(p, inv));
        passa(p, 1); Ask a = pergunta(p, inv);
        assertEquals(new Ask(Kind.COUNT, "hua", "minecraft:hua", 5, 0, 2), a, "5 antes de 64 na primeira vez");
        assertEquals(2, Rules.answer(p, a, false, List.of(inv)).lose()); assertEquals(0, p.countLevel.get("hua"));
        passa(p, 19); assertNull(pergunta(p, inv)); passa(p, 1); assertEquals(Kind.COUNT, pergunta(p, inv).kind());
        // depois de acertar algumas, qualquer número serve
        p.countsRight = Rules.COUNT_EASY; assertEquals(64, pergunta(p, inv).count()); p.countsRight = 0;
        // sem número pequeno, pergunta o que tem; pilha de mod maior que 64 não
        assertEquals(64, pergunta(p, s("shitou", 64)).count()); assertNull(pergunta(p, s("shitou", 99)));
    }

    @Test void quantidadeERevisaoNaoFicamAtrasDasPalavrasNovas() {
        Player p = sabe("tu"); p.countTicks = 0; passa(p, 25);
        Stack nova = s("hua", 1), tem = s("tu", 8);
        Ask a = pergunta(p, nova, tem); assertEquals(Kind.COUNT, a.kind()); Rules.answer(p, a, true, List.of()); passa(p, 1);
        a = pergunta(p, nova, tem); assertEquals(Kind.REVIEW, a.kind()); Rules.answer(p, a, true, List.of()); passa(p, 1);
        assertEquals(Kind.NEW, pergunta(p, nova, tem).kind());
    }

    @Test void trazerPalavrasDeOutroMundo() {
        Player velho = sabe("mutou", "tu"); velho.review.get("mutou").stage = 4;
        Player novo = jogando(); novo.learned.put("tu", 1L);
        assertEquals(1, Rules.bring(novo, Rules.known(velho)));
        assertNull(pergunta(novo, s("mutou", 9)), "não vem como palavra nova");
        passa(novo, 10); Ask a = pergunta(novo, s("mutou", 9)); assertEquals(Kind.REVIEW, a.kind()); assertEquals(1, a.level()); assertEquals(3, novo.review.get("mutou").stage);
    }

    @Test void esquecerProtegeOQueEleTem() {
        Player p = sabe("tu"); List<Stack> inv = List.of(s("tu", 40));
        assertTrue(Rules.forget(p, "tu", inv)); assertFalse(Rules.forget(p, "hua", inv));
        assertEquals(0, Rules.next(p, inv, n -> 0).stake());
    }

    /**
     * Vinte horas de jogo de quem acerta metade das palavras novas e 75% das revisões, com 24 palavras na mão que vão
     * trocando: ninguém fica preso numa palavra, sobra tempo para jogar e o que se aprendeu volta em revisão.
     */
    @Test void vinteHorasDeJogo() {
        int perguntas1h = 0, seguidas = 0, semRevisao = 0, revisoes = 0, aprendidas = 0, dominadas = 0; final int jogos = 10;
        for (int g = 0; g < jogos; g++) {
            Random r = new Random(g); Player p = jogando(); Map<String, Integer> feitas = new HashMap<>();
            Map<String, Double> facil = new LinkedHashMap<>(); for (int i = 0; i < 115; i++) facil.put("w" + i, 0.15 + 0.8 * r.nextDouble());
            List<Stack> inv = new ArrayList<>(); String ultima = null; int seq = 0;
            for (int t = 0; t < 20 * 60 * 60; t += 5) {   // de 5 em 5 segundos
                if (t % 60 == 0) { int conhece = Math.min(115, 8 + t / 240); Stack novo = s("w" + r.nextInt(conhece), 1 + r.nextInt(64)); inv.removeIf(x -> x.word().equals(novo.word())); inv.add(novo); while (inv.size() > 24) inv.remove(r.nextInt(inv.size())); }
                Rules.time(p, 100, inv); Ask a = Rules.next(p, inv, r::nextInt); if (a == null) continue;
                if (t < 3600) perguntas1h++;
                seq = a.word().equals(ultima) ? seq + 1 : 1; ultima = a.word(); seguidas = Math.max(seguidas, seq);
                boolean ok = r.nextDouble() < (a.kind() == Kind.NEW ? facil.get(a.word()) : 0.75);
                if (a.kind() == Kind.REVIEW) feitas.merge(a.word(), 1, Integer::sum);
                Outcome o = Rules.answer(p, a, ok, inv);
                if (o.lose() > 0) { for (int i = 0; i < inv.size(); i++) if (inv.get(i).item().equals(a.item())) { Stack x = inv.get(i); inv.set(i, s(x.word(), x.count() - o.lose())); if (inv.get(i).count() <= 0) inv.remove(i); break; } }
            }
            aprendidas += p.learned.size(); revisoes += feitas.values().stream().mapToInt(Integer::intValue).sum();
            for (String w : p.learned.keySet()) { if (!feitas.containsKey(w)) semRevisao++; if (p.review.get(w).stage >= Rules.MASTERED_STAGE) dominadas++; }
        }
        System.out.printf("20 h de jogo: %.0f perguntas na 1ª hora, %.0f palavras aprendidas, %.0f revisões, %.1f palavras nunca revisadas, %.0f dominadas, mesma palavra no máximo %d vezes seguidas%n",
                perguntas1h / (double) jogos, aprendidas / (double) jogos, revisoes / (double) jogos, semRevisao / (double) jogos, dominadas / (double) jogos, seguidas);
        assertTrue(perguntas1h / jogos <= 75, "perguntas na 1ª hora"); assertTrue(seguidas <= 4);
        assertTrue(semRevisao <= 0.05 * aprendidas, "nunca revisadas"); assertTrue(dominadas >= 0.25 * aprendidas, "dominadas");
    }
}
