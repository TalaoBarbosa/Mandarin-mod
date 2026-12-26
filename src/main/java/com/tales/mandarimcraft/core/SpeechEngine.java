package com.tales.mandarimcraft.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * O reconhecedor de voz offline (Vosk, modelo chinês pequeno), sem nada do Minecraft: abre um modelo já extraído e ouve
 * com uma gramática fechada (só as frases da lista), o que o deixa bem mais preciso para palavras soltas.
 *
 * Ouve aos pedaços, enquanto a pessoa fala: medido nas 115 gravações do mod, a resposta é a mesma de entregar tudo no fim.
 */
public final class SpeechEngine implements AutoCloseable {
    /** um pedaço do que ouviu (uma palavra do modelo), com o começo e o fim em segundos */
    public record Piece(String text, double start, double end) {}
    /** uma hipótese; score = a nota do Vosk (só serve para comparar hipóteses da mesma escuta: a maior é a preferida) */
    public record Heard(String text, List<Piece> pieces, double score) {
        public String joined() { return text.replace(" ", ""); }
        /** os tempos do reconhecedor contam de onde ele começou a ouvir: passa para o tempo de quem começou sec segundos antes */
        Heard after(double sec) { return new Heard(text, pieces.stream().map(p -> new Piece(p.text, p.start + sec, p.end + sec)).toList(), score); }
    }

    /** o Vosk decodifica de 0,2 em 0,2 s: entregar nesse passo dá as mesmas contas que entregar tudo de uma vez */
    static final int STEP = Pitch.SR / 5;

    private final Model model;
    private final Function newGrm, finalResult, partialResult, findWord;

    /** root = a pasta do modelo já extraído (a que tem am/, conf/, graph/). Demora: fora da thread do jogo. */
    public SpeechEngine(Path root) throws IOException {
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        // O JNA converte texto pela codificação do sistema (no Windows em português, Cp1252), que não tem chinês: a
        // gramática chegava ao Vosk como "??" e nada era reconhecido. Estas chamadas vão em UTF-8; o resto (inclusive o
        // caminho do modelo, que pode ter acento no nome do usuário) continua como o Vosk faz.
        // É a mesma biblioteca que o LibVosk acabou de registrar (mesmo nome e opções = mesma instância).
        NativeLibrary lib = NativeLibrary.getInstance(Platform.isWindows() ? "libvosk" : "vosk",
                Collections.singletonMap(Library.OPTION_CLASSLOADER, LibVosk.class.getClassLoader()));
        newGrm = lib.getFunction("vosk_recognizer_new_grm", Function.C_CONVENTION, "UTF-8");
        finalResult = lib.getFunction("vosk_recognizer_final_result", Function.C_CONVENTION, "UTF-8");
        partialResult = lib.getFunction("vosk_recognizer_partial_result", Function.C_CONVENTION, "UTF-8");
        findWord = lib.getFunction("vosk_model_find_word", Function.C_CONVENTION, "UTF-8");
        model = new Model(root.toString());
    }

    @Override public void close() { model.close(); }

    /** o modelo conhece esta palavra? As que ele não conhece são ignoradas na gramática (só com um aviso no log). */
    public boolean knows(String word) { return findWord.invokeInt(new Object[]{model.getPointer(), word}) >= 0; }

    /** esta gravação inteira (16 kHz), para ouvir quantas vezes precisar */
    public Judge.Ear ear(float[] pcm) {
        return new Judge.Ear() {
            @Override public List<Heard> hear(String grammar, int nbest) throws IOException { return recognize(pcm, grammar, nbest); }
            @Override public boolean knows(String word) { return SpeechEngine.this.knows(word); }
        };
    }

    /** começa a ouvir com esta gramática (lista JSON de frases), para devolver as nbest melhores hipóteses */
    public Session listen(String grammar, int nbest) throws IOException { return new Session(grammar, nbest); }

    /**
     * Uma escuta: feed() conforme o áudio chega, partial() a qualquer hora, finish() no fim. Tudo na mesma thread (uma de
     * cada vez). Feche sempre: a memória é do Vosk, o Java não a libera sozinho.
     */
    public final class Session implements AutoCloseable {
        private final Pointer rec;
        private final byte[] buf = new byte[STEP * 2];
        private int filled;
        private boolean closed;

