### Added
- Favorite trades: a star next to each trade in the villager window. Favorited trades the villager has get a quick-select button under x1 / x9 / x27 (it only selects; then use x1 / x9 / x27). Option: `showFavorites`.
- Adjustable bulk speed: `bulkTradesPerTick` (1-2048, default 48) in Mod Menu is sent with the x9 / x27 request, and the server clamps it to `serverMaxTradesPerTick` (default 256, the owner's safety cap). Set both to 2048 for a near instant x27 (1728 trades took about 14 ms in a test). Older servers keep working: the new request is a separate packet.
- Ranges raised for the client fallback: `maxTradesPerTick` up to 2048, `maxPacketsPerTick` up to 2000 (defaults unchanged).
- x1 / x9 / x27 buttons to buy that many stacks of the selected offer. With the mod on the server it is a single packet handled server side; otherwise a slower client fallback.
- `showBulkButtons` (client) and `allowBulkTrade` (server) options.
- The mod now also loads on dedicated servers.
- Settings screen for Mod Menu + Cloth Config (Fabric).
- Left click now trades too. Left and right click can each be toggled in the config.
- Retry button on the trading screen: keeps trading the selected offer until nothing more can be traded. Out of stock does not stop it (configurable timeout).
- Hold the drop key while trading to drop the traded item on the ground.
- Configs: `tradeOnLeftClick`, `tradeOnRightClick`, `holdToRepeat`, `showRetryButton`, `retryOutOfStockTimeoutTicks`, `dropKeyDropsResult`.

- Shift + click on a trade buys a whole stack (`shiftClickTradesStack`).
- `holdStartDelayTicks`: how long to hold before repeating starts, separate from the repeat speed.
- Retry uses the same speed setting as hold-to-repeat (`repeatDelayTicks`).

- `maxTradesPerTick` (1-64, default 8): big batches (Shift + click, Retry) are spread over ticks instead of one burst.

### Changed
- Switched optional dependency from LeivurUI to LumenUI (0.3.0+).
- Retry now runs at the same speed as holding Shift on a trade (one stack per repeat, continued every tick). Its first attempt is immediate.
- A click trades once. Retry trades whole batches per attempt. Hold-to-repeat is optional and off by default.
- Shift + right click retry was replaced by the Retry button.
- Fabric builds for 26.x now target Java 25.

### Fixed
- 1.11.4: duplication fixes: a failed block un-craft or compression no longer leaves emeralds or blocks in the offhand; bulk trades never move on to another offer when short on the chosen one (with drop on, the other result was turned into the chosen item).
- 1.11.5: Q (drop key) while selling now throws the emeralds you earn on the ground (x1 / x9 / x27 and Shift+click); they are not crafted into blocks and the emeralds you hold are left alone.
- 1.11.3: LumenBackpacks backpacks/power items and Magic Mirrors are no longer auto-filled as payment when a trade is selected (the mirror was sold as a compass).
- 1.11.3: bulk trades stop when the whole result does not fit, instead of paying and losing the rest.
- 1.11.3: bulk trades stop when the player dies; results already paid for are no longer lost when the server stops mid drop.
- 1.11.3: only plain emeralds and storage blocks are crafted or un-crafted (renamed ones are left alone), and a sold out offer no longer un-crafts blocks.
- Hard cap on click packets per tick on the client (`maxPacketsPerTick`, default 20), so trading can never flood a server. `maxTradesPerTick` still applies on top.
- Server side bulk trades are queued and spread over ticks (`serverTradesPerTick`, default 48 trades per tick, one job per player). Closing the screen or walking away cancels the job.
- Trades with a single cost item no longer send two pointless slot clicks each.
- Far fewer packets: no re-select packet or input-slot shuffling when repeating the same offer, and the useless dummy SWAP click after every trade is gone.
- Mouse buttons are matched with `InputConstants` instead of hardcoded numbers, so left/right click work on 26.2+ (where left is 1 and right is 3).
- No more crash when trading with a villager that has no offers.
