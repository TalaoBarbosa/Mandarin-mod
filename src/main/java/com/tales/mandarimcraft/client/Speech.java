package com.tales.mandarimcraft.client;

import com.tales.mandarimcraft.MandarimCraft;
import com.tales.mandarimcraft.Vocab;
import com.tales.mandarimcraft.core.Attempt;
import com.tales.mandarimcraft.core.Pitch;
import com.tales.mandarimcraft.core.Question;
import com.tales.mandarimcraft.core.Recording;
import com.tales.mandarimcraft.core.SpeechEngine;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** O reconhecedor de voz (SpeechEngine) dentro do jogo: tira o modelo do .jar na primeira vez, carrega e aquece. */
public final class Speech {
    private Speech() {}

    /** o trabalho pesado, um de cada vez e longe da thread do jogo: carregar o modelo, ouvir, listar microfones */
    static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "mandarimcraft-voz"); t.setDaemon(true); return t; });

    private static volatile SpeechEngine engine;
    private static volatile String status = "carregando o reconhecimento de voz";
    private static volatile boolean failed;

    public static boolean ready() { return engine != null; }
    public static boolean failed() { return failed; }
    /** em português, para a tela */
    public static String status() { return status; }
    static SpeechEngine engine() { return engine; }

    /** carrega em segundo plano */
    static void start() { WORK.execute(Speech::load); }

    private static void load() {
        try {
            Path dir = FabricLoader.getInstance().getConfigDir().resolve("mandarimcraft").resolve("model"), ok = dir.resolve(".pronto");
            String stamp = modelStamp();
            if (!Files.exists(ok) || stamp != null && !Files.readString(ok).equals(stamp)) {   // primeira vez, ou o mod veio com outro modelo
                if (stamp == null) throw new IOException("este .jar veio sem o modelo de voz");
                status = "preparando o reconhecimento de voz (só na primeira vez)";
                deleteTree(dir);
                unzipModel(dir);
                Files.writeString(ok, stamp);
            }
            SpeechEngine e = new SpeechEngine(findModelRoot(dir));
            warm(e);
            engine = e;
            status = "pronto";
            MandarimCraft.LOG.info("Reconhecimento de voz pronto");
        } catch (Throwable t) {   // inclui a biblioteca nativa que não existe para este sistema
            status = t.getMessage() != null ? t.getMessage() : t.toString();
            failed = true;
            MandarimCraft.LOG.error("O reconhecimento de voz não carregou", t);
        }
    }

    /** a primeira escuta é a mais lenta, porque o Java ainda não compilou nada: ouve um "aaa" de mentira antes do primeiro desafio */
    private static void warm(SpeechEngine e) throws IOException {
        float[] x = new float[Pitch.SR * 2];
        for (int i = Pitch.SR / 4; i < Pitch.SR; i++) for (int h = 1; h < 6; h++) x[i] += (float) (0.05 * Math.sin(2 * Math.PI * 150 * h * i / Pitch.SR));
        Recording rec = new Recording();
        rec.add(x, x.length);
        try (Attempt a = new Attempt(e, Question.word(Vocab.lexicon(), Vocab.all().iterator().next()), rec, 1)) { a.step(true); }
    }

    /** identifica o model.zip que veio no mod (a 1ª entrada é a pasta com nome e versão); null se o mod veio sem ele */
    private static String modelStamp() throws IOException {
        try (InputStream in = Speech.class.getResourceAsStream("/mandarimcraft/model.zip")) {
            if (in == null) return null;
            try (ZipInputStream z = new ZipInputStream(in)) {
                ZipEntry e = z.getNextEntry();
                return "ok " + (e == null ? "" : e.getName());
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        List<Path> all;
        try (Stream<Path> s = Files.walk(dir)) { all = s.sorted(Comparator.reverseOrder()).toList(); }
        for (Path p : all) Files.delete(p);
    }

    private static void unzipModel(Path dir) throws IOException {
        Files.createDirectories(dir);
        try (ZipInputStream z = new ZipInputStream(Speech.class.getResourceAsStream("/mandarimcraft/model.zip"))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                Path out = dir.resolve(e.getName()).normalize();
                if (!out.startsWith(dir)) throw new IOException("caminho estranho no modelo: " + e.getName());
                if (e.isDirectory()) { Files.createDirectories(out); continue; }
                Files.createDirectories(out.getParent());
                Files.copy(z, out);
            }
        }
    }

    /** a pasta que tem am/ e conf/ (o zip traz uma pasta com o nome do modelo dentro) */
    private static Path findModelRoot(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir, 3)) {
            return s.filter(p -> Files.isDirectory(p.resolve("am")) && Files.isDirectory(p.resolve("conf"))).findFirst()
                    .orElseThrow(() -> new IOException("modelo de voz incompleto em " + dir));
        }
    }
}
