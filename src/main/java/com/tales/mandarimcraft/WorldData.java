package com.tales.mandarimcraft;

import com.google.gson.reflect.TypeToken;
import com.tales.mandarimcraft.core.JsonFile;
import com.tales.mandarimcraft.core.Player;
import com.tales.mandarimcraft.core.Rules;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * O progresso de cada jogador: o deste mundo (mandarimcraft.json na pasta do mundo) e a lista das palavras que ele já
 * aprendeu em qualquer mundo (config/mandarimcraft-palavras.json), que dá para trazer para um mundo novo.
 */
public final class WorldData {
    private final JsonFile<Map<String, Player>> worldFile;
    private final JsonFile<Map<String, Map<String, Integer>>> knownFile;
    private final Map<String, Player> players = new HashMap<>();
    /** jogador → palavra → revisões seguidas certas */
    private final Map<String, Map<String, Integer>> known = new HashMap<>();
    /** o arquivo deste mundo estava estragado: true = veio a cópia anterior, false = nada se salvou, null = estava bom */
    public final Boolean recovered;

    public WorldData(Path world, Path knownWords) {
        worldFile = new JsonFile<>(world, new TypeToken<>() {});
        knownFile = new JsonFile<>(knownWords, new TypeToken<>() {});
        Map<String, Player> m = read(worldFile, world);
        if (m != null) m.forEach((id, p) -> { if (p != null) players.put(id, p.fix()); });
        recovered = worldFile.damage() == null ? null : m != null;
        Map<String, Map<String, Integer>> k = read(knownFile, knownWords);
        if (k != null) k.forEach((id, w) -> { if (w != null) { w.values().removeIf(Objects::isNull); known.put(id, w); } });
        else gather(world.toAbsolutePath().normalize().getParent());
    }

    /** a lista geral ainda não existe: começa com o que há nos mundos vizinhos (a pasta saves) */
    private void gather(Path world) {
        if (world == null || world.getParent() == null) return;
        try (DirectoryStream<Path> saves = Files.newDirectoryStream(world.getParent(), Files::isDirectory)) {
            for (Path dir : saves) {
                Map<String, Player> m = new JsonFile<>(dir.resolve("mandarimcraft.json"), new TypeToken<Map<String, Player>>() {}).load();
                if (m != null) m.forEach((id, p) -> { if (p != null) merge(id, p.fix()); });
            }
        } catch (IOException | DirectoryIteratorException e) { MandarimCraft.LOG.warn("Não deu para olhar os outros mundos: {}", e.toString()); }
    }

    private static <T> T read(JsonFile<T> f, Path path) {
        T v = f.load();
        if (f.damage() != null) MandarimCraft.LOG.error("{} estava estragado; {} (cópia em .com-erro)", path, v != null ? "usei a versão anterior" : "não deu para aproveitar nada", f.damage());
        return v;
    }

    public Player get(UUID id) { return players.computeIfAbsent(id.toString(), k -> new Player()); }

    /** as palavras que o jogador já aprendeu em algum mundo */
    public Map<String, Integer> known(UUID id) { return known.computeIfAbsent(id.toString(), k -> new HashMap<>()); }

    /** guarda no geral o que ele sabe neste mundo */
    public void remember(UUID id) { merge(id.toString(), get(id)); }

    private void merge(String id, Player p) {
        Map<String, Integer> all = known.computeIfAbsent(id, k -> new HashMap<>());
        Rules.known(p).forEach((w, stage) -> all.merge(w, stage, Math::max));
    }

    public void save() {
        try { worldFile.save(players); knownFile.save(known); }
        catch (IOException e) { MandarimCraft.LOG.error("Não deu para salvar o progresso", e); }
    }
}
