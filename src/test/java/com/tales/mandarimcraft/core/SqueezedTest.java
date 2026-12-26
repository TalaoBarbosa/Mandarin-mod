package com.tales.mandarimcraft.core;

import com.tales.mandarimcraft.core.SpeechEngine.Heard;
import com.tales.mandarimcraft.core.SpeechEngine.Piece;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.tales.mandarimcraft.core.Vozes.junta;
import static com.tales.mandarimcraft.core.Vozes.silaba;
import static com.tales.mandarimcraft.core.Vozes.silencio;
import static org.junit.jupiter.api.Assertions.*;

/** a fala com as pausas encurtadas, para o reconhecedor */
class SqueezedTest {
    private static final double[] SOM = silaba(150, 25, 0, 0);

    private static Squeezed aperta(double chiado, int de, double[]... partes) {
        float[] x = Vozes.ruido(Vozes.sintetica(junta(partes), 0.3f), (float) chiado, 3);
        return Squeezed.of(x, Pitch.yin(x), de);
    }

    /** "shù… miáo": sobra um décimo de segundo da pausa; o silêncio de antes e o de depois da fala ficam */
    @Test void encurtaSoAPausaDoMeio() {
        for (double chiado : new double[]{0, 0.0004, 0.004}) {
            int[] f = aperta(chiado, 0, silencio(40), SOM, silencio(60), SOM, silencio(70)).frame();
            for (int i = 0; i < 65; i++) assertEquals(i, f[i]);
            int cortou = f[f.length - 1] - (f.length - 1);
            assertTrue(cortou >= 40 && cortou <= 50, "cortou " + cortou + " quadros de uma pausa de 60, com chiado " + chiado);
            for (int i = 1; i < f.length; i++) assertTrue(f[i] == f[i - 1] + 1 || f[i] == f[i - 1] + cortou + 1, "um corte só, sem voltar atrás");
        }
    }

    @Test void semPausaCompridaNadaMuda() {
        Squeezed s = aperta(0.0004, 10, silencio(40), SOM, silencio(9), SOM, silencio(70));
        for (int i = 0; i < s.frame().length; i++) assertEquals(10 + i, s.frame()[i]);
        assertEquals(s.frame().length * Pitch.HOP, s.audio().length);
        assertEquals(0, Squeezed.of(new float[0], Pitch.yin(new float[0]), 0).audio().length);
    }

    /** o tom é medido na gravação inteira: o tempo de cada pedaço tem de voltar para ela */
    @Test void osTemposVoltamParaAGravacaoInteira() {
        Squeezed s = aperta(0, 20, silencio(40), SOM, silencio(60), SOM, silencio(70));
        int segunda = 0; while (s.frame()[segunda] < 125) segunda++;   // a segunda sílaba começa no quadro 125
        List<Heard> hs = s.back(List.of(new Heard("书 苗", List.of(new Piece("书", 0.2, 0.45), new Piece("苗", segunda / 100.0, segunda / 100.0 + 0.25)), 0)));
        List<Piece> p = hs.get(0).pieces();
        assertEquals(0.4, p.get(0).start(), 0.011); assertEquals(0.65, p.get(0).end(), 0.011);
        assertEquals(1.25, p.get(1).start(), 0.011); assertEquals(1.5, p.get(1).end(), 0.011);
    }
}
