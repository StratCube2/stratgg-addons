package dev.stratcube.neptuneocm;

import dev.lrxh.api.kit.IKit;
import dev.lrxh.api.match.IMatch;
import dev.lrxh.api.match.participant.IParticipant;
import kernitus.plugin.OldCombatMechanics.api.OldCombatMechanicsAPI;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Applies / removes OCM per-player module overrides for players in matches of configured kits.
 * Overrides are in-memory only (OCM clears them on quit), so nothing persists across restarts.
 * Call everything from the main server thread.
 */
final class CombatManager {

    private record Applied(IMatch match, Set<String> modules) {}

    private final NeptuneOCM plugin;
    private final OldCombatMechanicsAPI api;
    private final Map<UUID, Applied> applied = new ConcurrentHashMap<>();

    private String modeset = "old";
    private boolean allKits;
    private final Set<String> kits = new LinkedHashSet<>();

    CombatManager(NeptuneOCM plugin, OldCombatMechanicsAPI api) {
        this.plugin = plugin;
        this.api = api;
    }

    void reload() {
        modeset = plugin.getConfig().getString("modeset", "old").toLowerCase(Locale.ROOT);
        kits.clear();
        allKits = false;
        for (String k : plugin.getConfig().getStringList("kits")) {
            if (k.equals("*")) allKits = true;
            else kits.add(k.toLowerCase(Locale.ROOT));
        }

        boolean exists = api.getModesetNames().stream().anyMatch(n -> n.equalsIgnoreCase(modeset));
        if (!exists) {
            plugin.getLogger().warning("OCM has no modeset named '" + modeset + "' (available: "
                    + api.getModesetNames() + "). Kits will get no 1.8 combat until this is fixed.");
        }
    }

    boolean usesOcm(IKit kit) {
        if (kit == null) return false;
        return allKits || kits.contains(kit.getName().toLowerCase(Locale.ROOT));
    }

    /**
     * Enables/disables a kit and saves it to config.yml.
     * If the config was "*" (all kits), it's expanded to the explicit list of {@code allKitNames} first.
     */
    void setKitEnabled(String kitName, boolean enabled, java.util.Collection<String> allKitNames) {
        if (allKits) {
            allKits = false;
            kits.clear();
            for (String n : allKitNames) kits.add(n.toLowerCase(Locale.ROOT));
        }
        String key = kitName.toLowerCase(Locale.ROOT);
        if (enabled) kits.add(key);
        else kits.remove(key);

        plugin.getConfig().set("kits", new ArrayList<>(kits));
        plugin.saveConfig();
    }

    /** Modules listed by the configured OCM modeset, limited to ones the API accepts. */
    private Set<String> modulesForModeset() {
        Plugin ocm = Bukkit.getPluginManager().getPlugin("OldCombatMechanics");
        if (ocm == null) return Set.of();
        ConfigurationSection sets = ocm.getConfig().getConfigurationSection("modesets");
        if (sets == null) return Set.of();

        Set<String> valid = api.getModuleNames();
        Set<String> result = new LinkedHashSet<>();
        for (String key : sets.getKeys(false)) {
            if (!key.equalsIgnoreCase(modeset)) continue;
            for (String module : sets.getStringList(key)) {
                if (valid.contains(module)) result.add(module);
                else plugin.getLogger().warning("Modeset '" + key + "' lists unknown/non-configurable module: " + module);
            }
        }
        return result;
    }

    void applyToMatch(IMatch match) {
        boolean use = usesOcm(match.getKit());
        for (IParticipant participant : match.getParticipants()) {
            Player player = Bukkit.getPlayer(participant.getPlayerUUID());
            if (player == null) continue;
            if (use) apply(player, match);
            else clear(player.getUniqueId(), null);
        }
    }

    void clearMatch(IMatch match) {
        for (IParticipant participant : match.getParticipants()) {
            clear(participant.getPlayerUUID(), match);
        }
    }

    private void apply(Player player, IMatch match) {
        clear(player.getUniqueId(), null); // drop anything from a previous match first
        Set<String> modules = modulesForModeset();
        for (String module : modules) {
            api.forceEnableModuleForPlayer(player, module);
        }
        applied.put(player.getUniqueId(), new Applied(match, modules));
    }

    /** @param onlyIfMatch if non-null, only clear when the player was applied for that match. */
    void clear(UUID uuid, IMatch onlyIfMatch) {
        Applied entry = applied.get(uuid);
        if (entry == null) return;
        if (onlyIfMatch != null && !entry.match().getUuid().equals(onlyIfMatch.getUuid())) return;

        applied.remove(uuid);
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) return; // OCM already cleared it on quit
        for (String module : entry.modules()) {
            api.clearModuleOverrideForPlayer(player, module);
        }
    }

    void forget(UUID uuid) {
        applied.remove(uuid);
    }

    /** Clears players whose match ended or who forfeited / disconnected from it. */
    void sweep() {
        for (UUID uuid : new ArrayList<>(applied.keySet())) {
            Applied entry = applied.get(uuid);
            if (entry == null) continue;
            IMatch match = entry.match();
            IParticipant participant = match.getParticipant(uuid);
            if (match.isEnded() || participant == null || participant.isLeft() || participant.isDisconnected()) {
                clear(uuid, null);
            }
        }
    }

    void clearAll() {
        for (UUID uuid : new ArrayList<>(applied.keySet())) clear(uuid, null);
    }

    String getModeset() { return modeset; }
    boolean isAllKits() { return allKits; }
    Set<String> getKits() { return kits; }
    int activeCount() { return applied.size(); }
}
