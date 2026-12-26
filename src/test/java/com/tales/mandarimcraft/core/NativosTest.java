package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.SpeechEngine.Heard;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * O caminho inteiro do jogo (reconhecedor de verdade + tons) com as pronúncias nativas que vêm no mod. Se uma mudança
 * piorar o julgamento, ou se o reconhecedor parar de entender chinês (já aconteceu, só no Windows, por causa da
 * codificação do texto), isto quebra antes de chegar em quem joga.
 */
class NativosTest {
    @TempDir static Path dir;
    static SpeechEngine engine;
    static final Lexicon LEX = Vozes.lexicon();

    @BeforeAll static void modelo() throws Exception {
        try (InputStream in = NativosTest.class.getResourceAsStream("/mandarimcraft/model.zip")) {
            // no GitHub o modelo é baixado antes; em casa, sem ele, estes testes são pulados
            if (in == null) { assertNull(System.getenv("CI"), "no CI o model.zip tem que estar lá"); Assumptions.abort("sem model.zip"); }
            ZipInputStream z = new ZipInputStream(in);
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                Path out = dir.resolve(e.getName()).normalize(); assertTrue(out.startsWith(dir));
                if (e.isDirectory()) Files.createDirectories(out); else { Files.createDirectories(out.getParent()); Files.copy(z, out); }
            }
        }
        try (var s = Files.list(dir)) { engine = new SpeechEngine(s.filter(Files::isDirectory).findFirst().orElseThrow()); }
    }

    @AfterAll static void fecha() { if (engine != null) engine.close(); }

    record Fala(Word w, float[] audio, List<Heard> hs, Pitch.Track track) {
        Judge.Verdict julga(Word pedida) throws Exception { return Judge.word(pedida, LEX.allForms(), hs, engine.ear(audio), track, 1.0); }
        int silabas() { return Pinyin.parse(w.py).size(); }
    }

    /** faz a conta para todas as palavras, em paralelo, na ordem do vocabulário */
    private static <T> List<T> paraTodas(java.util.function.Predicate<Word> quais, Conta<T> c) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors()));
        try {
            List<Future<T>> fs = new ArrayList<>();
            for (Word w : LEX.all()) if (quais.test(w)) fs.add(ex.submit(() -> c.de(w)));
            List<T> out = new ArrayList<>(); for (Future<T> f : fs) out.add(f.get()); return out;
        } finally { ex.shutdown(); }
    }
    interface Conta<T> { T de(Word w) throws Exception; }

    private static Fala ouve(Word w, float[] x) throws Exception { return new Fala(w, x, engine.recognize(x, Grammar.forWord(LEX.all(), w), Judge.NBEST), Pitch.yin(x)); }

    private static List<Fala> normais;
    private static synchronized List<Fala> normais() throws Exception { if (normais == null) normais = paraTodas(w -> true, w -> ouve(w, Vozes.nativa(w.key))); return normais; }

    private static void confere(String nome, List<Fala> falas, double minSilabas, double minTons) throws Exception {
        int n = 0, sil = 0, ok = 0, metade = 0; List<String> ruins = new ArrayList<>();
        for (Fala f : falas) {
            Judge.Verdict v = f.julga(f.w); n++;
            if (v.syllablesOk()) sil++;
            if (v.outcome() == Judge.Outcome.HALF) metade++;
            if (v.pass()) ok++; else ruins.add(f.w + " → " + (v.outcome() == Judge.Outcome.HALF ? "só ouviu " + v.note() : v.syllablesOk() ? v.tones().summary() : "ouviu '" + v.heard() + "'"));
        }
        System.out.printf("%s: %d palavras, sílabas certas %.0f%%, passou com os tons %.0f%%%n  %s%n", nome, n, 100.0 * sil / n, 100.0 * ok / n, String.join("\n  ", ruins));
        assertTrue(metade <= 1, nome + ": palavras inteiras tomadas por metade: " + metade);
        assertTrue(sil >= minSilabas * n, nome + ", sílabas: " + sil + " de " + n); assertTrue(ok >= minTons * n, nome + ", com os tons: " + ok + " de " + n);
    }

    @Test void nativosPassam() throws Exception { confere("voz normal", normais(), 0.95, 0.90); }
    @Test void nativosPassamFalandoBaixo() throws Exception { confere("voz baixa", paraTodas(w -> true, w -> ouve(w, Vozes.baixa(Vozes.nativa(w.key)))), 0.90, 0.84); }
    /** quem está aprendendo para para pensar entre as sílabas: "gōng zuò… tái" */
    @Test void nativosPassamComPausas() throws Exception {
        confere("com pausas", paraTodas(w -> Pinyin.parse(w.py).size() > 1, w -> ouve(w, Vozes.comPausas(w, Vozes.nativa(w.key), 15, 45, w.key.hashCode()))), 0.93, 0.88);
    }

    /** quem ainda está lembrando a palavra para meio segundo entre as sílabas */
    @Test void nativosPassamComPausasCompridas() throws Exception {
        List<Vivo> vs = paraTodas(w -> Pinyin.parse(w.py).size() > 1, w -> {
            float[] x = Vozes.comPausas(w, Vozes.nativa(w.key), 45, 70, w.key.hashCode());
            return aoVivo(w, Arrays.copyOf(x, x.length + Pitch.SR));
        });
        int ok = 0; List<String> ruins = new ArrayList<>();
        for (Vivo v : vs) if (v.v.pass()) ok++; else ruins.add(v.w + " → " + v.v.outcome() + " '" + v.v.heard() + "' " + v.v.note() + (v.v.tones() == null ? "" : " " + v.v.tones().summary()) + " | tudo no fim: " + v.tudoNoFim.outcome());
        System.out.printf("pausas de 0,45 a 0,7 s: %d falas, passam %.0f%%%n  %s%n", vs.size(), 100.0 * ok / vs.size(), String.join("\n  ", ruins));
        assertTrue(ok >= 0.9 * vs.size(), "só passam " + ok + " de " + vs.size());
    }

    @Test void tomTrocadoEhPego() throws Exception {
        int n = 0, pego = 0;
        for (Fala f : normais()) {
            List<Pinyin.Syl> syls = Pinyin.parse(f.w.py); int[] exp = Pinyin.expected(f.w.zh, syls); double[] hz = Pitch.clean(f.track);
            for (int k = 0; k < exp.length; k++) if (exp[k] >= 1 && exp[k] <= 4) for (int t = 1; t <= 4; t++) if (t != exp[k]) {
                // como se a palavra pedida fosse outra, com este tom aqui
                int[] outro = exp.clone(); outro[k] = t; n++;
                List<Pinyin.Syl> pedidas = new ArrayList<>(syls); pedidas.set(k, new Pinyin.Syl(syls.get(k).base(), t));
                if (!ToneCheck.check(hz, f.track.rms, -1, -1, null, pedidas, outro, 1.0).ok()) pego++;
            }
        }
        System.out.printf("trocas de tom pegas: %.0f%% de %d%n", 100.0 * pego / n, n);
        assertTrue(pego >= 0.80 * n, pego + " de " + n);
    }

    /** dizer só o começo da palavra não vale: o reconhecedor, que espera a palavra, completa sozinho o que faltou */
    @Test void metadeDaPalavraNaoPassa() throws Exception {
        List<List<Judge.Verdict>> vs = paraTodas(w -> Pinyin.parse(w.py).size() > 1, w -> {
            List<Judge.Verdict> r = new ArrayList<>(); float[] x = Vozes.nativa(w.key);
            for (int k = 1; k < Pinyin.parse(w.py).size(); k++) r.add(ouve(w, Vozes.metade(w, x, k, k)).julga(w));
            return r;
        });
        int n = 0, passou = 0, metade = 0; List<String> quais = new ArrayList<>();
        for (List<Judge.Verdict> l : vs) for (Judge.Verdict v : l) { n++; if (v.outcome() == Judge.Outcome.HALF) metade++; if (v.pass()) { passou++; quais.add(v.word().zh); } }
        System.out.printf("falou só o começo: %d vezes, percebeu %d, passou %d (%s)%n", n, metade, passou, String.join(" ", quais));
        assertTrue(passou <= 0.08 * n, passou + " de " + n + " passaram"); assertTrue(metade >= 0.55 * n, metade + " de " + n);
        // e repetir o começo ("mù… mù") também não: passavam 34 de 87
        List<Boolean> dobro = paraTodas(w -> Pinyin.parse(w.py).size() > 1, w -> { float[] m = Vozes.metade(w, Vozes.nativa(w.key), 1, 3); return ouve(w, Vozes.junta(m, m)).julga(w).pass(); });
        long duas = dobro.stream().filter(b -> b).count();
        System.out.printf("falou só o começo, duas vezes: passou %d de %d%n", duas, dobro.size());
        assertTrue(duas <= 0.08 * dobro.size(), duas + " de " + dobro.size());
    }

    @Test void barulhoNaoVira_palavra() throws Exception {
        Random r = new Random(11); List<Word> ws = new ArrayList<>(LEX.all());
        for (int i = 0; i < 12; i++) {
            float[] x = new float[16000 * 3]; double lp = 0; float amp = 0.002f * (1 << (i % 6));
            for (int k = 0; k < x.length; k++) { lp = 0.9 * lp + r.nextGaussian() * 0.4; x[k] = (float) (amp * (i % 2 == 0 ? r.nextGaussian() : lp)); }
            Word w = ws.get(r.nextInt(ws.size()));
            Judge.Verdict v = Judge.word(w, LEX.allForms(), engine.recognize(x, Grammar.forWord(LEX.all(), w), Judge.NBEST), engine.ear(x), Pitch.yin(x), 1.0);
            assertFalse(v.pass() || v.syllablesOk(), "barulho " + i + " virou " + w + ": " + v.heard());
        }
    }

    record Vivo(Word w, Judge.Verdict v, Judge.Verdict tudoNoFim, int msDepoisDaVoz) {}

    /** entrega o áudio de 20 em 20 ms, como o microfone, e chama a tentativa de 60 em 60 ms */
    private static Vivo aoVivo(Word w, float[] x) throws Exception {
        Recording rec = new Recording(); float[] b = new float[320];
        int fim = 0; double[] f = Pitch.clean(Pitch.yin(x)); for (int i = 0; i < f.length; i++) if (f[i] > 0) fim = i;
        try (Attempt a = new Attempt(engine, Question.word(LEX, w), rec, 1.0)) {
            Judge.Verdict v = null; int o = 0, passo = 0;
            while (v == null && o + 320 <= x.length) { System.arraycopy(x, o, b, 0, 320); rec.add(b, 320); o += 320; if (++passo % 3 == 0) v = a.step(false); }
            if (v == null) v = a.step(true);
            return new Vivo(w, v, ouve(w, x).julga(w), o / 16 - fim * 10);
        }
    }

    @Test void ouvirEnquantoFalaDaAMesmaResposta() throws Exception {
        for (boolean pausas : new boolean[]{false, true}) {
            List<Vivo> vs = paraTodas(w -> !pausas || Pinyin.parse(w.py).size() > 1, w -> {
                float[] x = Vozes.nativa(w.key); if (pausas) x = Vozes.comPausas(w, x, 20, 60, w.key.hashCode());
                return aoVivo(w, Arrays.copyOf(x, x.length + Pitch.SR));
            });
            int igual = 0, perdeu = 0; List<Integer> ms = new ArrayList<>(); List<String> dif = new ArrayList<>();
            for (Vivo v : vs) {
                if (v.v.outcome() == v.tudoNoFim.outcome()) igual++; else dif.add(v.w + ": " + v.v.outcome() + " (tudo no fim: " + v.tudoNoFim.outcome() + ")");
                if (v.tudoNoFim.pass() && !v.v.pass()) perdeu++;
                if (v.v.pass()) ms.add(v.msDepoisDaVoz);
            }
            ms.sort(null);
            System.out.printf("ao vivo%s: %d falas, mesma resposta em %d; acerto aparece %d ms depois da voz (90%%: %d ms) %s%n", pausas ? " com pausas" : "", vs.size(), igual, ms.get(ms.size() / 2), ms.get(ms.size() * 9 / 10), dif);
            assertTrue(igual >= vs.size() * 0.95, "mesma resposta: " + igual + " de " + vs.size()); assertTrue(perdeu <= 2, "acertos perdidos: " + perdeu);
            assertTrue(ms.get(ms.size() / 2) <= 450, "demora: " + ms.get(ms.size() / 2) + " ms");
        }
    }

    /** quem pensa 2,5 s antes de falar é julgado como quem fala na hora: o reconhecedor só começa a ouvir junto com a voz, e os tempos dele contam daí */
    @Test void demorarParaFalarNaoMudaNada() throws Exception {
        List<Vivo> vs = paraTodas(w -> true, w -> {
            float[] x = Vozes.nativa(w.key), y = new float[x.length + Pitch.SR * 7 / 2];
            System.arraycopy(x, 0, y, Pitch.SR * 5 / 2, x.length);
            return aoVivo(w, Vozes.ruido(y, 0.0005f, w.key.hashCode()));
        });
        int perdeu = 0; List<String> dif = new ArrayList<>();
        for (Vivo v : vs) {
            if (v.v.outcome() != v.tudoNoFim.outcome()) dif.add(v.w + ": " + v.v.outcome() + " (tudo no fim: " + v.tudoNoFim.outcome() + ")");
            if (v.tudoNoFim.pass() && !v.v.pass()) perdeu++;
        }
        System.out.printf("demorou para falar: %d falas, resposta diferente em %d %s%n", vs.size(), dif.size(), dif);
        assertTrue(dif.size() <= vs.size() * 0.05, "resposta diferente: " + dif.size() + " de " + vs.size()); assertTrue(perdeu <= 2, "acertos perdidos: " + perdeu);
    }

    /** quem está lembrando faz "hm…" ou "é…" antes, ou diz a palavra duas vezes: nada disso muda a resposta */
    @Test void somAntesOuPalavraRepetidaNaoAtrapalha() throws Exception {
        double[] hz = Vozes.silaba(140, 32, 0, -0.4, -1);
        float[] hum = Vozes.vogal(hz, 0.12f, new double[]{250}, new double[]{1100}), eh = Vozes.vogal(hz, 0.12f, new double[]{480}, new double[]{1900}, new double[]{2600});
        String[] nomes = {"hm…", "é…", "duas vezes"};
        for (int c = 0; c < 3; c++) {
            int caso = c;
            List<Vivo> vs = paraTodas(w -> true, w -> {
                float[] x = Vozes.nativa(w.key), antes = Vozes.junta(new float[4800], caso == 0 ? hum : caso == 1 ? eh : Vozes.fala(x));
                return aoVivo(w, Vozes.ruido(Vozes.junta(antes, new float[3200], Vozes.fala(x), new float[Pitch.SR * 3 / 2]), 0.0004f, w.key.hashCode()));
            });
            List<String> ruins = vs.stream().filter(v -> !v.v.pass()).map(v -> v.w + " " + v.v.outcome() + " " + (v.v.tones() == null ? v.v.heard() : v.v.tones().summary())).toList();
            System.out.printf("%s: passam %d de %d %s%n", nomes[c], vs.size() - ruins.size(), vs.size(), ruins);
            assertTrue(ruins.size() <= 0.06 * vs.size(), nomes[c] + ": " + ruins);
        }
    }

    /** o zumbido da tomada (ou a música do jogo) entrando no microfone tem altura, como a voz, mas não vira sílaba nas pausas */
    @Test void zumbidoNoMicrofoneNaoAtrapalha() throws Exception {
        List<Vivo> vs = paraTodas(w -> true, w -> {
            float[] x = Vozes.nativa(w.key);
            return aoVivo(w, Vozes.ruido(Vozes.zumbido(Arrays.copyOf(x, x.length + Pitch.SR), 60, -42), 0.0004f, w.key.hashCode()));
        });
        List<String> ruins = vs.stream().filter(v -> !v.v.pass()).map(v -> v.w + " " + v.v.outcome() + " " + (v.v.tones() == null ? v.v.heard() : v.v.tones().summary())).toList();
        System.out.printf("com zumbido: passam %d de %d %s%n", vs.size() - ruins.size(), vs.size(), ruins);
        assertTrue(ruins.size() <= 0.12 * vs.size(), ruins.toString());
    }

    /** só o "hm…", um chiado ou um sopro não gastam a tentativa: ou não é nada, ou não deu para entender */
    @Test void somQueNaoEhRespostaNaoGastaATentativa() throws Exception {
        List<String> gastou = new ArrayList<>(); int n = 0;
        List<List<Vivo>> r = paraTodas(w -> Pinyin.parse(w.py).size() > 1, w -> {
            float[] hum = Vozes.vogal(Vozes.silaba(140, 35, 0, -0.4, -1), 0.12f, new double[]{250}, new double[]{1100}), nada = new float[Pitch.SR * 2];
            return List.of(aoVivo(w, Vozes.ruido(Vozes.junta(new float[4800], hum, new float[Pitch.SR * 3 / 2]), 0.0004f, w.key.hashCode())), aoVivo(w, Vozes.ruido(nada, 0.004f, w.key.hashCode())));
        });
        for (List<Vivo> l : r) for (Vivo v : l) { n++; if (v.v.outcome().compareTo(Judge.Outcome.UNCLEAR) < 0) gastou.add(v.w + " " + v.v.outcome() + " " + v.v.heard()); }
        System.out.printf("só um som: %d vezes, valeram como resposta %d %s%n", n, gastou.size(), gastou);
        assertTrue(gastou.size() <= 0.03 * n, gastou.toString());
    }

    /** todo caractere da gramática existe no modelo (o Vosk só avisa no log e ignora a palavra: ela nunca seria ouvida) */
    @Test void oModeloConheceTodasAsPalavras() throws Exception {
        java.util.Set<String> conhece = new java.util.HashSet<>();
        try (var s = Files.walk(dir)) { for (Path p : (Iterable<Path>) s.filter(f -> f.getFileName().toString().equals("Gr.fst"))::iterator) conhece.addAll(Simbolos.ler(Files.readAllBytes(p))); }
        assertTrue(conhece.size() > 1000, "símbolos lidos: " + conhece.size());
        List<String> falta = new ArrayList<>();
        for (Word w : LEX.all()) {
            for (Word.Form f : w.forms) for (String t : f.rec().split(" ")) if (!conhece.contains(t)) falta.add(w + ": " + t);
            for (Word.Form f : w.mw) if (!conhece.contains(f.zh())) falta.add(w + " (classificador): " + f.zh());
        }
        assertEquals(List.of(), falta);
    }

    @Test void quantidade() throws Exception {
        // 六十四根木头 montado com a voz sintética não dá; aqui só a gramática: ela é aceita e ruído não vira resposta
        Quantity q = new Quantity(LEX.get("mutou"));
        float[] x = Vozes.ruido(new float[16000 * 2], 0.002f, 4);
        assertFalse(Judge.count(q, 64, engine.recognize(x, q.grammar, Judge.NBEST_COUNT), Pitch.yin(x), 1.0).pass());
        assertEquals(64, q.find("六十四根木头").n()); assertEquals(64, q.find("六十四根").n());
        assertTrue(q.find("二根").er()); assertFalse(q.find("三个").mwOk()); assertNull(q.find("木头"));
        // dois números na mesma fala: ele percebeu e corrigiu
        assertEquals(5, q.find("三根五根").n()); assertEquals(3, q.find("五根木头三根").n()); assertEquals(64, q.find("二十二根六十四根").n());
    }
}
