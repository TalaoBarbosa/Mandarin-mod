package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.SpeechEngine.Heard;
import com.tales.mandarimcraft.core.SpeechEngine.Piece;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** a parte do reconhecedor que não precisa do modelo: ler a resposta e achar o trecho da palavra */
class SpeechEngineTest {
    private static List<Piece> ps(String... t) { return Arrays.stream(t).map(s -> new Piece(s, 0, 1)).toList(); }

    @Test void lerAsHipoteses() {
        List<Heard> h = SpeechEngine.parse("{\"alternatives\":["
                + "{\"confidence\":200.1,\"result\":[{\"end\":1.2,\"start\":0.9,\"word\":\"肉\"}],\"text\":\"肉\"},"
                + "{\"confidence\":198.0,\"result\":[{\"end\":1.2,\"start\":0.6,\"word\":\"鸡肉\"}],\"text\":\"鸡肉\"},"
                + "{\"confidence\":197.0,\"result\":[{\"end\":0.9,\"start\":0.6,\"word\":\"鸡\"},{\"end\":1.2,\"start\":0.9,\"word\":\"肉\"}],\"text\":\"鸡 肉\"},"
                + "{\"confidence\":1.0,\"text\":\"\"}]}");
        assertEquals(List.of("肉", "鸡肉"), h.stream().map(Heard::joined).toList(), "repetida e vazia ficam de fora");
        assertEquals(0.6, h.get(1).pieces().get(0).start());
        assertTrue(SpeechEngine.parse("{\"alternatives\":[{\"confidence\":1.0,\"text\":\"\"}]}").isEmpty());
        assertTrue(SpeechEngine.parse("{\"text\":\"\"}").isEmpty());
        assertEquals("木头", SpeechEngine.parse("{\"alternatives\":[{\"confidence\":1.0,\"text\":\"[unk] 木头\"}]}").get(0).joined());
    }

    @Test void acharOTrecho() {
        assertArrayEquals(new int[]{0, 1}, SpeechEngine.span(ps("木头", "石头"), "木头"));
        assertArrayEquals(new int[]{1, 3}, SpeechEngine.span(ps("面包", "蜘蛛", "眼"), "蜘蛛眼"));
        assertNull(SpeechEngine.span(ps("铁块"), "铁"));
        assertNull(SpeechEngine.span(ps(), "铁"));
    }

    @Test void umaPorSilaba() {
        List<Piece> p = List.of(new Piece("六", 0, 0.3), new Piece("根", 0.3, 0.5), new Piece("木头", 0.5, 1.1));
        double[][] s = SpeechEngine.perSyllable(p, 4);
        assertEquals(0.8, s[2][1], 1e-9); assertEquals(1.1, s[3][1], 1e-9);
        assertNull(SpeechEngine.perSyllable(p, 5));
    }
}
