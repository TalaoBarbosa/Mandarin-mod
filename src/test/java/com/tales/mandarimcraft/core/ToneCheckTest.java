package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.tales.mandarimcraft.core.Vozes.silaba;
import static org.junit.jupiter.api.Assertions.*;

/** o julgamento dos tons com curvas sintéticas: forma, altura relativa, e que falar grave ou gritando não muda nada */
class ToneCheckTest {
    /** junta as sílabas com 6 quadros sem voz entre elas (e nas pontas) */
    private static double[][] palavra(double[]... syls) {
        List<Double> f = new ArrayList<>(), r = new ArrayList<>();
        for (int i = 0; i < 6; i++) { f.add(0.0); r.add(0.001); }
        for (double[] s : syls) { for (double x : s) { f.add(x); r.add(0.2); } for (int i = 0; i < 6; i++) { f.add(0.0); r.add(0.001); } }
        return new double[][]{f.stream().mapToDouble(Double::doubleValue).toArray(), r.stream().mapToDouble(Double::doubleValue).toArray()};
    }
    private static ToneCheck.Result run(String py, double[]... syls) {
        double[][] w = palavra(syls); List<Pinyin.Syl> s = Pinyin.parse(py); int[] exp = new int[s.size()];
        for (int i = 0; i < exp.length; i++) exp[i] = s.get(i).tone();
        return ToneCheck.check(w[0], w[1], -1, -1, null, s, exp, 1.0);
    }
    // uma sílaba como os nativos fazem, em volta de qualquer altura
    private static double[] reta(double b) { return silaba(b, 30, 0, 0.1, 0, -0.1, 0); }
    private static double[] sobe(double b) { return silaba(b, 30, -4.0, -4.3, -4.4, -4.1, -3.4, -1.9, 0.4, 2.4, 3.6); }
    private static double[] desceESobe(double b) { return silaba(b, 40, -0.8, -3.0, -4.7, -5.6, -6.1, -6.0, -5.1, -2.6, -0.6); }
    private static double[] cai(double b) { return silaba(b, 22, 4.2, 3.9, 3.4, 2.4, 1.5, 0.2, -0.9, -1.4, -1.9); }

    @Test void umaSilabaEmQualquerAltura() {
        String[] nomes = {"reta", "sobe", "desce e sobe", "cai"};
        for (double b : new double[]{95, 135, 210, 320}) {   // grave, normal, gritando, voz aguda
            double[][] falas = {reta(b), sobe(b), desceESobe(b), cai(b)};
            for (int disse = 1; disse <= 4; disse++) for (int pediu = 1; pediu <= 4; pediu++) {
                ToneCheck.Result r = run("ma" + pediu, falas[disse - 1]);
                assertEquals(disse == pediu, r.ok(), "a " + (int) b + " Hz, curva que " + nomes[disse - 1] + ", pedido tom " + pediu + ": " + r.summary());
            }
        }
    }

    @Test void duasSilabas() {
        for (double b : new double[]{95, 135, 210}) {
            ToneCheck.Result ok = run("ji1dan4", silaba(b, 28, 3.9, 4, 4, 4, 3.9), silaba(b, 26, 2.4, 2.4, 2, 0.3, -1.4));
            assertTrue(ok.ok(), ok.summary() + " | " + ok.detail());
            ToneCheck.Result baixo = run("ji1dan4", silaba(b, 28, -6, -6, -6, -6, -6), silaba(b, 26, 3, 2.8, 2, 0, -2));
            assertFalse(baixo.syls().get(0).ok(), "1º tom 9 semitons abaixo da outra sílaba: " + baixo.summary());
            ToneCheck.Result sobe = run("ji1dan4", silaba(b, 28, 4, 4, 4, 4, 4), silaba(b, 26, -3, -3, -2, 1, 3));
            assertFalse(sobe.syls().get(1).ok(), "4º tom que sobe: " + sobe.summary());
        }
    }

    @Test void neutroNaoEhConferido() {
        ToneCheck.Result r = run("mu4tou5", cai(135), silaba(135, 14, -4, -4.5, -5));
        assertTrue(r.ok(), r.summary()); assertEquals(1, r.checked()); assertFalse(r.syls().get(1).checked());
    }

