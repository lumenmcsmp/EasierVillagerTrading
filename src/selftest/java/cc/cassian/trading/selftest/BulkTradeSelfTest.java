package cc.cassian.trading.selftest;

import cc.cassian.trading.network.BulkTrade;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Headless check of the server side of bulk trades. Run with {@code ./gradlew :26.3-fabric:runSelfTest}.
 * Prints SELFTEST PASS / SELFTEST FAIL lines and stops the server.
 */
public final class BulkTradeSelfTest implements ModInitializer {

    private int failures = 0;

    @Override
    public void onInitialize() {
        BulkTrade.dropObserver = stack -> SPAWNED.merge(stack.getItem(), stack.getCount(), Integer::sum);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                run(server);
            } catch (Throwable t) {
                t.printStackTrace();
                failures++;
            }
            System.out.println(failures == 0 ? "SELFTEST PASS" : "SELFTEST FAIL (" + failures + ")");
            server.halt(false);
        });
    }

    private void check(String name, boolean ok) {
        System.out.println((ok ? "  ok   " : "  FAIL ") + name);
        if (!ok) {
            failures++;
        }
    }

    private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** A fresh villager with one 1 emerald -> 1 wheat offer, and a player trading with it. */
    private record Setup(ServerPlayer player, MerchantOffer offer) {}

    private Setup open(MinecraftServer server, int emeralds, int maxUses) {
        return open(server, emeralds, new ItemCost(Items.EMERALD, 1), new ItemStack(Items.WHEAT, 1), maxUses);
    }

    private Setup open(MinecraftServer server, int emeralds, ItemCost cost, ItemStack result, int maxUses) {
        ServerLevel level = server.overworld();
        ServerPlayer player = FakePlayer.get(level);
        BulkTrade.clearJobs();
        level.getChunk(0, 0); // item entities need a loaded chunk to be dropped into
        player.getInventory().clearContent();
        player.getInventory().add(new ItemStack(Items.EMERALD, 0)); // no-op, keeps the API warm
        int remaining = emeralds;
        while (remaining > 0) {
            int n = Math.min(64, remaining);
            player.getInventory().add(new ItemStack(Items.EMERALD, n));
            remaining -= n;
        }
        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        MerchantOffer offer = new MerchantOffer(cost, result, maxUses, 0, 0f);
        // overrideOffers is a no-op on a server villager, so edit its live offer list.
        MerchantOffers offers = villager.getOffers();
        offers.clear();
        offers.add(offer);
        villager.setTradingPlayer(player);
        // FakePlayer does not open menus through the normal path, so build the menu by hand.
        MerchantMenu menu = new MerchantMenu(1, player.getInventory(), villager);
        player.containerMenu = menu;
        return new Setup(player, offer);
    }

    /** Run the queued job to the end, ticking like the server does. @return the number of ticks it took. */
    private static int drain(ServerPlayer player) {
        int ticks = 0;
        while (BulkTrade.hasJob(player) && ticks < 10_000) {
            BulkTrade.tickJobs();
            ticks++;
        }
        return ticks;
    }

    private void run(MinecraftServer server) {
        System.out.println("== bulk trade self test ==");
        int perTick = cc.cassian.trading.VillagerTrading.CONFIG.serverTradesPerTick;

        // 9 stacks, spread over ticks.
        Setup s = open(server, 640, 100000);
        check("menu is a MerchantMenu", s.player().containerMenu instanceof MerchantMenu);
        check("request accepted", BulkTrade.request(s.player(), 0, 9));
        check("a second request while one is running is refused", !BulkTrade.request(s.player(), 0, 9));
        BulkTrade.tickJobs();
        int afterOneTick = count(s.player(), Items.WHEAT);
        check("one tick does at most serverTradesPerTick trades (" + afterOneTick + " <= " + perTick + ")",
                afterOneTick > 0 && afterOneTick <= perTick);
        int ticks = 1 + drain(s.player());
        int expectedTicks = (576 + perTick - 1) / perTick;
        check("9 stacks spread over " + expectedTicks + " ticks (" + ticks + ")", ticks >= expectedTicks && ticks <= expectedTicks + 1);
        check("9 stacks: 576 wheat in inventory (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 576);
        check("9 stacks: 64 emeralds left (" + count(s.player(), Items.EMERALD) + ")", count(s.player(), Items.EMERALD) == 64);
        check("offer uses went up (" + s.offer().getUses() + ")", s.offer().getUses() == 576);
        check("payment slots empty", s.player().containerMenu.getSlot(0).getItem().isEmpty()
                && s.player().containerMenu.getSlot(1).getItem().isEmpty());
        check("job is gone", !BulkTrade.hasJob(s.player()));

        // 27 stacks: the hard cap on trades per request.
        s = open(server, 4000, 100000);
        check("27 stacks accepted", BulkTrade.request(s.player(), 0, 27));
        ticks = drain(s.player());
        check("27 stacks: 1728 wheat (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 1728);
        check("27 stacks never does more than " + perTick + " trades a tick (" + ticks + " ticks)",
                ticks >= (1728 + perTick - 1) / perTick);

        // The client can ask for more speed, but never beyond the server ceiling.
        var cfg = cc.cassian.trading.VillagerTrading.CONFIG;
        int oldCeiling = cfg.serverMaxTradesPerTick;
        cfg.serverMaxTradesPerTick = 100;
        s = open(server, 4000, 100000);
        check("fast request accepted", BulkTrade.request(s.player(), 0, 27, 2048));
        BulkTrade.tickJobs();
        check("asking for 2048 per tick with a ceiling of 100 does 100 (" + count(s.player(), Items.WHEAT) + ")",
                count(s.player(), Items.WHEAT) == 100);
        drain(s.player());

        // With the ceiling raised, x27 can be done in a single tick. Time it, to see the cost of "instant".
        cfg.serverMaxTradesPerTick = 2048;
        s = open(server, 4000, 100000);
        check("instant request accepted", BulkTrade.request(s.player(), 0, 27, 2048));
        long start = System.nanoTime();
        BulkTrade.tickJobs();
        long ms = (System.nanoTime() - start) / 1_000_000;
        System.out.println("  info 1728 trades in a single tick took " + ms + " ms (a tick is 50 ms)");
        check("x27 done in one tick (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 1728);
        check("job finished in that one tick", !BulkTrade.hasJob(s.player()));
        cfg.serverMaxTradesPerTick = oldCeiling;

        // Not enough emeralds: stops cleanly after using what it has.
        s = open(server, 10, 100000);
        BulkTrade.request(s.player(), 0, 1);
        drain(s.player());
        check("short on emeralds: 10 wheat (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 10);
        check("short on emeralds: nothing left in the input slots", s.player().containerMenu.getSlot(0).getItem().isEmpty());

        // Out of stock: stops after maxUses.
        s = open(server, 640, 5);
        BulkTrade.request(s.player(), 0, 9);
        drain(s.player());
        check("out of stock: 5 wheat (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 5);

        // Closing the menu cancels the job.
        s = open(server, 640, 100000);
        BulkTrade.request(s.player(), 0, 9);
        BulkTrade.tickJobs();
        s.player().containerMenu = s.player().inventoryMenu;
        BulkTrade.tickJobs();
        check("closing the screen cancels the job", !BulkTrade.hasJob(s.player()));
        int wheat = count(s.player(), Items.WHEAT);
        BulkTrade.tickJobs();
        check("nothing more is traded after closing (" + wheat + ")", count(s.player(), Items.WHEAT) == wheat);

        // Invalid requests are ignored, and never throw.
        s = open(server, 64, 100000);
        check("bad stack count refused", !BulkTrade.request(s.player(), 0, 5));
        check("bad offer index refused", !BulkTrade.request(s.player(), 7, 1));
        check("negative offer index refused", !BulkTrade.request(s.player(), -1, 1));
        BulkTrade.clearJobs();

        blocksAndDrop(server);
        materialsAndCompress(server);
        safety(server);
        conservation(server);
    }

    /** Emeralds as value (blocks are 9) over the whole inventory, offhand included, plus the payment slots. */
    private static int worth(ServerPlayer p) {
        int total = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) total += worthOf(inv.getItem(i));
        for (int i = 0; i <= 1; i++) total += worthOf(p.containerMenu.getSlot(i).getItem());
        return total;
    }

    private static int worthOf(ItemStack s) {
        return s.is(Items.EMERALD) ? s.getCount() : s.is(Items.EMERALD_BLOCK) ? 9 * s.getCount() : 0;
    }

    private void conservation(MinecraftServer server) {
        System.out.println("== offhand and other offers ==");
        // A failed un-craft must not leave emeralds behind in the offhand.
        Setup s = open(server, 0, new ItemCost(Items.EMERALD, 64), new ItemStack(Items.WHEAT, 1), 100000);
        var inv = s.player().getInventory();
        for (int i = 0; i < 35; i++) inv.setItem(i, new ItemStack(Items.STONE, 64));
        inv.setItem(35, new ItemStack(Items.EMERALD_BLOCK, 20));
        inv.setItem(40, new ItemStack(Items.EMERALD, 1));
        int before = worth(s.player());
        ((MerchantMenu) s.player().containerMenu).tryMoveItems(0);
        check("failed un-craft with offhand emeralds creates nothing (" + before + " -> " + worth(s.player()) + ")",
                worth(s.player()) == before);

        // Same for the compression at the end of a sale, with blocks in the offhand.
        s = open(server, 0, new ItemCost(Items.WHEAT, 1), new ItemStack(Items.EMERALD, 1), 100000);
        inv = s.player().getInventory();
        for (int i = 0; i < 36; i++) inv.setItem(i, new ItemStack(Items.STONE, 64));
        inv.setItem(0, new ItemStack(Items.EMERALD, 64));
        inv.setItem(40, new ItemStack(Items.EMERALD_BLOCK, 63));
        before = worth(s.player());
        cc.cassian.trading.network.EmeraldBlocks.compressEmeralds(s.player());
        check("failed compression with offhand blocks creates nothing (" + before + " -> " + worth(s.player()) + ")",
                worth(s.player()) == before);

        // Running short on the chosen offer must not move on to a cheaper one.
        for (boolean drop : new boolean[]{true, false}) {
            s = open(server, 12, new ItemCost(Items.EMERALD, 5), new ItemStack(Items.ENDER_PEARL, 1), 100000);
            MerchantOffer bread = new MerchantOffer(new ItemCost(Items.EMERALD, 1), new ItemStack(Items.BREAD, 4), 100000, 0, 0f);
            ((MerchantMenu) s.player().containerMenu).getOffers().add(bread);
            SPAWNED.clear();
            BulkTrade.request(s.player(), 0, 1, 0, drop, true);
            drain(s.player());
            int pearls = drop ? SPAWNED.getOrDefault(Items.ENDER_PEARL, 0) : count(s.player(), Items.ENDER_PEARL);
            check((drop ? "drop" : "keep") + ": 2 pearls, no bread, 2 emeralds left (" + pearls + "/" + bread.getUses() + "/"
                    + count(s.player(), Items.EMERALD) + ")",
                    pearls == 2 && bread.getUses() == 0 && count(s.player(), Items.EMERALD) == 2);
        }
        BulkTrade.clearJobs();
    }

    private static ItemStack mirror() {
        ItemStack stack = new ItemStack(Items.COMPASS);
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("lumenmirror", "magic_mirror");
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
        return stack;
    }

    private static ItemStack named(net.minecraft.world.item.Item item, int count) {
        ItemStack stack = new ItemStack(item, count);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("keep me"));
        return stack;
    }

    private static int countExact(ServerPlayer player, ItemStack like) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (ItemStack.isSameItemSameComponents(stack, like)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private void safety(MinecraftServer server) {
        System.out.println("== custom items, full inventory, death, shutdown ==");
        // A Lumen item is never auto-filled as payment: the Magic Mirror is not "a compass".
        Setup s = open(server, 0, new ItemCost(Items.COMPASS, 1), new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(mirror());
        s.player().getInventory().add(new ItemStack(Items.COMPASS, 1));
        BulkTrade.request(s.player(), 0, 1);
        drain(s.player());
        check("mirror kept, only the plain compass sold (" + countExact(s.player(), mirror()) + "/" + s.offer().getUses() + ")",
                countExact(s.player(), mirror()) == 1 && s.offer().getUses() == 1);

        // Room for only part of a result: no trade, instead of paying and losing the rest.
        s = open(server, 0, new ItemCost(Items.EMERALD, 1), new ItemStack(Items.WHEAT, 4), 100000);
        var inv = s.player().getInventory();
        for (int i = 0; i < 34; i++) inv.setItem(i, new ItemStack(Items.STONE, 64));
        inv.setItem(34, new ItemStack(Items.WHEAT, 62));
        inv.setItem(35, new ItemStack(Items.EMERALD, 64));
        BulkTrade.request(s.player(), 0, 9);
        drain(s.player());
        int bought = count(s.player(), Items.WHEAT) - 62;
        check("partial room: every paid trade delivered (" + bought + " wheat, " + s.offer().getUses() + " uses)",
                bought == 4 * s.offer().getUses() && bought > 0);

        // Dying mid job stops it.
        s = open(server, 640, 100000);
        BulkTrade.request(s.player(), 0, 9);
        BulkTrade.tickJobs();
        int uses = s.offer().getUses();
        s.player().setHealth(0);
        BulkTrade.tickJobs();
        check("a dead player trades nothing more (" + uses + " -> " + s.offer().getUses() + ")",
                s.offer().getUses() == uses && !BulkTrade.hasJob(s.player()));
        s.player().setHealth(20);

        // Renamed (custom) emeralds and blocks are never converted.
        s = open(server, 0, new ItemCost(Items.IRON_INGOT, 4), new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(named(Items.EMERALD, 18));
        s.player().getInventory().add(new ItemStack(Items.IRON_INGOT, 4));
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("renamed emeralds not compressed (" + countExact(s.player(), named(Items.EMERALD, 1)) + ")",
                countExact(s.player(), named(Items.EMERALD, 1)) == 18);
        s = open(server, 0, 100000);
        s.player().getInventory().add(named(Items.EMERALD_BLOCK, 2));
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("renamed emerald block not un-crafted (" + countExact(s.player(), named(Items.EMERALD_BLOCK, 1)) + ")",
                countExact(s.player(), named(Items.EMERALD_BLOCK, 1)) == 2);

        // Selecting a sold out offer does not un-craft blocks for nothing.
        s = openWith(server, 0, 2, 1);
        s.offer().setToOutOfStock();
        ((MerchantMenu) s.player().containerMenu).tryMoveItems(0);
        check("sold out offer: blocks intact (" + blocks(s.player()) + ")", blocks(s.player()) == 2);

        // Server stopping mid drop: what was already paid for is still thrown out.
        s = open(server, 640, 100000);
        int before = dropped(server, s.player(), Items.WHEAT);
        BulkTrade.request(s.player(), 0, 1, 10, true, true);
        BulkTrade.tickJobs();
        BulkTrade.clearJobs();
        int out = dropped(server, s.player(), Items.WHEAT) - before;
        check("stopping keeps the paid results (" + out + "/" + s.offer().getUses() + ")", out == s.offer().getUses() && out > 0);
    }

    /** Inventory with {@code emeralds} emeralds and {@code blocks} emerald blocks, trading 1 emerald -> 1 wheat. */
    private Setup openWith(MinecraftServer server, int emeralds, int blocks, int maxUses) {
        Setup s = open(server, emeralds, maxUses);
        int remaining = blocks;
        while (remaining > 0) {
            int n = Math.min(64, remaining);
            s.player().getInventory().add(new ItemStack(Items.EMERALD_BLOCK, n));
            remaining -= n;
        }
        return s;
    }

    private static int blocks(ServerPlayer player) {
        return count(player, Items.EMERALD_BLOCK);
    }

    /** Items thrown on the ground by bulk trades, counted by item (entity lookups lag behind in this headless setup). */
    private static final java.util.Map<net.minecraft.world.item.Item, Integer> SPAWNED = new java.util.HashMap<>();

    private static int dropped(MinecraftServer server, ServerPlayer player, net.minecraft.world.item.Item item) {
        return SPAWNED.getOrDefault(item, 0);
    }

    private void blocksAndDrop(MinecraftServer server) {
        System.out.println("== emerald blocks, single trade and drop ==");
        var cfg = cc.cassian.trading.VillagerTrading.CONFIG;
        // One trade with no emeralds, only blocks: exactly one block is turned into 9 emeralds, 1 is spent.
        Setup s = openWith(server, 0, 2, 100000);
        check("single trade accepted", BulkTrade.request(s.player(), 0, 0, 0, false, true));
        drain(s.player());
        check("single: 1 wheat (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 1);
        check("single: 8 emeralds left (" + count(s.player(), Items.EMERALD) + ")", count(s.player(), Items.EMERALD) == 8);
        check("single: 1 block left (" + blocks(s.player()) + ")", blocks(s.player()) == 1);

        // Old packets never accept the single-trade request.
        s = openWith(server, 10, 0, 100000);
        check("stacks=0 refused for old packets", !BulkTrade.request(s.player(), 0, 0, 0));

        // A stack (64 trades) from blocks only: 8 blocks = 72 emeralds, 64 spent, 8 left, no blocks.
        s = openWith(server, 0, 8, 100000);
        BulkTrade.request(s.player(), 0, 1);
        drain(s.player());
        check("stack from blocks: 64 wheat (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 64);
        check("stack from blocks: 8 emeralds, 0 blocks (" + count(s.player(), Items.EMERALD) + "/" + blocks(s.player()) + ")",
                count(s.player(), Items.EMERALD) == 8 && blocks(s.player()) == 0);

        // Total value is conserved: 3 blocks and 5 emeralds, buy 4 -> value left = 3*9+5-4.
        s = openWith(server, 5, 3, 100000);
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        int value = count(s.player(), Items.EMERALD) + 9 * blocks(s.player()) + count(s.player(), Items.WHEAT) * 1;
        check("value conserved (" + value + ")", value == 3 * 9 + 5);

        // Enough emeralds: no block is touched.
        s = openWith(server, 20, 2, 100000);
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("blocks untouched when emeralds are enough (" + blocks(s.player()) + ")", blocks(s.player()) == 2);

        // Switched off: nothing is converted, nothing is traded.
        cfg.decompressEmeraldBlocks = false;
        s = openWith(server, 0, 2, 100000);
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("config off: no wheat, blocks intact (" + count(s.player(), Items.WHEAT) + "/" + blocks(s.player()) + ")",
                count(s.player(), Items.WHEAT) == 0 && blocks(s.player()) == 2);
        cfg.decompressEmeraldBlocks = true;

        // No room for the emeralds: the inventory is put back exactly as it was.
        s = openWith(server, 0, 0, 100000);
        var inv = s.player().getInventory();
        for (int i = 0; i < 35; i++) {
            inv.setItem(i, new ItemStack(Items.STONE, 64));
        }
        inv.setItem(35, new ItemStack(Items.EMERALD_BLOCK, 2));
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("no room: still 2 blocks, 0 emeralds, 0 wheat (" + blocks(s.player()) + "/" + count(s.player(), Items.EMERALD)
                + "/" + count(s.player(), Items.WHEAT) + ")",
                blocks(s.player()) == 2 && count(s.player(), Items.EMERALD) == 0 && count(s.player(), Items.WHEAT) == 0);
        check("no room: stone untouched", count(s.player(), Items.STONE) == 35 * 64);

        // Drop: a stack of results goes to the floor, merged into full stacks, inventory keeps no wheat.
        s = openWith(server, 640, 0, 100000);
        int before = dropped(server, s.player(), Items.WHEAT);
        check("drop request accepted", BulkTrade.request(s.player(), 0, 1, 0, true, true));
        drain(s.player());
        check("drop: nothing wheat in the inventory (" + count(s.player(), Items.WHEAT) + ")", count(s.player(), Items.WHEAT) == 0);
        check("drop: 64 wheat on the floor (" + (dropped(server, s.player(), Items.WHEAT) - before) + ")",
                dropped(server, s.player(), Items.WHEAT) - before == 64);
        check("drop: 576 emeralds left (" + count(s.player(), Items.EMERALD) + ")", count(s.player(), Items.EMERALD) == 576);

        // Drop works with an (almost) full inventory, and combines with block un-craft.
        s = openWith(server, 0, 8, 100000);
        inv = s.player().getInventory();
        for (int i = 0; i < 34; i++) {
            inv.setItem(i, new ItemStack(Items.STONE, 64));
        }
        inv.setItem(35, new ItemStack(Items.EMERALD_BLOCK, 8));
        before = dropped(server, s.player(), Items.WHEAT);
        BulkTrade.request(s.player(), 0, 1, 0, true, true);
        drain(s.player());
        check("drop + blocks + one free slot: 64 wheat dropped (" + (dropped(server, s.player(), Items.WHEAT) - before) + ")",
                dropped(server, s.player(), Items.WHEAT) - before == 64);
        BulkTrade.clearJobs();
    }

    private static int totalValue(ServerPlayer p) {
        return count(p, Items.EMERALD) + 9 * count(p, Items.EMERALD_BLOCK);
    }

    /** Selling iron: iron blocks are un-crafted to ingots, emeralds are crafted back into blocks at the end. */
    private void materialsAndCompress(MinecraftServer server) {
        System.out.println("== iron blocks -> ingots -> emeralds -> emerald blocks ==");
        var cfg = cc.cassian.trading.VillagerTrading.CONFIG;
        ItemCost iron = new ItemCost(Items.IRON_INGOT, 4);
        // 3 iron blocks = 27 ingots; sell 4 per trade for 1 emerald each: 6 trades use 24, 3 ingots left, no blocks.
        Setup s = open(server, 0, iron, new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(new ItemStack(Items.IRON_BLOCK, 3));
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("single: one trade done (" + count(s.player(), Items.EMERALD) + ")", count(s.player(), Items.EMERALD) == 1);
        check("single: 1 block un-crafted (" + count(s.player(), Items.IRON_BLOCK) + "/" + count(s.player(), Items.IRON_INGOT) + ")",
                count(s.player(), Items.IRON_BLOCK) == 2 && count(s.player(), Items.IRON_INGOT) == 5);

        // A whole stack: 64 trades x 4 ingots = 256 ingots = 29 blocks (261, 5 left over). 64 emeralds -> 7 blocks + 1.
        s = open(server, 0, iron, new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(new ItemStack(Items.IRON_BLOCK, 29));
        int valueBefore = 29 * 9;
        BulkTrade.request(s.player(), 0, 1);
        drain(s.player());
        check("stack: 7 emerald blocks + 1 emerald (" + count(s.player(), Items.EMERALD_BLOCK) + "/" + count(s.player(), Items.EMERALD) + ")",
                count(s.player(), Items.EMERALD_BLOCK) == 7 && count(s.player(), Items.EMERALD) == 1);
        check("stack: iron conserved (" + count(s.player(), Items.IRON_INGOT) + "/" + count(s.player(), Items.IRON_BLOCK) + ")",
                count(s.player(), Items.IRON_INGOT) + 9 * count(s.player(), Items.IRON_BLOCK) == valueBefore - 256);

        // Only iron is un-crafted by default: gold blocks never pay a trade.
        s = open(server, 0, new ItemCost(Items.GOLD_INGOT, 4), new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(new ItemStack(Items.GOLD_BLOCK, 3));
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("gold is not in the decraft file: nothing happened (" + count(s.player(), Items.GOLD_BLOCK) + ")",
                count(s.player(), Items.GOLD_BLOCK) == 3 && count(s.player(), Items.EMERALD) == 0);

        // Q held while selling: the emeralds earned are thrown on the ground, and the emeralds you hold are not crafted into blocks.
        s = open(server, 0, iron, new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(new ItemStack(Items.IRON_BLOCK, 29));
        s.player().getInventory().add(new ItemStack(Items.EMERALD, 9));
        int onFloor = dropped(server, s.player(), Items.EMERALD);
        BulkTrade.request(s.player(), 0, 1, 0, true, false);
        drain(s.player());
        check("sell + drop: 64 emeralds on the ground (" + (dropped(server, s.player(), Items.EMERALD) - onFloor) + ")",
                dropped(server, s.player(), Items.EMERALD) - onFloor == 64);
        check("sell + drop: only the 9 held emeralds in the inventory, not compressed (" + count(s.player(), Items.EMERALD) + "/" + count(s.player(), Items.EMERALD_BLOCK) + ")",
                count(s.player(), Items.EMERALD) == 9 && count(s.player(), Items.EMERALD_BLOCK) == 0);

        // Compress off: emeralds stay loose.
        cfg.compressEmeraldBlocks = false;
        s = open(server, 0, iron, new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(new ItemStack(Items.IRON_BLOCK, 29));
        BulkTrade.request(s.player(), 0, 1);
        drain(s.player());
        check("compress off: 64 loose emeralds (" + count(s.player(), Items.EMERALD) + ")",
                count(s.player(), Items.EMERALD) == 64 && count(s.player(), Items.EMERALD_BLOCK) == 0);
        cfg.compressEmeraldBlocks = true;

        // Material un-craft off: no trade.
        cfg.decompressMaterialBlocks = false;
        s = open(server, 0, iron, new ItemStack(Items.EMERALD, 1), 100000);
        s.player().getInventory().add(new ItemStack(Items.IRON_BLOCK, 3));
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("material off: nothing happened (" + count(s.player(), Items.IRON_BLOCK) + ")",
                count(s.player(), Items.IRON_BLOCK) == 3 && count(s.player(), Items.EMERALD) == 0);
        cfg.decompressMaterialBlocks = true;

        // Paying emeralds for a result that is not emeralds never compresses what you hold.
        s = open(server, 18, 100000);
        BulkTrade.request(s.player(), 0, 0, 0, false, true);
        drain(s.player());
        check("emeralds spent: no compression (" + count(s.player(), Items.EMERALD_BLOCK) + ")", count(s.player(), Items.EMERALD_BLOCK) == 0);

        // Compression with a full inventory and no room for the block: nothing is lost.
        s = open(server, 0, iron, new ItemStack(Items.EMERALD, 1), 100000);
        var inv = s.player().getInventory();
        for (int i = 0; i < 34; i++) inv.setItem(i, new ItemStack(Items.STONE, 64));
        inv.setItem(34, new ItemStack(Items.IRON_BLOCK, 10));
        BulkTrade.request(s.player(), 0, 1);
        drain(s.player());
        int value = totalValue(s.player());
        check("full inventory: emerald value kept (" + value + ")", value == count(s.player(), Items.EMERALD) + 9 * count(s.player(), Items.EMERALD_BLOCK) && value > 0);
        BulkTrade.clearJobs();
    }
}
