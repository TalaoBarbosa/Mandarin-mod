package com.tales.mandarimcraft.core;

import com.google.gson.reflect.TypeToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** o progresso não some se o arquivo se estragar */
class JsonFileTest {
    @TempDir Path dir;
    private JsonFile<Map<String, Integer>> arquivo() { return new JsonFile<>(dir.resolve("mundo/a.json"), new TypeToken<>() {}); }

    @Test void guardaELe() throws Exception {
        assertNull(arquivo().load()); assertNull(arquivo().damage());
        arquivo().save(Map.of("木头", 1)); assertEquals(Map.of("木头", 1), arquivo().load());
    }

    @Test void arquivoEstragadoVoltaDaCopiaAnterior() throws Exception {
        for (String lixo : new String[]{"", "null", "{\"木头\": 1, ", "\0\0\0\0", "[1,2]"}) {
            JsonFile<Map<String, Integer>> f = arquivo();
            f.save(Map.of("a", 1)); f.save(Map.of("a", 1, "b", 2));
            Files.writeString(dir.resolve("mundo/a.json"), lixo);
            JsonFile<Map<String, Integer>> g = arquivo();
            assertEquals(Map.of("a", 1), g.load(), lixo); assertNotNull(g.damage());
            // a próxima gravação não põe o arquivo estragado no lugar da cópia boa
            g.save(Map.of("a", 1, "c", 3)); assertEquals(Map.of("a", 1, "c", 3), arquivo().load());
            Files.writeString(dir.resolve("mundo/a.json"), lixo); assertEquals(Map.of("a", 1), arquivo().load(), lixo);
            Files.delete(dir.resolve("mundo/a.json")); Files.delete(dir.resolve("mundo/a.json_old"));
        }
    }

    @Test void apagarOArquivoRecomeca() throws Exception {
        arquivo().save(Map.of("a", 1)); arquivo().save(Map.of("a", 2)); Files.delete(dir.resolve("mundo/a.json"));
        assertNull(arquivo().load()); assertNull(arquivo().damage());
    }

    @Test void nadaSeSalva() throws Exception {
        Files.createDirectories(dir.resolve("mundo")); Files.writeString(dir.resolve("mundo/a.json"), "{");
        JsonFile<Map<String, Integer>> f = arquivo(); assertNull(f.load()); assertNotNull(f.damage());
        assertTrue(Files.exists(dir.resolve("mundo/a.json.com-erro")));
    }
}