    /** a sílaba leve não reprova, mas mostra onde ficou a primeira, que sozinha não tem com que se comparar */
    @Test void aSilabaLeveMostraAAltura() {
        ToneCheck.Result certo = run("mu4tou5", cai(135), silaba(135, 14, -4, -4.5, -5));
        assertEquals(ToneCheck.Grade.NONE, certo.syls().get(1).grade());
        ToneCheck.Result alta = run("mu4tou5", cai(135), silaba(135, 20, 6, 5.5, 5.5));
        assertTrue(alta.ok(), "passa, com aviso: " + alta.summary()); assertEquals(ToneCheck.Grade.ROUGH, alta.syls().get(1).grade());
        assertEquals(List.of("é leve: curto e mais grave que mù"), Advice.tones(alta).stream().filter(l -> l.syl().equals("tou")).map(Advice.Line::text).toList());
        // 种子: depois de um 3º tom, baixo, a leve sobe um pouco
        assertTrue(run("zhong3zi5", silaba(135, 26, -2, -3, -4, -5, -5), silaba(135, 14, -2, -2)).ok());
        ToneCheck.Result agudo = run("zhong3zi5", silaba(135, 26, 3, 2, 1, 0, -0.5), silaba(135, 14, -5, -6));
        assertFalse(agudo.ok(), "a leve 7 semitons abaixo: o 3º tom não ficou baixo. " + agudo.summary());
    }

    /** nos nativos o 2º tom sozinho desce um pouco e sobe bem acima de onde começou; o 3º desce fundo e volta só até o começo */
    @Test void segundoTomQueDesceUmPoucoAntesDeSubir() {
        for (double b : new double[]{95, 135, 210}) {
            ToneCheck.Result r = run("yan2", silaba(b, 40, -0.6, -2.1, -3.0, -3.7, -4.0, -3.5, -1.8, 0.8, 3.6));
            assertTrue(r.ok(), r.summary() + " | " + r.detail()); assertFalse(run("yan2", desceESobe(b)).ok());
            assertFalse(run("yan2", silaba(b, 40, 0, -2, -3.5, -4.5, -5, -4.8, -4, -2.5, -1)).ok());
            // no meio do caminho entre os dois: passa como 2º, mas amarelo
            ToneCheck.Result meio = run("yan2", silaba(b, 40, 0, -2, -3.5, -4.5, -5, -4.5, -3, -0.5, 1));
            assertNotEquals(ToneCheck.Grade.GOOD, meio.syls().get(0).grade()); assertEquals(3, meio.syls().get(0).rival(), meio.detail());
        }
    }

    /** 金苹果: depois de um 1º tom o 2º começa baixo, e mesmo assim sobe */
    @Test void segundoTomQueComecaBaixoESobe() {
        for (double b : new double[]{95, 135, 210}) {
            ToneCheck.Result r = run("tian1tang2", silaba(b, 28, 4, 4, 4, 4, 4), silaba(b, 30, -5, -6, -6, -5.5, -4.5, -3, -1));
            assertTrue(r.ok(), r.summary() + " | " + r.detail());
        }
    }

    /** a voz desce sozinha ao longo da frase: quatro 1ºs tons, cada um um pouco mais grave, estão todos certos e aparecem na mesma altura */
    @Test void aQuedaNaturalDaFraseNaoEhErro() {
        double d = ToneCheck.DECLINE;
        ToneCheck.Result r = run("san1san1san1san1", silaba(200, 22, 1.5 * d, 1.5 * d), silaba(200, 22, d / 2, d / 2), silaba(200, 22, -d / 2, -d / 2), silaba(200, 22, -1.5 * d, -1.5 * d));
        assertTrue(r.ok(), r.summary());
        for (ToneCheck.SylResult s : r.syls()) assertEquals(r.syls().get(0).curve()[10], s.curve()[10], 0.2);
        double soma = 0; for (int k = 0; k < 7; k++) soma += ToneCheck.decline(k, 7);
        assertEquals(0, soma, 1e-9); assertEquals(ToneCheck.DECLINE_MAX, ToneCheck.decline(0, 7) - ToneCheck.decline(6, 7), 1e-9); assertEquals(0, ToneCheck.decline(0, 1));
    }

    /** 火药: no meio da palavra o 3º tom é baixo e quase reto, e isso está limpo, não "por pouco" */
    @Test void terceiroTomBaixoERetoNoMeioNaoFicaAmarelo() {
        ToneCheck.Result r = run("huo3yao4", silaba(135, 26, -3.5, -4.5, -5, -5, -5), cai(135));
        assertEquals(ToneCheck.Grade.GOOD, r.syls().get(0).grade(), r.summary());
    }

