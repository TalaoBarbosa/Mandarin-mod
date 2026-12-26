package com.tales.mandarimcraft.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Um arquivo JSON que não se perde se faltar luz no meio: grava num arquivo ao lado e só então troca, guardando a versão
 * anterior (nome_old), que é lida se a atual estiver estragada.
 */
public final class JsonFile<T> {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file, old;
    private final TypeToken<T> type;
    private Exception damage;

    public JsonFile(Path file, TypeToken<T> type) { this.file = file; this.old = beside("_old"); this.type = type; }

    private Path beside(String suffix) { return file.resolveSibling(file.getFileName() + suffix); }

    /** o que está guardado; null = não existe (novo, ou a pessoa apagou para recomeçar) ou nada se aproveita (veja damage()) */
    public synchronized T load() {
        damage = null;
        if (!Files.exists(file)) return null;
        for (Path f : new Path[]{file, old}) {
            if (!Files.exists(f)) continue;
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                T v = GSON.fromJson(r, type);
                if (v != null) return v;
                throw new IOException(f + " está vazio");
            } catch (Exception e) {
                if (damage == null) damage = e;
                // guarda uma cópia: a próxima gravação passaria por cima
                try { Files.copy(f, f.resolveSibling(f.getFileName() + ".com-erro"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) {}
            }
        }
        return null;
    }

    /** o que havia de errado com o arquivo na última leitura; null = nada */
    public synchronized Exception damage() { return damage; }

    public synchronized void save(T value) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Path tmp = beside(".tmp");
        try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            for (ByteBuffer b = StandardCharsets.UTF_8.encode(GSON.toJson(value, type.getType())); b.hasRemaining(); ) out.write(b);
            out.force(true);   // sem isto o texto ainda passa segundos só na memória do sistema: se a luz caísse, sobravam arquivos vazios
        }
        // um arquivo que não deu para ler não toma o lugar da cópia boa
        if (Files.exists(file) && damage == null) Files.copy(file, old, StandardCopyOption.REPLACE_EXISTING);
        // troca de uma vez só: em nenhum momento o arquivo deixa de existir
        try { Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); }
        damage = null;
    }
}
