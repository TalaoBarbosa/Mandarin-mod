package com.tales.mandarimcraft.core;

import java.util.List;

/** Uma palavra do mod, como está no vocab.json: 汉字, pinyin, português, apelidos, classificadores e que itens ela cobre. */
public final class Word {
    /** Uma forma de dizer. rec = como ela entra na gramática do reconhecedor (palavras que o modelo conhece, separadas por espaço). */
    public record Form(String zh, String py, String rec) {
        public Form(String zh, String py) { this(zh, py, zh); }
        /** o texto que o reconhecedor devolve para esta forma, sem espaços; pode ter homófonos (镐 vira 搞) */
        public String recJoined() { return rec.replace(" ", ""); }
    }

    public final String key, zh, py, pt;
    /** todas as formas aceitas: a principal e os apelidos */
    public final List<Form> forms;
    /** classificadores aceitos nas quantidades (六十四根木头); o 1º é o da dica */
    public final List<Form> mw;
    /** itens que a palavra cobre: "minecraft:coal" ou, para uma tag, "#minecraft:logs" */
    public final List<String> items;

    public Word(String key, String pt, List<Form> forms, List<Form> mw, List<String> items) {
        this.key = key; this.pt = pt;
        this.forms = List.copyOf(forms);
        this.zh = this.forms.get(0).zh(); this.py = this.forms.get(0).py();
        this.mw = mw.isEmpty() ? List.of(new Form("个", "ge4")) : List.copyOf(mw);
        this.items = List.copyOf(items);
    }

    /** o pinyin com as marcas de tom: "mùtou" */
    public String pretty() { return Pinyin.pretty(py); }

    /** o português sem o complemento: "madeira" de "madeira (tronco)" */
    public String name() { return pt.split(" \\(|,")[0]; }

    @Override public String toString() { return key + " " + zh; }
}
