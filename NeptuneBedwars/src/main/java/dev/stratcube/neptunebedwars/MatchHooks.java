package dev.stratcube.neptunebedwars;

import dev.lrxh.api.events.MatchEndEvent;
import dev.lrxh.api.events.MatchNewRoundStartEvent;
import dev.lrxh.api.events.MatchStartEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** Ties bedwars sessions to Neptune's match lifecycle. */
final class MatchHooks implements Listener {

    private final SessionManager sessions;

    MatchHooks(SessionManager sessions) {
        this.sessions = sessions;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onStart(MatchStartEvent event) {
        sessions.start(event.getMatch());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNewRound(MatchNewRoundStartEvent event) {
        sessions.restartRound(event.getMatch());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEnd(MatchEndEvent event) {
        sessions.stop(event.getMatch());
    }
}
