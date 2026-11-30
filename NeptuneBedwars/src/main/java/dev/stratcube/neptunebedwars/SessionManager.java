package dev.stratcube.neptunebedwars;

import dev.lrxh.api.NeptuneAPI;
import dev.lrxh.api.NeptuneAPIProvider;
import dev.lrxh.api.arena.IArena;
import dev.lrxh.api.kit.IKit;
import dev.lrxh.api.kit.IKitRule;
import dev.lrxh.api.match.IMatch;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.*;

/** Tracks which Neptune matches are in bedwars mode. This is the "is this arena in play" hook. */
final class SessionManager {

    private final NeptuneBedwars plugin;
    private final Map<UUID, BedwarsSession> byMatch = new HashMap<>();

    SessionManager(NeptuneBedwars plugin) {
        this.plugin = plugin;
    }

    private NeptuneAPI api() {
        return NeptuneAPIProvider.getAPI();
    }

    boolean isBedwarsKit(IKit kit) {
        if (kit == null) return false;
        if (plugin.settings().isBedwarsKitName(kit.getName())) return true;
        if (kit.getRule() != null) {
            for (Map.Entry<IKitRule, Boolean> e : kit.getRule().entrySet()) {
                if ("bedwars".equals(e.getKey().getSaveName()) && Boolean.TRUE.equals(e.getValue())) return true;
            }
        }
        return false;
    }

    static String baseName(String arenaName) {
        int i = arenaName.indexOf('#');
        return i < 0 ? arenaName : arenaName.substring(0, i);
    }

    BedwarsSession start(IMatch match) {
        BedwarsSession existing = byMatch.get(match.getUuid());
        if (existing != null) return existing;

        IArena arena = match.getArena();
        if (arena == null || arena.getMin() == null || arena.getMax() == null) return null;
        if (!isBedwarsKit(match.getKit())) return null;

        String base = baseName(arena.getName());
        if (!plugin.data().hasData(base)) return null;

        IArena baseArena = api().getArenaService().getArenaByName(base);
        if (baseArena == null || baseArena.getMin() == null) return null;

        // Duplicates are pasted at an x/z offset from the base arena (same y), so shift our points by that.
        double dx = 0, dz = 0;
        if (!arena.getName().equalsIgnoreCase(baseArena.getName())) {
            dx = arena.getMin().getX() - baseArena.getMin().getX();
            dz = arena.getMin().getZ() - baseArena.getMin().getZ();
        }

        BedwarsSession session = new BedwarsSession(plugin, match, arena, base, dx, dz,
                plugin.data().generators(base), plugin.data().shops(base));
        byMatch.put(match.getUuid(), session);
        plugin.getLogger().info("Bedwars mode started on arena " + arena.getName() + " ("
                + session.generatorCount() + " generators, " + session.shopCount() + " shops)");
        return session;
    }

    void stop(IMatch match) {
        BedwarsSession s = byMatch.remove(match.getUuid());
        if (s != null) s.close();
    }

    void restartRound(IMatch match) {
        BedwarsSession s = byMatch.get(match.getUuid());
        if (s != null) s.resetRound();
    }

    /** Picks up matches that were already running (e.g. after /reload). */
    void attachRunningMatches() {
        NeptuneAPI api = api();
        if (api == null) return;
        for (IMatch m : api.getMatchService().getActiveMatches()) {
            if (!m.isEnded()) start(m);
        }
    }

    void tick(int deltaTicks) {
        Iterator<Map.Entry<UUID, BedwarsSession>> it = byMatch.entrySet().iterator();
        while (it.hasNext()) {
            BedwarsSession s = it.next().getValue();
            if (s.match().isEnded()) {
                it.remove();
                s.close();
                continue;
            }
            s.tick(deltaTicks);
        }
    }

    void stopAll() {
        for (BedwarsSession s : byMatch.values()) s.close();
        byMatch.clear();
    }

    // ---- lookups ----------------------------------------------------------

    BedwarsSession forPlayer(Player player) {
        NeptuneAPI api = api();
        if (api == null) return null;
        IMatch match = api.getMatchService().getMatchApi(player);
        if (match == null || match.getParticipant(player) == null) return null;
        BedwarsSession s = byMatch.get(match.getUuid());
        return s == null || s.isClosed() ? null : s;
    }

    /** Finds the bedwars session even for spectators or players who are not participants. */
    BedwarsSession forPlayerInMatch(Player player) {
        NeptuneAPI api = api();
        if (api == null) return null;
        IMatch match = api.getMatchService().getMatchApi(player);
        if (match == null) return null;
        BedwarsSession s = byMatch.get(match.getUuid());
        if (s == null || s.isClosed()) return null;
        return s;
    }

    BedwarsSession at(Location loc) {
        for (BedwarsSession s : byMatch.values()) if (!s.isClosed() && s.contains(loc)) return s;
        return null;
    }

    BedwarsSession forMatch(IMatch match) {
        return byMatch.get(match.getUuid());
    }

    /** True while any match is running bedwars mode on this arena (base name or duplicate name). */
    boolean isArenaInPlay(String arenaName) {
        String base = baseName(arenaName);
        for (BedwarsSession s : byMatch.values()) if (s.arenaName().equalsIgnoreCase(base)) return true;
        return false;
    }

    int activeCount() { return byMatch.size(); }
}
