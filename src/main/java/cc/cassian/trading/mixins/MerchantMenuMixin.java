package cc.cassian.trading.mixins;

import cc.cassian.trading.VillagerTrading;
import cc.cassian.trading.network.EmeraldBlocks;
import cc.cassian.trading.network.ItemGuard;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Server: before an offer's payment is moved into the trade slots, turn emerald blocks into emeralds if short. */
@Mixin(MerchantMenu.class)
public abstract class MerchantMenuMixin {
    @Shadow
    @Final
    private Merchant trader;

    @Shadow
    public abstract MerchantOffers getOffers();

    @Inject(method = "tryMoveItems", at = @At("HEAD"))
    private void vtp$unCraftEmeraldBlocks(int index, CallbackInfo ci) {
        if (!(VillagerTrading.CONFIG.decompressEmeraldBlocks || VillagerTrading.CONFIG.decompressMaterialBlocks) || !(trader.getTradingPlayer() instanceof ServerPlayer player)) {
            return;
        }
        MerchantOffers offers = getOffers();
        if (offers != null && index >= 0 && index < offers.size()) {
            EmeraldBlocks.prepare(player, (MerchantMenu) (Object) this, offers.get(index));
        }
    }

    //? if >=26.3 {
    /** Selecting a trade fills the payment slots with anything of the right item type: skip other mods' items. */
    @Redirect(method = "moveFromInventoryToPaymentSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/trading/ItemCost;test(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean vtp$keepLumenItems(ItemCost cost, ItemStack stack) {
        return !ItemGuard.isLumenItem(stack) && cost.test(stack);
    }
    //?}
}
