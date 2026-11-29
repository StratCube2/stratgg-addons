package dev.stratcube.neptunebedwars;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Egg;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/** Follows a thrown bridge egg and lays a line of blocks along its flight path. */
final class BridgeEggTask extends BukkitRunnable {

    private final NeptuneBedwars plugin;
    private final BedwarsSession session;
    private final Egg egg;
    private final Player thrower;
    private final Material block;
    private Location previous;
    private int ticks;
    private int placedCount;

    BridgeEggTask(NeptuneBedwars plugin, BedwarsSession session, Egg egg, Player thrower, Material block) {
        this.plugin = plugin;
        this.session = session;
        this.egg = egg;
        this.thrower = thrower;
        this.block = block;
        this.previous = egg.getLocation().clone();
    }

    @Override
    public void run() {
        Settings s = plugin.settings();
        if (!egg.isValid() || session.isClosed() || ++ticks > s.eggMaxTicks || placedCount >= s.eggMaxBlocks) {
            cancel();
            return;
        }

        Location now = egg.getLocation();
        Vector from = previous.toVector();
        Vector delta = now.toVector().subtract(from);
        int steps = Math.max(1, (int) Math.ceil(delta.length() / 0.5));

        for (int i = 1; i <= steps && placedCount < s.eggMaxBlocks; i++) {
            Vector p = from.clone().add(delta.clone().multiply(i / (double) steps));
            Location at = new Location(now.getWorld(), p.getX(), Math.floor(p.getY()) + s.eggYOffset, p.getZ());
            // Don't wall the thrower in at the start of the throw.
            if (thrower.isOnline() && thrower.getLocation().distanceSquared(at) < s.eggStartDistance * s.eggStartDistance) {
                continue;
            }
            if (session.placeBridge(at, block)) {
                placedCount++;
                at.getWorld().playSound(at, Sound.BLOCK_WOOL_PLACE, 0.6f, 1f);
            }
        }
        previous = now.clone();
    }
}
