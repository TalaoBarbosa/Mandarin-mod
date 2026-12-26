package com.tales.mandarimcraft;

import com.tales.mandarimcraft.core.Lexicon;
import com.tales.mandarimcraft.core.Word;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potions;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Liga as palavras do mod (Lexicon) aos itens do Minecraft. */
public final class Vocab {
    private Vocab() {}

    private static Lexicon lexicon;
    private static final Map<Item, Word> BY_ITEM = new HashMap<>();
    private static final Map<Word, List<TagKey<Item>>> TAGS = new HashMap<>();
    // usado pelo servidor e pelo cliente (dica do item) ao mesmo tempo no mundo de um jogador só
    private static final Map<Item, Optional<Word>> CACHE = new ConcurrentHashMap<>();

    public static synchronized Lexicon lexicon() {
        if (lexicon != null) return lexicon;
        try (InputStream in = Vocab.class.getResourceAsStream("/mandarimcraft/vocab.json")) {
            Lexicon lex = Lexicon.read(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (Word w : lex.all()) for (String s : w.items) {
                if (s.startsWith("#")) TAGS.computeIfAbsent(w, k -> new ArrayList<>()).add(TagKey.of(RegistryKeys.ITEM, Identifier.of(s.substring(1))));
                else { Item it = Registries.ITEM.get(Identifier.of(s)); if (it != Items.AIR) BY_ITEM.putIfAbsent(it, w); }
            }
            MandarimCraft.LOG.info("Mandarim Craft: {} palavras", lex.all().size());
            return lexicon = lex;
        } catch (Exception e) {
            throw new IllegalStateException("o vocab.json do mod está estragado", e);   // só acontece com um .jar mal montado: melhor saber já
        }
    }

    public static Word get(String key) { return lexicon().get(key); }
    public static Collection<Word> all() { return lexicon().all(); }

    /** a palavra que cobre este item, ou null */
    public static Word of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        lexicon();
        // garrafa com água é o mesmo item da poção, mas não é 药水
        if (stack.isOf(Items.POTION) && stack.getOrDefault(DataComponentTypes.POTION_CONTENTS, PotionContentsComponent.DEFAULT).matches(Potions.WATER)) return null;
        return CACHE.computeIfAbsent(stack.getItem(), item -> {
            Word w = BY_ITEM.get(item);
            if (w == null) for (Word x : all()) for (TagKey<Item> t : TAGS.getOrDefault(x, List.of())) if (stack.isIn(t)) return Optional.of(x);
            return Optional.ofNullable(w);
        }).orElse(null);
    }

    /** um item que representa a palavra; vazio se nenhum existe */
    public static ItemStack icon(Word w) {
        for (String s : w.items) {
            if (!s.startsWith("#")) { Item it = Registries.ITEM.get(Identifier.of(s)); if (it != Items.AIR) return new ItemStack(it); }
        }
        for (TagKey<Item> t : TAGS.getOrDefault(w, List.of())) for (RegistryEntry<Item> e : Registries.ITEM.iterateEntries(t)) return new ItemStack(e);
        return ItemStack.EMPTY;
    }

    /** as tags podem mudar quando os dados do mundo recarregam */
    public static void clearCache() { CACHE.clear(); }
}
