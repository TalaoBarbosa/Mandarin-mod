package com.tales.mandarimcraft.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** as palavras que o modelo do Vosk conhece: a tabela de símbolos vem dentro do Gr.fst (formato binário do OpenFst) */
final class Simbolos {
    private Simbolos() {}
    private static final int MAGIC = 2125658996;

    static Set<String> ler(byte[] fst) {
        ByteBuffer b = ByteBuffer.wrap(fst).order(ByteOrder.LITTLE_ENDIAN);
        Set<String> out = new HashSet<>();
        for (int i = 0; i + 4 <= fst.length && out.isEmpty(); i++) {
            if (b.getInt(i) != MAGIC) continue;
            try {
                b.position(i + 4);
                b.position(b.getInt() + b.position());       // nome da tabela
                b.getLong(); long n = b.getLong();
                for (long k = 0; k < n; k++) { byte[] s = new byte[b.getInt()]; b.get(s); b.getLong(); out.add(new String(s, StandardCharsets.UTF_8)); }
            } catch (RuntimeException e) { out.clear(); }    // não era a tabela
        }
        return out;
    }
}
