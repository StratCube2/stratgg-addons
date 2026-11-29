package dev.stratcube.neptunebedwars;

import dev.lrxh.api.arena.IArena;
import dev.lrxh.api.match.IMatch;
import dev.lrxh.api.match.participant.IParticipant;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * Runtime state of one Neptune match that is running in bedwars mode:
 * its live generators, shop chests, and the blocks players placed.
 * Exists from MatchStartEvent until MatchEndEvent.
 */
final class BedwarsSession {

    static final class LiveGenerator {
        final ArenaData.GeneratorDef def;
        final Settings.GeneratorType type;
        final Location location;
        double remaining;

        LiveGenerator(ArenaData.GeneratorDef def, Settings.GeneratorType type, Location location) {
            this.def = def;
            this.type = type;
            this.location = location;
            this.remaining = type.interval();
        }
    }

    private final NeptuneBedwars plugin;
    private final IMatch match;
    private final String baseArenaName;
    private final World world;
    private final double minX, minY, minZ, maxX, maxY, maxZ;
    private final double buildLimit;

    private final List<LiveGenerator> generators = new ArrayList<>();
    private final Map<Location, String> shopAt = new HashMap<>();
    private final Set<Location> placed = new HashSet<>();
    private final List<Item> spawned = new ArrayList<>();

    /** Hook for the upgrade phase: per-team multiplier applied to that team's iron/gold generators. */
    private final Map<String, Double> teamSpeed = new HashMap<>();

    private boolean closed;

    BedwarsSession(NeptuneBedwars plugin, IMatch match, IArena arena, String baseArenaName,
                   double dx, double dz, List<ArenaData.GeneratorDef> gens, List<ArenaData.ShopPoint> shops) {
        this.plugin = plugin;
        this.match = match;
        this.baseArenaName = baseArenaName;
        this.world = arena.getMin().getWorld();
        this.minX = Math.min(arena.getMin().getX(), arena.getMax().getX());
        this.minY = Math.min(arena.getMin().getY(), arena.getMax().getY());
        this.minZ = Math.min(arena.getMin().getZ(), arena.getMax().getZ());
        this.maxX = Math.max(arena.getMin().getX(), arena.getMax().getX()) + 1;
        this.maxY = Math.max(arena.getMin().getY(), arena.getMax().getY()) + 1;
        this.maxZ = Math.max(arena.getMin().getZ(), arena.getMax().getZ()) + 1;
        this.buildLimit = arena.getBuildLimit();

        for (ArenaData.GeneratorDef g : gens) {
            Settings.GeneratorType type = plugin.settings().generator(g.type());
            if (type == null) {
                plugin.getLogger().warning("Arena " + baseArenaName + " generator #" + g.id()
                        + " uses unknown type '" + g.type() + "', skipping.");
                continue;
            }
            generators.add(new LiveGenerator(g, type, new Location(world, g.x() + dx, g.y(), g.z() + dz)));
        }

        for (ArenaData.ShopPoint s : shops) {
            Location loc = new Location(world, s.x() + dx, s.y(), s.z() + dz);
            shopAt.put(loc, s.shop());
            // Shops are chests that never disappear: put the chest back if the arena didn't have one.
            Block b = loc.getBlock();
            if (b.getType() != Material.CHEST) b.setType(Material.CHEST, false);
        }
    }

    // ---- lifecycle --------------------------------------------------------

    IMatch match() { return match; }

    String arenaName() { return baseArenaName; }

    boolean isClosed() { return closed; }

    int generatorCount() { return generators.size(); }

    int shopCount() { return shopAt.size(); }

    /** New round in the same match: arena was reset, so forget tracked blocks and restart timers. */
    void resetRound() {
        placed.clear();
        removeDrops();
        for (LiveGenerator g : generators) g.remaining = g.type.interval();
    }

    void close() {
        if (closed) return;
        closed = true;
        removeDrops();
        for (Location loc : placed) {
            Block b = loc.getBlock();
            if (!b.getType().isAir() && b.getType() != Material.CHEST) b.setType(Material.AIR, false);
        }
        placed.clear();
        generators.clear();
        shopAt.clear();
    }

