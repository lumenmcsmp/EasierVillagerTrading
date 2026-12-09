package cc.cassian.trading.network;

import cc.cassian.trading.VillagerTrading;
import cc.cassian.trading.config.DecraftConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Server side "un-craft": when an offer costs emeralds and the player is short, emerald blocks in the inventory are
 * turned into emeralds (1 block = 9, only as many blocks as needed, the rest of the emeralds stay in the inventory).
 * All or nothing: if the emeralds do not fit, the inventory is put back exactly as it was.
 */
public final class EmeraldBlocks {
    private EmeraldBlocks() {}

    public static final int PER_BLOCK = 9;

    /**
     * @return how many blocks to convert: 0 if no conversion is needed, -1 if the blocks cannot cover the shortage
     */
    public static int blocksToConvert(int required, int emeraldsHave, int blocksHave) {
        return blocksToConvert(required, emeraldsHave, blocksHave, PER_BLOCK);
    }

    /** Same, for a block that gives {@code per} items. */
    public static int blocksToConvert(int required, int have, int blocksHave, int per) {
        int missing = required - have;
        if (missing <= 0) return 0;
        int blocks = (missing + per - 1) / per;
        return blocks <= blocksHave ? blocks : -1;
    }

    /** Storage block of a material (emerald, or what {@code villagertrading-decraft.json} lists) or null. */
    public static Item blockOf(Item base) {
        if (base == Items.EMERALD) return Items.EMERALD_BLOCK;
        DecraftConfig.Entry e = DecraftConfig.get(base);
        return e == null ? null : e.block();
    }

    /** How many items one block of this material gives. */
    public static int perOf(Item base) {
        DecraftConfig.Entry e = base == Items.EMERALD ? null : DecraftConfig.get(base);
        return e == null ? PER_BLOCK : e.per();
    }

    /** Is un-crafting this material allowed by the config? Emeralds and other materials have separate toggles. */
    public static boolean decompressAllowed(Item base) {
        return base == Items.EMERALD ? VillagerTrading.CONFIG.decompressEmeraldBlocks : VillagerTrading.CONFIG.decompressMaterialBlocks;
    }

    /**
     * Converts blocks for this offer if needed: every cost item that has a storage block (iron, gold, emerald...)
     * and is short gets the minimum number of blocks un-crafted. All or nothing across both costs.
     * @return true if it converted something.
     */
    public static boolean prepare(ServerPlayer player, MerchantMenu menu, MerchantOffer offer) {
        Inventory inv = player.getInventory();
        java.util.Map<Item, Integer> required = new java.util.LinkedHashMap<>();
        for (ItemStack cost : new ItemStack[]{offer.getCostA(), offer.getCostB()}) {
            if (!cost.isEmpty() && blockOf(cost.getItem()) != null && decompressAllowed(cost.getItem())) required.merge(cost.getItem(), cost.getCount(), Integer::sum);
        }
        if (required.isEmpty() || offer.isOutOfStock()) return false;

        ItemStack[] snapshot = new ItemStack[36];
        for (int i = 0; i < 36; i++) snapshot[i] = inv.getItem(i).copy();
        boolean converted = false;
        for (var e : required.entrySet()) {
            Item base = e.getKey(), block = blockOf(base);
            int have = 0, blocks = 0;
            for (int slot = 0; slot <= 1; slot++) if (menu.getSlot(slot).getItem().is(base)) have += menu.getSlot(slot).getItem().getCount();
            for (int i = 0; i < 36; i++) {
                ItemStack s = inv.getItem(i);
                if (s.is(base)) have += s.getCount();
                else if (s.is(block) && ItemGuard.isPlain(s)) blocks += s.getCount();
            }
            int per = perOf(base);
            int n = blocksToConvert(e.getValue(), have, blocks, per);
            if (n <= 0) continue;
            int left = n;
            for (int i = 35; i >= 0 && left > 0; i--) { // take from the end so the hotbar keeps its blocks last
                ItemStack s = inv.getItem(i);
                if (!s.is(block) || !ItemGuard.isPlain(s)) continue;
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
                if (s.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
            }
            if (left != 0 || !addAll(inv, base, n * per)) {
                restore(inv, snapshot);
                return false;
            }
            converted = true;
        }
        if (converted) inv.setChanged();
        return converted;
    }

    /**
     * Crafts loose emeralds back into emerald blocks (nine per block, the remainder stays). All or nothing.
     * @return number of blocks made
     */
    public static int compressEmeralds(ServerPlayer player) {
        Inventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < 36; i++) if (inv.getItem(i).is(Items.EMERALD) && ItemGuard.isPlain(inv.getItem(i))) total += inv.getItem(i).getCount();
        int blocks = total / PER_BLOCK;
        if (blocks <= 0) return 0;
        ItemStack[] snapshot = new ItemStack[36];
        for (int i = 0; i < 36; i++) snapshot[i] = inv.getItem(i).copy();
        int left = blocks * PER_BLOCK;
        for (int i = 35; i >= 0 && left > 0; i--) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.EMERALD) || !ItemGuard.isPlain(s)) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            left -= take;
            if (s.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
        }
        if (left != 0 || !addAll(inv, Items.EMERALD_BLOCK, blocks)) {
            restore(inv, snapshot);
            return 0;
        }
        inv.setChanged();
        return blocks;
    }

    /**
     * Adds to the 36 main slots only: {@link Inventory#add} also fills the offhand, which the snapshot used to undo a
     * failed conversion does not cover.
     */
    private static boolean addAll(Inventory inv, Item item, int count) {
        ItemStack plain = new ItemStack(item);
        int max = plain.getMaxStackSize();
        int left = count;
        for (int i = 0; i < 36 && left > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (ItemStack.isSameItemSameComponents(s, plain) && s.getCount() < max) {
                int add = Math.min(left, max - s.getCount());
                s.grow(add);
                left -= add;
            }
        }
        for (int i = 0; i < 36 && left > 0; i++) {
            if (inv.getItem(i).isEmpty()) {
                int add = Math.min(left, max);
                inv.setItem(i, plain.copyWithCount(add));
                left -= add;
            }
        }
        return left == 0;
    }

    private static void restore(Inventory inv, ItemStack[] snapshot) {
        for (int i = 0; i < 36; i++) inv.setItem(i, snapshot[i]);
    }
}
