package com.tales.mandarimcraft.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** Todas as palavras do mod, na ordem do vocab.json. */
public final class Lexicon {
    private final Map<String, Word> byKey = new LinkedHashMap<>();
    private final List<Word.Form> allForms = new ArrayList<>();

    public static Lexicon read(Reader json) {
        Lexicon lex = new Lexicon();
        for (JsonElement el : JsonParser.parseReader(json).getAsJsonObject().getAsJsonArray("words")) {
            JsonObject o = el.getAsJsonObject();
            List<Word.Form> forms = new ArrayList<>(List.of(form(o)));
            if (o.has("alts")) for (JsonElement a : o.getAsJsonArray("alts")) forms.add(form(a.getAsJsonObject()));
            List<Word.Form> mw = new ArrayList<>();
            if (o.has("mw")) for (JsonElement m : o.getAsJsonArray("mw")) mw.add(form(m.getAsJsonObject()));
            List<String> items = new ArrayList<>();
            JsonArray its = o.getAsJsonArray("items");
            for (JsonElement it : its) items.add(it.getAsString());
            Word w = new Word(o.get("key").getAsString(), o.get("pt").getAsString(), forms, mw, items);
            if (lex.byKey.put(w.key, w) != null) throw new IllegalArgumentException("palavra repetida no vocab.json: " + w.key);
            lex.allForms.addAll(w.forms);
        }
        return lex;
    }

    private static Word.Form form(JsonObject o) {
        String zh = o.get("zh").getAsString();
        return new Word.Form(zh, o.get("py").getAsString(), o.has("rec") ? o.get("rec").getAsString() : zh);
    }

    public Word get(String key) { return byKey.get(key); }

    /** minúsculo, sem acento, espaço nem apóstrofo: "Baú" = "bau", "mù tou" = "mutou" */
    public static String plain(String s) { return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("[\\p{M}\\s'’]", ""); }

    /** a palavra com este nome: 汉字, um dos nomes em português ("barril" acha "balde, barril") ou o pinyin, com ou sem acento; null = nenhuma */
    public Word find(String typed) {
        String s = plain(typed), zh = typed.trim();
        if (s.isEmpty()) return null;
        for (Word w : all()) if (w.key.equals(s) || w.forms.stream().anyMatch(f -> f.zh().equals(zh)) || names(w).anyMatch(s::equals)) return w;
        for (Word w : all()) if (plain(w.pretty()).equals(s)) return w;
        return null;
    }

    /** como find(), mas basta o começo do nome em português: "made" acha madeira */
    public Word search(String typed) {
        Word w = find(typed);
        String s = plain(typed);
        if (w == null && !s.isEmpty()) for (Word x : all()) if (names(x).anyMatch(n -> n.startsWith(s))) return x;
        return w;
    }

    /** a palavra tem este pedaço no 汉字, no pinyin ou no português? (a busca do dicionário) */
    public static boolean matches(Word w, String typed) {
        String s = plain(typed);
        return s.isEmpty() || plain(w.pt).contains(s) || plain(w.pretty()).contains(s) || w.zh.contains(typed.trim());
    }

    private static Stream<String> names(Word w) { return Arrays.stream(w.pt.split("[,(]")).map(n -> plain(n.replace(")", ""))); }

    public Collection<Word> all() { return Collections.unmodifiableCollection(byKey.values()); }
    /** as formas de todas as palavras (para achar o que a pessoa disse, mesmo que seja outra palavra) */
    public List<Word.Form> allForms() { return Collections.unmodifiableList(allForms); }
}
