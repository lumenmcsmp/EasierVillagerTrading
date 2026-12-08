//? fabric {
//? if >=26.3 {
package cc.cassian.trading.client.fabric;

import cc.cassian.trading.VillagerTrading;
import cc.cassian.trading.config.ModConfig;
import dev.lumenmc.ui.config.ConfigBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** LumenUI screen for {@link ModConfig}. Never touch this class unless LumenUI is loaded. */
final class LumenConfigScreen {

    private static final String KEY = "villagertradingplus.config.";

    private LumenConfigScreen() {}

    static Screen create(Screen parent) {
        ModConfig c = VillagerTrading.CONFIG;
        return ConfigBuilder.create(Component.translatable(KEY + "title"))
                .onSave(c::save)
                .section(Component.translatable(KEY + "general").getString())
                .toggle(label("enabled"), () -> c.enabled, v -> c.enabled = v, true).tooltip(label("enabled.tooltip"))
                .toggle(label("tradeOnLeftClick"), () -> c.tradeOnLeftClick, v -> c.tradeOnLeftClick = v, true)
                .toggle(label("tradeOnRightClick"), () -> c.tradeOnRightClick, v -> c.tradeOnRightClick = v, true)
                .toggle(label("holdToRepeat"), () -> c.holdToRepeat, v -> c.holdToRepeat = v, false)
                .integer(label("holdStartDelayTicks"), () -> c.holdStartDelayTicks, v -> c.holdStartDelayTicks = v, 10, 0, 40)
                .tooltip(label("holdStartDelayTicks.tooltip"))
                .integer(label("repeatDelayTicks"), () -> c.repeatDelayTicks, v -> c.repeatDelayTicks = v, 6, 0, 40)
                .tooltip(label("repeatDelayTicks.tooltip"))
                .toggle(label("shiftClickTradesStack"), () -> c.shiftClickTradesStack, v -> c.shiftClickTradesStack = v, true)
                .tooltip(label("shiftClickTradesStack.tooltip"))
                .toggle(label("showRetryButton"), () -> c.showRetryButton, v -> c.showRetryButton = v, true)
                .integer(label("retryOutOfStockTimeoutTicks"), () -> c.retryOutOfStockTimeoutTicks,
                        v -> c.retryOutOfStockTimeoutTicks = v, 600, 0, 1_000_000)
                .tooltip(label("retryOutOfStockTimeoutTicks.tooltip"))
                .integer(label("maxTradesPerTick"), () -> c.maxTradesPerTick, v -> c.maxTradesPerTick = v, 8, 1, 2048)
                .tooltip(label("maxTradesPerTick.tooltip"))
                .integer(label("maxPacketsPerTick"), () -> c.maxPacketsPerTick, v -> c.maxPacketsPerTick = v, 20, 6, 2000)
                .tooltip(label("maxPacketsPerTick.tooltip"))
                .integer(label("bulkTradesPerTick"), () -> c.bulkTradesPerTick, v -> c.bulkTradesPerTick = v, 48, 1, 2048)
                .tooltip(label("bulkTradesPerTick.tooltip"))
                .integer(label("serverMaxTradesPerTick"), () -> c.serverMaxTradesPerTick, v -> c.serverMaxTradesPerTick = v, 256, 1, 2048)
                .tooltip(label("serverMaxTradesPerTick.tooltip"))
                .integer(label("serverTradesPerTick"), () -> c.serverTradesPerTick, v -> c.serverTradesPerTick = v, 48, 1, 2048)
                .tooltip(label("serverTradesPerTick.tooltip"))
                .toggle(label("showBulkButtons"), () -> c.showBulkButtons, v -> c.showBulkButtons = v, true)
                .toggle(label("showFavorites"), () -> c.showFavorites, v -> c.showFavorites = v, true)
                .tooltip(label("showFavorites.tooltip"))
                .toggle(label("allowBulkTrade"), () -> c.allowBulkTrade, v -> c.allowBulkTrade = v, true)
                .tooltip(label("allowBulkTrade.tooltip"))
                .toggle(label("dropKeyDropsResult"), () -> c.dropKeyDropsResult, v -> c.dropKeyDropsResult = v, true)
                .tooltip(label("dropKeyDropsResult.tooltip"))
                .build(parent);
    }

    private static Component label(String key) {
        return Component.translatable(KEY + key);
    }
}
//?}
//?}
