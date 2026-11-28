package dev.stratcube.neptuneocm;

import dev.lrxh.api.events.MatchEndEvent;
import dev.lrxh.api.events.MatchReadyEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

final class MatchListener implements Listener {

    private final CombatManager combat;

    MatchListener(CombatManager combat) {
        this.combat = combat;
    }

    // MONITOR + ignoreCancelled: only act if no other plugin cancelled the match.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMatchReady(MatchReadyEvent event) {
        combat.applyToMatch(event.getMatch());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMatchEnd(MatchEndEvent event) {
        combat.clearMatch(event.getMatch());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        combat.forget(event.getPlayer().getUniqueId());
    }
}
