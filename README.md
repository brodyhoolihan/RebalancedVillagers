# Villager Trades for Minecraft 26.3 (server-side Fabric mod)

Remove, edit or add villager trades per profession, and configure how zombie-villager curing discounts work.
Players need **no** client mod. The server needs Fabric Loader 0.20.1+, Fabric API (26.3) and Java 25.

Everything is **off by default**: `config/villagertrades.json` is created with no trade rules and curing set to vanilla.

## Build
```
gradle wrapper --gradle-version 9.8.2   # once, if you have no wrapper (needs JDK 25)
./gradlew build                          # jar in build/libs/
```
Put `villager-trades-1.0.0.jar` (not `-sources`) in the server's `mods/` folder.

## Commands (op / `villagertrades.admin` permission)
- `/villagertrades reload` re-reads the config
- `/villagertrades trades <profession> <level>` lists the vanilla trade ids that profession can roll, e.g. `minecraft:fletcher/1/stick_emerald`.
  The items are in the game's data: `data/minecraft/villager_trade/<id>.json`
  (e.g. https://github.com/misode/mcmeta/tree/data/data/minecraft/villager_trade).

## Curing
```json
"cure": {
  "enabled": true,
  "maxCures": 3,
  "emeraldDiscountPerCure": 4,
  "replaceVanillaDiscount": true
}
```
| field | meaning |
|---|---|
| `enabled` | `false` = completely vanilla curing |
| `maxCures` | how many cures of the **same villager by the same player** count. `1` = like vanilla, `-1` = unlimited |
| `emeraldDiscountPerCure` | each counted cure lowers the price of **every** trade of that villager by this many items of the first cost slot. The price never drops below 1 |
| `replaceVanillaDiscount` | `true` = vanilla's own cure reputation is switched off so only your numbers apply. `false` = yours stacks on top of vanilla's |

Reference point: vanilla's single cure gives reputation 125, so the discount is `floor(125 x priceMultiplier)`: about **6** on normal trades (multiplier 0.05) but **25** on trades with multiplier 0.2. Yours is a flat amount on every trade.

Cure counts are stored on the villager (saved with the world, and carried through zombification and curing). Villagers cured *before* you enabled this have count 0, and keep their vanilla gossip.

## Trade rules
Rules go in the `rules` list and run in file order.

| field | applies to | meaning |
|---|---|---|
| `enabled` | all | `false` skips the rule |
| `comment` | all | shown in log messages |
| `action` | all | `remove`, `edit` or `add` |
| `profession` | all | `"minecraft:fletcher"`, a modded id, or `"*"` (remove/edit only) |
| `level` | all | `1`-`5`; `0` = every level (remove/edit only; `add` needs a level) |
| `match` | remove/edit | which existing trades. Omit to hit all in scope |
| `set` | edit | fields to overwrite; anything omitted is kept |
| `trade` | add | the new trade |
| `chance` | add | 0.0-1.0, probability a villager gets it when rolling that level (default 1.0) |

`match` fields (all optional, all must match): `result`, `costA`, `costB` (item ids), `resultCount`, `costACount`, `costBCount`, `enchantment`.
Trade spec (`set`/`trade`): `costA`, `costB`, `result` as `{ "item": "minecraft:oak_log", "count": 32 }` (`result` may add `"enchantments": {"minecraft:mending": 1}`), plus `maxUses`, `xp`, `priceMultiplier`. In `set`, `"clearCostB": true` drops the second cost.

### Examples
Fletcher: villager wants logs instead of sticks (the vanilla trade is 32 sticks for 1 emerald). Disabled, so nothing changes until you flip it:
```json
{
  "enabled": false,
  "comment": "fletcher: sticks -> oak logs",
  "action": "edit",
  "profession": "minecraft:fletcher",
  "level": 1,
  "match": { "costA": "minecraft:stick" },
  "set": { "costA": { "item": "minecraft:oak_log", "count": 32 } }
}
```
Remove all Mending book trades: `{ "action": "remove", "profession": "minecraft:librarian", "match": { "enchantment": "minecraft:mending" } }`

Wipe a profession's level: `{ "action": "remove", "profession": "minecraft:farmer", "level": 3 }`

Add a trade:
```json
{
  "action": "add", "profession": "minecraft:cleric", "level": 2, "chance": 1.0,
  "trade": {
    "costA": { "item": "minecraft:diamond", "count": 2 },
    "result": { "item": "minecraft:enchanted_book", "count": 1, "enchantments": { "minecraft:unbreaking": 3 } },
    "maxUses": 4, "xp": 10, "priceMultiplier": 0.2
  }
}
```

## How it works / limits
- Since 26.1 villager trades are data (`villager_trade`, `trade_set`), so the old trade-table approach no longer exists. This mod hooks the moment a villager rolls a trade set and removes/edits each finished offer, then appends `add` rules. Removing a trade makes vanilla roll another from the pool, so levels don't come up short.
- Only **newly rolled** trades change: new villagers, new jobs, level-ups. Villagers that already rolled keep their trades.
- `add` rules attach after vanilla's roll; they cannot join vanilla's random pool (that pool is a data-pack tag). To change the pool itself, use a data pack.
- Wandering trader trades are not touched.

## Built against (not compiled)
This was written against the real 26.3 code (Fabric API 26.3 branch, Paper's 26.3 patches of the vanilla source) but **has not been compiled or run**. Three spots rely on names I could not see directly and are the first suspects if the build or startup complains:
1. `net.minecraft.world.entity.ai.village.ReputationEventType` and `Villager#onReputationEventFrom(type, source)` (`VillagerMixin`)
2. `VillagerTrade#getOffer(LootContext)` and the `LootContext` package (`VillagerTradeMixin`)
3. `ZombieVillager.conversionStarter` field name (`ZombieVillagerAccessor`)