    /** o 3º tom que racha no fundo não tem altura que se meça, e está certo */
    @Test void terceiroTomFinalRouco() {
        double[] f = Vozes.junta(Vozes.silencio(6), silaba(135, 28, 4, 4), Vozes.silencio(50)), rms = new double[f.length];
        for (int i = 0; i < f.length; i++) rms[i] = f[i] > 0 ? 0.2 : i >= 38 && i < 64 ? 0.08 : 0.001;
        ToneCheck.Result r = ToneCheck.check(f, rms, -1, -1, null, Pinyin.parse("xiong1jia3"), new int[]{1, 3}, 1.0);
        assertTrue(r.ok(), r.summary()); assertEquals(2, r.measured()); assertEquals(ToneCheck.Grade.GOOD, r.syls().get(1).grade());
    }

    /** quem fala sílaba por sílaba faz o 3º tom inteiro no fim da palavra (desce e sobe), e está certo; e o 2º no lugar dele continua errado */
    @Test void terceiroTomInteiroNoFim() {
        for (double b : new double[]{95, 135, 210}) {
            ToneCheck.Result r = run("yao4shui3", cai(b), desceESobe(b));
            assertTrue(r.ok(), r.summary() + " | " + r.detail());
            assertFalse(run("yao4shui3", cai(b), sobe(b)).ok()); assertFalse(run("di4tu2", cai(b), desceESobe(b)).ok());
        }
    }

    /** a voz de quem não faz tom nenhum não passa por 2º nem por 4º, em altura nenhuma */
    @Test void vozSemTomNenhum() {
        for (double h : new double[]{-4, 0, 4}) {
            ToneCheck.Result sobe = run("shi2tou5", silaba(135, 28, h, h - 0.3), silaba(135, 14, -1, -2)), cai = run("mu4tou5", silaba(135, 28, h, h - 0.3), silaba(135, 14, -1, -2));
            assertEquals("não subiu", sobe.syls().get(0).rival() == 0 ? sobe.syls().get(0).why() : "não subiu", sobe.summary());
            assertFalse(sobe.ok(), "2º reto a " + h + ": " + sobe.detail()); assertFalse(cai.ok(), "4º reto a " + h + ": " + cai.detail());
        }
    }

    /** entre o 2º tom e a voz reta há um ponto em que ele deixa de passar: logo depois dele é "por pouco"; mais longe, não */
    @Test void logoDepoisDoLimiteEhPorPouco() {
        boolean passou = false, pouco = false, errou = false;
        for (double k = 1; k >= 0; k -= 0.01) {
            double[] c = {-4.0, -4.3, -4.4, -4.1, -3.4, -1.9, 0.4, 2.4, 3.6}; for (int i = 0; i < c.length; i++) c[i] *= k;
            ToneCheck.Result r = run("yan2", silaba(135, 30, c));
            if (r.ok()) { assertFalse(pouco || errou, "voltou a passar"); assertFalse(r.near()); passou = true; }
            else if (r.near()) { assertTrue(passou); assertFalse(errou, "voltou a ser por pouco"); pouco = true; }
            else { assertTrue(pouco, "pulou o por pouco"); errou = true; }
        }
        assertTrue(errou);
    }

    @Test void semVozParaMedirNaoEhAcerto() {
        ToneCheck.Result r = run("ma1", silaba(135, 3, 0, 0));
        assertEquals(1, r.checked()); assertEquals(0, r.measured()); assertTrue(r.syls().get(0).unmeasured());
        assertFalse(Judge.Verdict.said("妈", null, null, null, r).pass(), "sílaba sem medida não pode passar de graça");
    }

    @Test void moldesParaDesenhar() {
        assertEquals(ToneCheck.shape(1, 0, 0), ToneCheck.shape(1, 0, 1), 1);
        assertTrue(ToneCheck.shape(2, 0, 1) - ToneCheck.shape(2, 0, 0.3) > 6);
        assertTrue(ToneCheck.shape(3, 0, 0.5) < ToneCheck.shape(3, 0, 0) - 3 && ToneCheck.shape(3, 0, 1) > ToneCheck.shape(3, 0, 0.5) + 4);
        assertTrue(ToneCheck.shape(4, 0, 0) - ToneCheck.shape(4, 0, 1) > 5);
        assertTrue(Double.isNaN(ToneCheck.shape(5, 1, 0.5)) && Double.isNaN(ToneCheck.shape(0, 1, 0.5)));
        assertEquals(0, ToneCheck.pos(0, 1)); assertEquals(1, ToneCheck.pos(1, 2)); assertEquals(2, ToneCheck.pos(0, 2));
    }
}
