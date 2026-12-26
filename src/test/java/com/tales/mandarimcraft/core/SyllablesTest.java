package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** onde começa e acaba cada sílaba, com falas montadas quadro a quadro */
class SyllablesTest {
    private final double[] f = new double[400], rms = new double[400];
    private int n;

    private SyllablesTest silencio(int q) { for (int i = 0; i < q; i++) rms[n++] = 0.0005; return this; }
    /** som sem altura: consoante surda, ou a voz rachando no fundo do 3º tom */
    private SyllablesTest som(int q, double vol) { for (int i = 0; i < q; i++) rms[n++] = vol; return this; }
    /** voz que cresce e some, como uma sílaba */
    private SyllablesTest voz(int q) { for (int i = 0; i < q; i++) { f[n] = 180; rms[n++] = 0.02 + 0.18 * Math.sin(Math.PI * (i + 0.5) / q); } return this; }
    private int[][] divide(String py) { return Syllables.find(f, rms, -1, -1, Pinyin.parse(py), null).syl(); }

    @Test void pausasDesiguais() {
        // "gōng zuò… tái": quase sem pausa entre as duas primeiras, meio segundo antes da última
        silencio(10).voz(30).som(4, 0.01).voz(28).silencio(50).voz(26).silencio(20);
        assertArrayEquals(new int[][]{{10, 40}, {44, 72}, {122, 148}}, divide("gong1zuo4tai2"));
    }

    @Test void silabaBemMaisCompridaQueAOutra() {
        silencio(10).voz(14).silencio(8).voz(45).silencio(10);
        assertArrayEquals(new int[][]{{10, 24}, {32, 77}}, divide("yang2mao2"));
    }

    @Test void emendadasCortamNoValeDoVolume() {
        silencio(10).voz(26).voz(24).silencio(10);   // 羊毛 sem parar a voz: só o volume afunda no m
        int[][] c = divide("yang2mao2");
        assertEquals(36, c[0][1], 3); assertEquals(c[0][1], c[1][0]); assertEquals(60, c[1][1]);
    }

    @Test void vozRachadaNoFundoDoTerceiroTomNaoEhPausa() {
        silencio(10).voz(12).som(7, 0.05).voz(14).silencio(40).voz(28).silencio(10);   // "yǔ" com a voz falhando no meio, pausa, "máo"
        assertArrayEquals(new int[][]{{10, 43}, {83, 111}}, divide("yu3mao2"));
    }

    @Test void terceiroTomFinalTodoRouco() {
        // 胸甲: "xiōng" com voz, e "jiǎ" tão grave que só racha: há som, mas nenhuma altura
        silencio(10).som(8, 0.06).voz(30).silencio(6).som(6, 0.05).som(22, 0.08).silencio(15);
        Syllables.Split s = Syllables.find(f, rms, -1, -1, Pinyin.parse("xiong1jia3"), null);
        assertTrue(s.creaky()); assertArrayEquals(new int[]{18, 48}, s.syl()[0]); assertEquals(s.syl()[1][0], s.syl()[1][1]);
        // com outro tom no fim não vale: aí a voz não racha
        assertFalse(Syllables.find(f, rms, -1, -1, Pinyin.parse("xiong1jia4"), null).creaky());
    }

    /** quem respira depois da palavra não está rachando a voz no 3º tom: o sopro só conta se vier logo depois dela */
    @Test void respirarDepoisDaPalavraNaoEhVozRouca() {
        silencio(10).voz(26).silencio(6).voz(20).som(20, 0.08).silencio(15);
        assertTrue(Syllables.creakyTail(f, rms, 10, 62, -1));
        n = 62; silencio(14).som(30, 0.08).silencio(15);
        assertFalse(Syllables.creakyTail(f, rms, 10, 62, -1));
    }

