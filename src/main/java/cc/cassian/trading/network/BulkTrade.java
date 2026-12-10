package cc.cassian.trading.network;

import cc.cassian.trading.VillagerTrading;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Server side of a bulk trade: buys several stacks of one offer, through the vanilla {@link MerchantMenu}
 * paths, so xp, reputation, uses and sounds behave exactly like normal trades.
 *
 * <p>A request only queues a job. {@link #tickJobs()} runs once per server tick and does at most
 * the job's trades-per-tick (client request clamped to the server ceiling) per player, so one big request is spread over several ticks
 * instead of stalling the server, and a player can never have more than one job running.
 */
public final class BulkTrade {
    private static final Map<ServerPlayer, Job> JOBS = new HashMap<>();

    private BulkTrade() {}

    private static final class Job {
        final MerchantMenu menu;
        final int offerIndex;
        final int targetItems;
        final int tradesPerTick;
        /** Throw the results on the ground (merged into full stacks) instead of putting them in the inventory. */
        final boolean drop;
        int tradesLeft;
        int boughtItems = 0;
        boolean compressed;
        /** Result items taken but not dropped yet (always one item type). */
        ItemStack pending = ItemStack.EMPTY;

        Job(MerchantMenu menu, int offerIndex, int targetItems, int tradesLeft, int tradesPerTick, boolean drop) {
            this.drop = drop;
            this.menu = menu;
            this.offerIndex = offerIndex;
            this.targetItems = targetItems;
            this.tradesLeft = tradesLeft;
            this.tradesPerTick = tradesPerTick;
        }
    }

    /** Queue a bulk trade at the server's default speed. */
    public static boolean request(ServerPlayer player, int offerIndex, int stacks) {
        return request(player, offerIndex, stacks, 0);
    }

    /**
     * Queue a bulk trade.
     *
     * @param requestedPerTick the speed the client asked for (0 = no preference); clamped to {@code serverMaxTradesPerTick}
     * @return true if it was accepted (valid, and the player has no job running)
     */
    public static boolean request(ServerPlayer player, int offerIndex, int stacks, int requestedPerTick) {
        return request(player, offerIndex, stacks, requestedPerTick, false, false);
    }

    /**
     * Queue a bulk trade.
     *
     * @param stacks 1, 9 or 27 stacks of the result, or 0 for exactly one trade (only when {@code allowSingle})
     * @param drop throw the results on the ground instead of keeping them (emeralds earned by a sale included)
     */
    public static boolean request(ServerPlayer player, int offerIndex, int stacks, int requestedPerTick, boolean drop,
            boolean allowSingle) {
        boolean single = allowSingle && stacks == BulkTradePlan.SINGLE_TRADE;
        if (!VillagerTrading.CONFIG.allowBulkTrade || !(single || BulkTradePlan.validStacks(stacks))) {
            return false;
        }
        if (JOBS.containsKey(player) || !(player.containerMenu instanceof MerchantMenu menu) || !menu.stillValid(player)) {
            return false;
        }
        MerchantOffers offers = menu.getOffers();
        if (offers == null || offerIndex < 0 || offerIndex >= offers.size()) {
            return false;
        }
        ItemStack result = offers.get(offerIndex).getResult();
        boolean dropIt = drop;
        JOBS.put(player, new Job(menu, offerIndex,
                single ? result.getCount() : BulkTradePlan.targetItems(stacks, result.getMaxStackSize()),
                single ? 1 : BulkTradePlan.tradesNeeded(stacks, result.getMaxStackSize(), result.getCount()),
                BulkTradePlan.effectiveTradesPerTick(requestedPerTick,
                        VillagerTrading.CONFIG.serverTradesPerTick, VillagerTrading.CONFIG.serverMaxTradesPerTick),
                dropIt));
        return true;
    }

    public static boolean hasJob(ServerPlayer player) {
        return JOBS.containsKey(player);
    }

    /** Stop every queued job (used on shutdown and by the self test); results already paid for are still handed out. */
    public static void clearJobs() {
        JOBS.forEach(BulkTrade::flushPending);
        JOBS.clear();
    }

    /** Run one tick of every job. Call once per server tick. */
    public static void tickJobs() {
        if (JOBS.isEmpty()) {
            return;
        }
        List<ServerPlayer> finished = new ArrayList<>();
        for (Iterator<Map.Entry<ServerPlayer, Job>> it = JOBS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<ServerPlayer, Job> entry = it.next();
            ServerPlayer player = entry.getKey();
            Job job = entry.getValue();
            // The player left, died, closed the screen or walked away (or the villager is gone): just stop.
            if (!player.isAlive() || player.containerMenu != job.menu || !job.menu.stillValid(player)) {
                flushPending(player, job);
                it.remove();
                continue;
            }
            if (!step(player, job, job.tradesPerTick)) {
                giveBackInputs(player, job.menu);
                flushPending(player, job);
                finished.add(player);
            }
            job.menu.broadcastChanges();
        }
        finished.forEach(JOBS::remove);
    }

    /** Do up to {@code maxTrades} trades of the job. @return true if the job should keep going. */
    private static boolean step(ServerPlayer player, Job job, int maxTrades) {
        MerchantMenu menu = job.menu;
        MerchantOffers offers = menu.getOffers();
        if (offers == null || job.offerIndex >= offers.size()) {
            return false;
        }
        MerchantOffer offer = offers.get(job.offerIndex);
        for (int i = 0; i < maxTrades; i++) {
            if (job.tradesLeft <= 0 || job.boughtItems >= job.targetItems || offer.isOutOfStock()) {
                return false;
            }
            menu.setSelectionHint(job.offerIndex);
            menu.tryMoveItems(job.offerIndex);
            ItemStack out = menu.getSlot(2).getItem();
            // Short on this offer, vanilla may show the result of another one the payment slots satisfy: never buy that.
            if (out.isEmpty() || !paysFor(menu, offer) || !ItemStack.isSameItemSameComponents(out, offer.getResult())) {
                return false; // not enough cost items
            }
            int count = out.getCount();
            if (job.drop) {
                // Same slot path as a normal take (xp, uses, reputation), but the items go to the floor, merged.
                ItemStack taken = menu.getSlot(2).safeTake(count, Integer.MAX_VALUE, player);
                if (taken.isEmpty()) {
                    return false;
                }
                count = taken.getCount();
                addPending(player, job, taken);
            } else if (!fits(player, out) || menu.quickMoveStack(player, 2).isEmpty()) {
                return false; // no room for the result
            }
            job.boughtItems += count;
            job.tradesLeft--;
        }
        return job.tradesLeft > 0 && job.boughtItems < job.targetItems;
    }

    private static boolean paysFor(MerchantMenu menu, MerchantOffer offer) {
        ItemStack a = menu.getSlot(0).getItem();
        ItemStack b = menu.getSlot(1).getItem();
        return offer.satisfiedBy(a, b) || offer.satisfiedBy(b, a);
    }

    /**
     * Whether the whole result fits in the inventory. Vanilla's quick move pays for a trade even when only part of the
     * result fits, and the rest is lost.
     */
    private static boolean fits(ServerPlayer player, ItemStack result) {
        int room = 0;
        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (stack.isEmpty()) {
                room += result.getMaxStackSize();
            } else if (ItemStack.isSameItemSameComponents(stack, result)) {
                room += Math.max(0, stack.getMaxStackSize() - stack.getCount());
            }
        }
        return room >= result.getCount();
    }

    /** Collect dropped results and throw full stacks as they fill up, so 1728 trades are not 1728 item entities. */
    private static void addPending(ServerPlayer player, Job job, ItemStack taken) {
        if (job.pending.isEmpty()) {
            job.pending = taken;
        } else {
            job.pending.grow(taken.getCount());
        }
        while (job.pending.getCount() >= job.pending.getMaxStackSize()) {
            ItemStack full = job.pending.split(job.pending.getMaxStackSize());
            dropItem(player, full);
        }
    }

    /** Test hook: told about every stack thrown on the ground. */
    public static java.util.function.Consumer<ItemStack> dropObserver = null;

    private static void dropItem(ServerPlayer player, ItemStack stack) {
        if (dropObserver != null) {
            dropObserver.accept(stack.copy());
        }
        //? if >=26.3 {
        player.drop(stack, true, net.minecraft.util.Prediction.SERVER_ONLY);
        //?} else {
        /*player.drop(stack, true);
        *///?}
    }

    private static void flushPending(ServerPlayer player, Job job) {
        if (!job.pending.isEmpty()) {
            dropItem(player, job.pending);
            job.pending = ItemStack.EMPTY;
        }
        compressPayout(player, job);
    }

    /** A bulk trade that pays out emeralds ends with the loose emeralds crafted back into blocks. */
    private static void compressPayout(ServerPlayer player, Job job) {
        // A dead or disconnected player's inventory is already dropped or saved: leave it alone.
        if (!cc.cassian.trading.VillagerTrading.CONFIG.compressEmeraldBlocks || job.compressed || job.boughtItems <= 0
                || job.drop || !player.isAlive()) { // dropped emeralds are not in the inventory: leave what the player holds alone
            return;
        }
        job.compressed = true;
        MerchantOffers offers = job.menu.getOffers();
        if (offers == null || job.offerIndex >= offers.size() || !offers.get(job.offerIndex).getResult().is(net.minecraft.world.item.Items.EMERALD)) {
            return;
        }
        if (player.containerMenu == job.menu) {
            giveBackInputs(player, job.menu);
        }
        EmeraldBlocks.compressEmeralds(player);
        job.menu.broadcastChanges();
    }

    /** Move whatever sits in the two payment slots back into the inventory. */
    private static void giveBackInputs(ServerPlayer player, MerchantMenu menu) {
        for (int slot = 0; slot <= 1; slot++) {
            if (!menu.getSlot(slot).getItem().isEmpty()) {
                menu.quickMoveStack(player, slot);
            }
        }
    }
}
