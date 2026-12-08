/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package cc.cassian.trading;

import cc.cassian.trading.client.BulkTradeClient;
import cc.cassian.trading.network.BulkTradePlan;
import cc.cassian.trading.network.EmeraldBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
//? if >26 {
import static net.minecraft.world.inventory.ContainerInput.*;
//?} else {
/*import static net.minecraft.world.inventory.ClickType.*;
*///?}
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;



/**
 *
 * @author gbl
 */
public class BetterGuiMerchant extends MerchantScreen implements AutoTrade {
    
    public BetterGuiMerchant (MerchantMenu handler, Inventory inv, Component title) {
        super(handler, inv, title);
    }
    
    /** True while the drop key is held on this screen. */
    private boolean dropKeyDown = false;

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.minecraft.options.keyDrop.matches(event)) {
            dropKeyDown = true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (this.minecraft.options.keyDrop.matches(event)) {
            dropKeyDown = false;
        }
        return super.keyReleased(event);
    }

    @Override
    public void removed() {
        dropKeyDown = false;
        super.removed();
    }

    @Override
    public boolean isDropHeld() {
        return dropping();
    }

    private boolean dropping() {
        return dropKeyDown && VillagerTrading.CONFIG.dropKeyDropsResult;
    }

    private int lastTradeCount = 0;
    /** Click packets sent this tick, and whether the last trade() call was cut short by the budget. */
    private final PacketBudget budget = new PacketBudget();
    private boolean budgetExhausted = false;

    @Override
    public void beginTick() {
        budget.reset();
    }

    @Override
    public void notePackets(int count) {
        budget.spend(count);
    }

    @Override
    public boolean budgetExhausted() {
        return budgetExhausted;
    }


    @Override
    public int lastTradeCount() {
        return lastTradeCount;
    }

    @Override
    public int stackTrades(int tradeIndex) {
        MerchantOffers trades = menu.getOffers();
        if (trades == null || tradeIndex < 0 || tradeIndex >= trades.size()) {
            return 0;
        }
        ItemStack result = trades.get(tradeIndex).getResult();
        return AutoTrade.tradesForStack(result.getMaxStackSize(), result.getCount());
    }

    @Override
    public Result trade(int tradeIndex, int limit) {
        lastTradeCount = 0;
        budgetExhausted = false;
        
        MerchantOffers trades=menu.getOffers();
        if (trades == null || tradeIndex < 0 || tradeIndex >= trades.size()) {
            // No offers (yet), or a stale selection: nothing to trade.
            return Result.STOP;
        }
        MerchantOffer recipe = trades.get(tradeIndex);
        boolean dropping = dropping();
        if (emeraldBlocksCoverShortage(recipe)) {
            // Short on emeralds but holding emerald blocks: the server turns blocks into emeralds and trades.
            BulkTradeClient.sendFlags(tradeIndex, limit == ONE ? BulkTradePlan.SINGLE_TRADE : 1,
                    VillagerTrading.CONFIG.bulkTradesPerTick, dropping);
            lastTradeCount = 1;
            return Result.WAIT;
        }
        // Up to `limit` trades per call (one, a stack, or as many as the current, possibly not yet server-synced, state allows).
        // If the previous trade is still in the input slots (server not synced yet), this call does nothing.
        int maxTrades = limit == STACK
                ? AutoTrade.tradesForStack(recipe.getResult().getMaxStackSize(), recipe.getResult().getCount())
                : limit;
        // Cap the packets sent in one tick; bigger batches continue on the next ticks.
        maxTrades = Math.min(maxTrades, Math.max(1, Math.min(BulkTradePlan.ABSOLUTE_MAX_TRADES_PER_TICK, VillagerTrading.CONFIG.maxTradesPerTick)));
        int done = 0;
        while (!recipe.isOutOfStock()
        && minecraft.player.containerMenu.getCarried().isEmpty()
        &&  inputSlotsAreEmpty()
        &&  hasEnoughItemsInInventory(recipe)
        &&  (dropping || canReceiveOutput(recipe.getResult()))) {
            // Never send more than the packet budget per tick. A single plain click always gets its one trade.
            if (budget.exhausted(VillagerTrading.CONFIG.maxPacketsPerTick) && !(limit == ONE && done == 0)) {
                budgetExhausted = true;
                break;
            }
            transact(recipe, dropping);
            lastTradeCount++;
            if (++done >= maxTrades) {
                break;
            }
        }
        // Definitive stop conditions only; busy input slots just mean "wait for the server and retry".
        if (!hasEnoughItemsInInventory(recipe) || (!dropping && !canReceiveOutput(recipe.getResult()))) {
            return Result.STOP;
        }
        return recipe.isOutOfStock() ? Result.WAIT : Result.TRADED;
    }
    
    /**
     * True when the offer cannot be paid as is but can after un-crafting storage blocks (emerald, iron, gold...,
     * 9 per block), and the server can do the conversion.
     */
    private boolean emeraldBlocksCoverShortage(MerchantOffer recipe) {
        if (!BulkTradeClient.availableFlags() || recipe.isOutOfStock()) {
            return false;
        }
        boolean needed = false;
        for (ItemStack cost : new ItemStack[]{recipe.getCostA(), recipe.getCostB()}) {
            if (cost.isEmpty() || hasEnoughItemsInInventory(cost)) {
                continue;
            }
            net.minecraft.world.item.Item block = EmeraldBlocks.blockOf(cost.getItem());
            if (block == null || !EmeraldBlocks.decompressAllowed(cost.getItem())) {
                return false;
            }
            int have = 0, blocks = 0;
            for (int i = menu.slots.size() - 36; i < menu.slots.size(); i++) {
                ItemStack in = menu.getSlot(i).getItem();
                if (in.is(cost.getItem())) have += in.getCount();
                else if (in.is(block) && cc.cassian.trading.network.ItemGuard.isPlain(in)) blocks += in.getCount();
            }
            if (EmeraldBlocks.blocksToConvert(cost.getCount(), have, blocks, EmeraldBlocks.perOf(cost.getItem())) <= 0) {
                return false;
            }
            needed = true;
        }
        return needed;
    }

    private boolean inputSlotsAreEmpty() {
        boolean result =
            menu.getSlot(0).getItem().isEmpty()
        &&  menu.getSlot(1).getItem().isEmpty()
        &&  menu.getSlot(2).getItem().isEmpty();
        return result;
               
    }

    private boolean hasEnoughItemsInInventory(MerchantOffer recipe) {
        if (!hasEnoughItemsInInventory(recipe.getCostA()))
            return false;
        if (!hasEnoughItemsInInventory(recipe.getCostB()))
            return false;
        return true;
    }
    
    private boolean hasEnoughItemsInInventory(ItemStack stack) {
        int remaining=stack.getCount();
        for (int i=menu.slots.size()-36; i<menu.slots.size(); i++) {
            ItemStack invstack=menu.getSlot(i).getItem();
            if (invstack==null)
                continue;
            if (areItemStacksMergable(stack, invstack)) {
                //System.out.println("taking "+invstack.getCount()+" items from slot # "+i);
                remaining-=invstack.getCount();
            }
            if (remaining<=0)
                return true;
        }
        return false;
    }

    private boolean canReceiveOutput(ItemStack stack) {
        int remaining=stack.getCount();
        for (int i=menu.slots.size()-36; i<menu.slots.size(); i++) {
            ItemStack invstack=menu.getSlot(i).getItem();
            if (invstack==null || invstack.isEmpty()) {
                //System.out.println("can put result into empty slot "+i);
                return true;
            }
            if (areItemStacksMergable(stack, invstack)
            &&  stack.getMaxStackSize() >= stack.getCount() + invstack.getCount()) {
                //System.out.println("Can merge "+(invstack.getMaxStackSize()-invstack.getCount())+" items with slot "+i);
                remaining-=(invstack.getMaxStackSize()-invstack.getCount());
            }
            if (remaining<=0)
                return true;
        }
        return false;
    }
    
    private void transact(MerchantOffer recipe, boolean dropResult) {
        //System.out.println("fill input slots called");
        int putback0, putback1=-1;
        putback0=fillSlot(0, recipe.getCostA());
        putback1=fillSlot(1, recipe.getCostB());

        if (dropResult) {
            // Pick the result up and throw it out of the window.
            slotClick(2);
            budget.spend(1);
            this.slotClicked(null, -999, 0, PICKUP);
        } else {
            getslot(2, recipe.getResult(), putback0, putback1);
        }
        //System.out.println("putting back to slot "+putback0+" from 0, and to "+putback1+"from 1");
        if (putback0!=-1) {
            slotClick(0);
            slotClick(putback0);
        }
        if (putback1!=-1) {
            slotClick(1);
            slotClick(putback1);
        }
    }

    /**
     * 
     * @param slot - the number of the (trading) slot that should receive items
     * @param stack - what the trading slot should receive
     * @return the number of the inventory slot into which these items should be put back
     * after the transaction. May be -1 if nothing needs to be put back.
     */
    private int fillSlot(int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return -1; // no second cost: nothing to move (this used to send two pointless clicks)
        }
        int remaining=stack.getCount();
        for (int i=menu.slots.size()-36; i<menu.slots.size(); i++) {
            ItemStack invstack=menu.getSlot(i).getItem();
            if (invstack==null)
                continue;
            boolean needPutBack=false;
            if (areItemStacksMergable(stack, invstack)) {
                if (stack.getCount()+invstack.getCount() > stack.getMaxStackSize())
                    needPutBack=true;
                remaining-=invstack.getCount();
                // System.out.println("taking "+invstack.getCount()+" items from slot # "+i+", remaining is now "+remaining);
                slotClick(i);
                slotClick(slot);
            }
            if (needPutBack) {
                slotClick(i);
            }
            if (remaining<=0)
                return remaining<0 ? i : -1;
        }
        // We should not be able to arrive here, since hasEnoughItemsInInventory should have been
        // called before fillSlot. But if we do, something went wrong; in this case better do a bit less.
        return -1;
    }
    
    private boolean areItemStacksMergable(ItemStack a, ItemStack b) {
        if (a==null || b==null)
            return false;
        if (a.getItem() == b.getItem()
        &&  (!a.isDamageableItem() || a.getDamageValue()==b.getDamageValue())
        &&   ItemStack.isSameItemSameComponents(a, b))
            return true;
        return false;
    }
    
    private void getslot(int slot, ItemStack stack, int... forbidden) {
        int remaining=stack.getCount();
        slotClick(slot);
        for (int i=menu.slots.size()-36; i<menu.slots.size(); i++) {
            ItemStack invstack=menu.getSlot(i).getItem();
            if (invstack==null || invstack.isEmpty()) {
                continue;
            }
            if (areItemStacksMergable(stack, invstack)
                && invstack.getCount() < invstack.getMaxStackSize()
            ) {
                // System.out.println("Can merge "+(invstack.getMaxStackSize()-invstack.getCount())+" items with slot "+i);
                remaining-=(invstack.getMaxStackSize()-invstack.getCount());
                slotClick(i);
            }
            if (remaining<=0)
                return;
        }
        
        // When looking for an empty slot, don't take one that we want to put some input back to.
        for (int i=menu.slots.size()-36; i<menu.slots.size(); i++) {
            boolean isForbidden=false;
            for (int f:forbidden) {
                if (i==f)
                    isForbidden=true;
            }
            if (isForbidden)
                continue;
            ItemStack invstack=menu.getSlot(i).getItem();
            if (invstack==null || invstack.isEmpty()) {
                slotClick(i);
                // System.out.println("putting result into empty slot "+i);
                return;
            }
        }
    }
    
    private void slotClick(int slot) {
        budget.spend(1);
        this.slotClicked(null, slot, 0, PICKUP);
    }
}
