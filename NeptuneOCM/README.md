# NeptuneOCM

Neptune addon: kits listed in `config.yml` use OldCombatMechanics' 1.8 combat.

## Build
1. Copy your OldCombatMechanics jar to `libs/OldCombatMechanics.jar`.
2. `mvn clean package` (JDK 25) -> `target/NeptuneOCM-1.0.0.jar`
3. Drop it in `plugins/` next to Neptune and OldCombatMechanics.

## Config
- `modeset`: OCM modeset to apply (default `old`)
- `kits`: Neptune kit names, or `"*"` for all

`/neptuneocm` opens a menu of all Neptune kits; click one to enable/disable 1.8 combat (saved to config.yml).
Also `/neptuneocm reload` and `/neptuneocm list` (perm `neptuneocm.admin`).
