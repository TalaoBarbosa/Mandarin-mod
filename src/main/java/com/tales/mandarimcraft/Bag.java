package com.tales.mandarimcraft;

import com.tales.mandarimcraft.core.Rules;
import com.tales.mandarimcraft.core.Word;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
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
        if (w != null) out.add(new Rules.Stack(w.key, Registries.ITEM.getId(s.getItem()).toString(), s.getCount(), special(s)));
    }

    /** tira até k deste item, começando pelos que valem menos; devolve quantos tirou */
    static int remove(ServerPlayerEntity p, String itemId, int k) {
        Item item = Registries.ITEM.get(Identifier.of(itemId));
        PlayerInventory inv = p.getInventory();
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < inv.size(); i++) all.add(inv.getStack(i));
        all.add(p.currentScreenHandler.getCursorStack());
        all.removeIf(s -> !s.isOf(item) || Vocab.of(s) == null);   // a garrafa com água é o mesmo item da poção, mas não entrou na pergunta
        all.sort(Comparator.comparing(Bag::special).thenComparingInt(s -> -s.getDamage()));
        int n = 0;
        for (ItemStack s : all) if (n < k) n += s.split(k - n).getCount();
        inv.markDirty();
        p.currentScreenHandler.sendContentUpdates();
        return n;
    }

    /** encantado, com nome, cheio, escrito: sai por último. Entre os comuns, o mais gasto vai primeiro */
    private static boolean special(ItemStack s) { return !s.getComponentChanges().withRemovedIf(t -> t == DataComponentTypes.DAMAGE).isEmpty(); }
}
