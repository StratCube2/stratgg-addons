# NeptuneBedwars

Add-on for Neptune (same style as NeptuneOCM). Build: `mvn package` (Java 25, Paper 26.2).
Drop the jar next to Neptune in `plugins/`.

## Turning the mode on
A match runs in bedwars mode if its kit has Neptune's **Bedwars** rule on, or the kit name is in `kits:` in config.yml.

## Setup (per base arena, standing inside it)
    /nbw gen add <arena> <iron|gold|diamond|emerald> [red|blue|none]
    /nbw shop add <arena> [shop]     # look at the block; it becomes the shop chest
    /nbw gen list <arena>   /nbw shop list <arena>   /nbw gen remove <arena> <id>
    /nbw status   /nbw reload

Use the BASE arena name. Duplicates (arena#N) get the same generators/shops shifted automatically.
If you use duplicates, re-copy them after adding a shop chest so the chest block is in the snapshot
(the plugin also re-places the chest at match start if it is missing).

## How it hooks Neptune
- MatchStartEvent -> session created, generators start. MatchEndEvent -> session closed, drops + tracked blocks removed.
- MatchNewRoundStartEvent -> timers and tracked blocks reset.
- Public: `NeptuneBedwars.isArenaInPlay(IArena)` and `NeptuneBedwars.isBedwarsMatch(IMatch)`.

## Items
- Fireball: right-click a Fire Charge. Only player-placed blocks break; glass/end stone/obsidian are blast-proof; beds are untouched.
- Bridge egg: right-click an Egg. Lays team-coloured wool along its flight.
- Shops/prices: `shops:` in config.yml. Generator speeds: `generators:`.

## Not done yet (planned next)
Upgrades (a per-team generator speed hook already exists in BedwarsSession.setTeamSpeed) and traps.