    /** 绳子: o "zi" leve sai só soprado, e a subida toda é do "shéng" */
    @Test void silabaLeveSussurrada() {
        silencio(10).som(16, 0.15).voz(31).silencio(4).som(12, 0.04).som(10, 0.07).silencio(15);
        Syllables.Split s = Syllables.find(f, rms, -1, -1, Pinyin.parse("sheng2zi5"), null);
        assertTrue(s.creaky()); assertArrayEquals(new int[]{26, 57}, s.syl()[0]); assertEquals(s.syl()[1][0], s.syl()[1][1]);
        // uma sílaba com tom não sai assim
        assertFalse(Syllables.find(f, rms, -1, -1, Pinyin.parse("sheng2zi4"), null).creaky());
    }

    @Test void terceiroTomFinalComVozNaoEhRouco() {
        silencio(10).voz(28).silencio(6).voz(26).som(5, 0.03).silencio(15);
        Syllables.Split s = Syllables.find(f, rms, -1, -1, Pinyin.parse("jiang1guo3"), null);
        assertFalse(s.creaky()); assertArrayEquals(new int[][]{{10, 38}, {44, 70}}, s.syl());
    }

    @Test void oReconhecedorSoDeuAPrimeiraSilaba() {
        silencio(10).voz(20).silencio(45).voz(25).silencio(45).voz(22).silencio(10);
        int[][] c = Syllables.find(f, rms, 8, 33, Pinyin.parse("hei1yao4shi2"), null).syl();
        assertArrayEquals(new int[][]{{10, 30}, {75, 100}, {145, 167}}, c);
    }

    @Test void falouOutraCoisaAntes() {
        // o reconhecedor diz que a palavra é a segunda parte: o que veio antes não entra nela
        silencio(10).voz(25).silencio(8).voz(25).silencio(30).voz(24).silencio(6).voz(26).silencio(10);
        int[][] c = Syllables.find(f, rms, 95, 160, Pinyin.parse("ji1dan4"), null).syl();
        assertArrayEquals(new int[][]{{98, 122}, {128, 154}}, c);
    }

    @Test void semVoz() {
        silencio(50);
        assertArrayEquals(new int[][]{{0, 0}, {0, 0}}, divide("mu4tou5"));
        assertEquals(0, Syllables.voices(f, rms));
    }

    @Test void contaOsTrechosDeVoz() {
        silencio(10).voz(25).silencio(10).voz(25).silencio(10);
        assertEquals(2, Syllables.voices(f, rms));
        for (int i = 0; i < 8; i++) { f[n] = 90; rms[n++] = 0.004; }   // chiado que o medidor tomou por voz
        silencio(5); f[n] = 180; rms[n++] = 0.2; f[n] = 180; rms[n++] = 0.2; silencio(5);   // um estalo
        assertEquals(2, Syllables.voices(f, rms), "ruído fraco e estalo não são sílabas");
    }

    @Test void nuncaCaiComEntradaEstranha() {
        java.util.Random r = new java.util.Random(5);
        List<String> pys = List.of("ma1", "mu4tou5", "gong1zuo4tai2", "liu4shi2si4 gen1 mu4tou5");
        for (int t = 0; t < 400; t++) {
            int len = r.nextInt(160); double[] g = new double[len], v = new double[len];
            for (int i = 0; i < len; i++) { g[i] = r.nextInt(3) == 0 ? 0 : 80 + r.nextInt(300); v[i] = r.nextInt(5) == 0 ? 0 : r.nextDouble(); }
            List<Pinyin.Syl> s = Pinyin.parse(pys.get(t % 4)); int a = r.nextInt(200) - 20, b = a + r.nextInt(120);
            int[][] c = Syllables.find(g, v, r.nextBoolean() ? -1 : a, r.nextBoolean() ? -1 : b, s, null).syl();
            assertEquals(s.size(), c.length);
            for (int k = 0; k < c.length; k++) { assertTrue(c[k][0] <= c[k][1] && c[k][0] >= 0 && c[k][1] <= len); if (k > 0 && c[k][1] > c[k][0]) assertTrue(c[k][0] >= c[k - 1][1]); }
        }
    }
}