    private void removeDrops() {
        for (Item item : spawned) if (item.isValid()) item.remove();
        spawned.clear();
    }

    // ---- generators -------------------------------------------------------

    void tick(int deltaTicks) {
        if (closed || match.isEnded()) return;
        spawned.removeIf(i -> !i.isValid());
        for (LiveGenerator g : generators) {
            double speed = 1.0;
            if (!g.def.team().equalsIgnoreCase("none")) {
                speed = teamSpeed.getOrDefault(g.def.team().toLowerCase(Locale.ROOT), 1.0);
            }
            g.remaining -= deltaTicks * speed;
            if (g.remaining <= 0) {
                g.remaining += g.type.interval();
                spawn(g);
            }
        }
    }

    private void spawn(LiveGenerator g) {
        Location loc = g.location;
        if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;

        double r = g.type.radius();
        int nearby = 0;
        for (Entity e : world.getNearbyEntities(loc, r, r, r)) {
            if (e instanceof Item item && item.getItemStack().getType() == g.type.material()) {
                nearby += item.getItemStack().getAmount();
            }
        }
        if (nearby >= g.type.maxNearby()) return;

        Item item = world.dropItem(loc, new org.bukkit.inventory.ItemStack(g.type.material(), g.type.amount()), i -> {
            i.setVelocity(new Vector(0, 0, 0));
            i.setUnlimitedLifetime(true);
        });
        spawned.add(item);
    }

    // ---- shops ------------------------------------------------------------

    String shopAt(Location blockLocation) {
        return shopAt.get(blockLocation);
    }

    boolean isShopBlock(Location blockLocation) {
        return shopAt.containsKey(blockLocation);
    }

    // ---- block tracking ---------------------------------------------------

    void trackPlaced(Location blockLocation) { placed.add(blockLocation); }

    boolean isPlaced(Location blockLocation) { return placed.contains(blockLocation); }

    void untrack(Location blockLocation) { placed.remove(blockLocation); }

    /** Filters an explosion's block list down to what fireballs are allowed to destroy. */
    void filterExplosion(List<Block> blocks) {
        blocks.removeIf(b -> !placed.contains(b.getLocation())
                || shopAt.containsKey(b.getLocation())
                || plugin.settings().isBlastProof(b.getType()));
        for (Block b : blocks) placed.remove(b.getLocation());
    }

    boolean contains(Location loc) {
        return loc.getWorld() != null && loc.getWorld().equals(world)
                && loc.getX() >= minX && loc.getX() < maxX
                && loc.getY() >= minY && loc.getY() < maxY
                && loc.getZ() >= minZ && loc.getZ() < maxZ;
    }

    /** Places one bridge block if it's air, inside the arena and under the build limit. */
    boolean placeBridge(Location at, Material material) {
        if (closed || !contains(at) || at.getY() >= buildLimit) return false;
        Block b = at.getBlock();
        if (!b.getType().isAir()) return false;
        b.setType(material, false);
        placed.add(b.getLocation());
        return true;
    }

    // ---- teams ------------------------------------------------------------

    boolean hasParticipant(Player player) {
        IParticipant p = match.getParticipant(player);
        return p != null && !p.isDead();
    }

    /** "RED" or "BLUE", from Neptune's participant colour. */
    String teamName(Player player) {
        IParticipant p = match.getParticipant(player);
        if (p == null || p.getColor() == null) return "RED";
        return Color.RED.equals(p.getColor().getContentColor()) ? "RED" : "BLUE";
    }

    /** Turns WHITE_WOOL into RED_WOOL / BLUE_WOOL for the player's team. */
    Material teamWool(Player player, Material base) {
        if (!base.name().endsWith("_WOOL")) return base;
        Material m = Material.matchMaterial(teamName(player) + "_WOOL");
        return m != null ? m : base;
    }

    void setTeamSpeed(String team, double multiplier) {
        teamSpeed.put(team.toLowerCase(Locale.ROOT), multiplier);
    }
}
