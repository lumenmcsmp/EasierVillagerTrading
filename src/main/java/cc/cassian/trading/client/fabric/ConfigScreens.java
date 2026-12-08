//? fabric {
package cc.cassian.trading.client.fabric;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** Picks the config screen the installed libraries can show; null means there is none (edit the TOML file). */
final class ConfigScreens {

    private ConfigScreens() {}

    static Screen create(Screen parent) {
        //? if >=26.3 {
        if (FabricLoader.getInstance().isModLoaded("lumenui")) return LumenConfigScreen.create(parent);
        //?} else {
        /*if (FabricLoader.getInstance().isModLoaded("cloth-config")) return ClothConfigScreen.create(parent);
        *///?}
        return null;
    }
}
//?}
