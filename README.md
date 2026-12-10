# Villager Trading Plus

<center text-align='center'>
<a href='https://modrinth.com/mod/clickthrough+/versions?l=fabric'><img alt="fabric" height="56" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/fabric_vector.svg"></a>
<a href='https://modrinth.com/mod/clickthrough+/versions?l=neoforge&l=forge'><img alt="forge" height="56" src="https://resources.godsted.com/modrinth/NeoForge2.svg"></a>

</center><br>

This mod allows for trading with Villagers with just one click: click a trade (left or right button, each can be turned off in the config) to select it and trade it once. Optionally (`holdToRepeat`, off by default) holding the button for `holdStartDelayTicks` (0-40, default 10) starts repeating it, then it repeats every `repeatDelayTicks` (0-40, default 6). It's great for quickly trading entire double chests of crops to farmers, or Paper to librarians.

- **Shift + click:** trades a whole stack of the result item (`shiftClickTradesStack`).
- **Retry button:** the button under the trading screen trades the selected offer in whole batches (stacks) every `repeatDelayTicks` (the same speed setting as holding a trade) until nothing more can be traded (not enough items, no room). An out-of-stock offer does not stop it, so it waits for the villager to restock, and gives up after `retryOutOfStockTimeoutTicks` (default 600, 0 = never). Leaving the screen or selecting another offer cancels it.
- **Never hammers the server:** the client sends at most `maxPacketsPerTick` click packets per tick (default 20 = 400 per second, hard cap), the offer is only re-selected on the server when it changes, and no pointless clicks are sent. On a server with the mod, bulk requests are one packet and the server spreads them over ticks, one job per player. You pick the speed in Mod Menu (`bulkTradesPerTick`, default 48; 2048 makes even x27 near instant), and the server owner caps it with `serverMaxTradesPerTick` (default 256). To allow instant x27 on a server, raise that cap in the server's `villager_trading_plus.toml`.
- **Bulk buttons (x1 / x9 / x27):** under the Retry button, buy that many stacks of the selected offer in one click. When the mod is also installed on the server (singleplayer counts), it is a single packet and the server does all the trades at once. Without it, the client falls back to doing the trades itself, a few per tick (slower). Server option: `allowBulkTrade`.
- **Q + x1 / x9 / x27:** hold the drop key while pressing a bulk button and the bought items are thrown on the ground (merged into full stacks) instead of going into your inventory. With the mod on the server it is one packet and works with a full inventory.
- **Storage blocks pay for trades:** when an offer costs emeralds, or an item listed in `config/villagertrading-decraft.json`, and you are short, the server turns the minimum number of that material's blocks in your inventory into items and the trade goes through. Needs the mod on the server. The file ships with iron only; add entries like `{"item": "minecraft:gold_ingot", "block": "minecraft:gold_block", "per": 9}` (`per` = items one block gives, 2-64). A broken file is never overwritten, it falls back to iron. Options: `decompressEmeraldBlocks`, `decompressMaterialBlocks` (master switch for the file).
- **Emeralds back into blocks:** when a bulk trade that pays emeralds ends (e.g. selling iron), your loose emeralds are crafted into emerald blocks, nine per block. Option: `compressEmeraldBlocks`.
- **Drop key:** hold the drop key while trading and the traded item is thrown on the ground instead of going into your inventory.
- **Ctrl** temporarily disables the mod.

Villager Trading Plus works clientside, and does not need to be installed on the server. Installing it on the server too makes the x9 / x27 buttons fast.

## Installation

ClickThrough Plus is a completely clientside mod for Fabric and NeoForge.
- On Fabric, [Fabric API](https://modrinth.com/mod/fabric-api) is required.
- On NeoForge, no dependencies are required.
- On Fabric, the settings screen needs [Mod Menu](https://modrinth.com/mod/mod-menu) and [Cloth Config](https://modrinth.com/mod/cloth-config). Without them, edit the TOML file in your config folder.

## Credits

If it's not obvious, this is a port of Giselbaer's Easy Villager Trading to Architectury 1.21, allowing for the mod to be used on both loaders. Easy Villager Trading is available under the [MIT License](https://github.com/gbl/EasierVillagerTrading/blob/fabric_1_20/LICENSE).

Mod Menu/Cloth Config integration is based on the integration present in [idwtialsimmoedm](https://modrinth.com/mod/idwtialsimmoedm) under its [MIT License](https://github.com/gliscowo/idwtialsimmoedm/blob/1.21/LICENSE).
