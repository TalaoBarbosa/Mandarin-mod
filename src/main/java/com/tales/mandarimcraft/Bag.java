package com.tales.mandarimcraft;

import com.tales.mandarimcraft.core.Rules;
import com.tales.mandarimcraft.core.Word;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** O que o jogador carrega (inventário, armadura, mão secundária), nunca o que está em baús. */
final class Bag {
    private Bag() {}

    /** as pilhas que têm palavra; cursor = contar também o que ele está segurando com o mouse */
    static List<Rules.Stack> stacks(ServerPlayerEntity p, boolean cursor) {
        List<Rules.Stack> out = new ArrayList<>();
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++) add(out, inv.getStack(i));
        if (cursor) add(out, p.currentScreenHandler.getCursorStack());
        return out;
    }

    private static void add(List<Rules.Stack> out, ItemStack s) {
        Word w = Vocab.of(s);
        if (w != null) out.add(new Rules.Stack(w.key, Registries.ITEM.getId(s.getItem()).toString(), s.getCount()));
    }

    /** tira até k deste item; devolve quantos tirou */
    static int remove(ServerPlayerEntity p, String itemId, int k) {
        Item item = Registries.ITEM.get(Identifier.of(itemId));
        PlayerInventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < inv.size() && n < k; i++) if (inv.getStack(i).isOf(item)) n += inv.removeStack(i, k - n).getCount();
        ItemStack cur = p.currentScreenHandler.getCursorStack();
        if (n < k && cur.isOf(item)) n += cur.split(k - n).getCount();
        inv.markDirty();
        p.currentScreenHandler.sendContentUpdates();
        return n;
    }
}
