package com.tales.mandarimcraft.core;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * As regras dos tons contra palavras ditas por nativos que não estão no mod, para ninguém ajustar as regras só para as
 * gravações do jogo. Quem mexer nas regras (ou nos números delas) vê aqui se melhorou ou piorou.
 *
 * nativos.bin.gz guarda só as medidas (altura, volume e periodicidade a cada 10 ms) de gravações do projeto audio-cmn
 * (Chen Wang, Yue Tan, Nicolas Vion, Hugo Pierre Lopez; CC BY-SA 4.0). As "graves" são as mesmas vozes, transpostas para
 * 125 Hz, a altura de quem tem a voz grossa.
 */
class TonsDeNativosTest {
    private record Fala(String zh, List<Pinyin.Syl> syls, int[] exp, Pitch.Track t) {}
    private static final String[] GRUPOS = {"palavras", "palavras, voz grave", "sílabas, outra pessoa", "sílabas, outra pessoa, voz grave"};
    private static final List<List<Fala>> FALAS = new ArrayList<>();

    @BeforeAll static void le() throws IOException {
        for (String g : GRUPOS) FALAS.add(new ArrayList<>());
        try (DataInputStream d = new DataInputStream(new GZIPInputStream(TonsDeNativosTest.class.getResourceAsStream("/nativos.bin.gz"), 1 << 16))) {
            for (int left = d.readUnsignedShort(); left > 0; left--) {
                int g = d.readUnsignedByte(); String zh = d.readUTF(); List<Pinyin.Syl> syls = Pinyin.parse(d.readUTF());
                Pitch.Track t = new Pitch.Track(d.readUnsignedShort());
                for (int i = 0; i < t.size(); i++) t.f0[i] = d.readUnsignedShort() / 20.0;
                for (int i = 0; i < t.size(); i++) { double r = d.readUnsignedByte() / 255.0; t.rms[i] = 0.2 * r * r; }
                for (int i = 0; i < t.size(); i++) t.ap[i] = d.readUnsignedByte() / 200.0;
                FALAS.get(g).add(new Fala(zh, syls, g < 2 ? Pinyin.expected(zh, syls) : new int[]{syls.get(0).tone()}, t));
            }
        }
    }

    private static boolean passa(Fala f, List<Pinyin.Syl> syls, int[] exp) {
        ToneCheck.Result r = ToneCheck.check(Pitch.clean(f.t), f.t.rms, -1, -1, null, syls, exp, 1.0);
        return r.ok() && (r.measured() > 0 || r.checked() == 0);
    }

    /** @param aceita % das palavras certas que têm de passar @param pega % das trocas de um tom que têm de ser pegas */
    private static void confere(int grupo, double aceita, double pega) {
        int ok = 0, pego = 0, trocas = 0; List<String> fora = new ArrayList<>();
        for (Fala f : FALAS.get(grupo)) {
            if (passa(f, f.syls, f.exp)) ok++; else fora.add(f.zh);
            for (int k = 0; k < f.exp.length; k++) for (int t = 1; t <= 4; t++) {
                if (f.exp[k] < 1 || f.exp[k] > 4 || t == f.exp[k]) continue;
                // a mesma fala, como se a palavra pedida tivesse outro tom aqui
                int[] exp = f.exp.clone(); exp[k] = t;
                List<Pinyin.Syl> syls = new ArrayList<>(f.syls); syls.set(k, new Pinyin.Syl(f.syls.get(k).base(), t));
                trocas++; if (!passa(f, syls, exp)) pego++;
            }
        }
        double a = 100.0 * ok / FALAS.get(grupo).size(), p = 100.0 * pego / trocas;
        System.out.printf("%s: %d falas, passam %.1f%%, tons trocados pegos %.1f%%%n", GRUPOS[grupo], FALAS.get(grupo).size(), a, p);
        assertTrue(a >= aceita, GRUPOS[grupo] + ": só passam " + a + "% das certas; ficaram fora " + fora);
        assertTrue(p >= pega, GRUPOS[grupo] + ": só " + p + "% dos tons trocados são pegos");
    }

    @Test void palavras() { confere(0, 94, 79); }
    @Test void palavrasComVozGrave() { confere(1, 91, 76); }
    @Test void silabasDeOutraPessoa() { confere(2, 85, 80); }
    @Test void silabasDeOutraPessoaComVozGrave() { confere(3, 85, 88); }
}