        private Session(String grammar, int nbest) throws IOException {
            // não a classe Recognizer: ela manda a gramática na codificação errada (veja o construtor do motor); e trocar a
            // gramática depois de criar monta antes a rede do vocabulário inteiro, 60 ms jogados fora a cada escuta
            rec = newGrm.invokePointer(new Object[]{model.getPointer(), (float) Pitch.SR, grammar});
            if (rec == null) throw new IOException("o Vosk não aceitou a gramática");
            LibVosk.vosk_recognizer_set_max_alternatives(rec, Math.max(1, nbest));
            LibVosk.vosk_recognizer_set_words(rec, true);
        }

        public void feed(float[] pcm) {
            if (closed) return;
            for (float v : pcm) {
                int s = Math.max(-32768, Math.min(32767, Math.round(v * 32767f)));
                buf[filled++] = (byte) (s & 0xff); buf[filled++] = (byte) ((s >> 8) & 0xff);
                if (filled == buf.length) flush();
            }
        }

        private void flush() { if (filled > 0) LibVosk.vosk_recognizer_accept_waveform(rec, buf, filled); filled = 0; }

        /** o que ele acha que ouviu até agora, sem espaços; muda conforme a fala continua */
        public String partial() {
            if (closed) return "";
            JsonObject o = JsonParser.parseString(partialResult.invokeString(new Object[]{rec}, false)).getAsJsonObject();
            return o.has("partial") ? o.get("partial").getAsString().replace("[unk]", "").replace(" ", "") : "";
        }

        /** acabou o áudio: as melhores hipóteses, a preferida primeiro (vazia = só silêncio ou ruído). Fecha a escuta. */
        public List<Heard> finish() {
            if (closed) throw new IllegalStateException("escuta já fechada");
            try {
                flush();
                return parse(finalResult.invokeString(new Object[]{rec}, false));
            } finally { close(); }
        }

        @Override public void close() { if (!closed) { closed = true; LibVosk.vosk_recognizer_free(rec); } }
    }

    /** reconhece uma gravação inteira (16 kHz) */
    public List<Heard> recognize(float[] pcm, String grammar, int nbest) throws IOException {
        try (Session s = listen(grammar, nbest)) { s.feed(pcm); return s.finish(); }
    }

    /** {"alternatives":[{"confidence":…,"result":[{"word","start","end"}…],"text":"…"}…]}; hipóteses vazias ou repetidas ficam de fora */
    static List<Heard> parse(String json) {
        List<Heard> out = new ArrayList<>();
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        if (!o.has("alternatives")) return out;
        Set<String> seen = new HashSet<>();
        for (JsonElement alt : o.getAsJsonArray("alternatives")) {
            JsonObject ao = alt.getAsJsonObject();
            String text = ao.has("text") ? ao.get("text").getAsString().replace("[unk]", "").trim() : "";
            if (text.isEmpty() || !seen.add(text.replace(" ", ""))) continue;
            List<Piece> ps = new ArrayList<>();
            if (ao.has("result")) for (JsonElement el : ao.getAsJsonArray("result")) {
                JsonObject r = el.getAsJsonObject();
                ps.add(new Piece(r.get("word").getAsString(), r.get("start").getAsDouble(), r.get("end").getAsDouble()));
            }
            out.add(new Heard(text, ps, ao.has("confidence") ? ao.get("confidence").getAsDouble() : 0));
        }
        return out;
    }

    /** pedaços seguidos que juntos dão exatamente este texto: [início, fim) ou null */
    public static int[] span(List<Piece> ps, String text) {
        for (int i = 0; i < ps.size(); i++) {
            StringBuilder b = new StringBuilder();
            for (int j = i; j < ps.size() && b.length() < text.length(); j++) {
                b.append(ps.get(j).text());
                if (b.toString().equals(text)) return new int[]{i, j + 1};
            }
        }
        return null;
    }

    /** início e fim de cada sílaba: pedaço de 1 caractere (os números) já é uma sílaba; o de mais (o nome) é dividido por igual. null se não bate */
    public static double[][] perSyllable(List<Piece> ps, int n) {
        int chars = 0;
        for (Piece p : ps) chars += p.text().length();
        if (chars != n) return null;
        double[][] out = new double[n][2];
        int k = 0;
        for (Piece p : ps) {
            int c = p.text().length();
            double d = (p.end() - p.start()) / c;
            for (int i = 0; i < c; i++, k++) { out[k][0] = p.start() + d * i; out[k][1] = p.start() + d * (i + 1); }
        }
        return out;
    }
}
