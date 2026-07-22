# LazyMC Total Levels Tracker

Tracks a per-player lifetime total of all XP ever earned, completely independent of the player's current XP. Only positive gains (orbs picked up, `/xp add ... points`, trading, etc.) ever add to it — nothing ever subtracts. Death, enchanting, and anvil use never touch it.

`/totallevels` converts that lifetime total back into "the level you'd be at if it had never been spent or lost", using the inverse of vanilla's level-to-XP curve. Stored as one small JSON file per player under the world save folder, not in vanilla player data.

## Features

- Lifetime XP tracking per player
- Independent of current XP — survives death, enchanting, anvil use
- `/totallevels` command displays lifetime XP as a level
- JSON storage per player in world save folder
- Pairs with [No Death XP Drop](https://github.com/CRAZYLAZYAZY/lazymc-no-death-xp-drop) to close the dropped-XP loophole

## Compatibility

| | |
|---|---|
| Minecraft | 1.21.11 |
| Loader | Fabric 0.19.3+ |
| Dependencies | Fabric API |
| Server/Client | Both |

## Install

1. Download the `.jar` from [Modrinth](https://modrinth.com/mod/lazymc-total-levels-tracker) or [CurseForge](https://curseforge.com/minecraft/mc-mods/lazymc-total-levels-tracker)
2. Drop into `mods/` folder
3. Done. Use `/totallevels` to see your lifetime level.

## License

MIT
