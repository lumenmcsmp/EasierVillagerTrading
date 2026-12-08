package cc.cassian.trading.network;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Which stacks the automation must leave alone. */
public final class ItemGuard {
    private ItemGuard() {}

    /**
     * An item another Lumen mod builds on a vanilla base (backpack, power item, Magic Mirror, place marker), recognised
     * by its custom_data alone: it is never auto-filled as payment, so a mirror is not sold as "a compass".
     */
    public static boolean isLumenItem(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        var tag = data.copyTag();
        return tag.contains("lumenbackpacks") || tag.contains("lumenmirror");
    }

    /** No name, data or anything else on it: only these are crafted or un-crafted, so nothing gets wiped. */
    public static boolean isPlain(ItemStack stack) {
        return stack.getComponentsPatch().isEmpty();
    }
}
