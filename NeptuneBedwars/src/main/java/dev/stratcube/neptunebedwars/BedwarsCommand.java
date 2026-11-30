package dev.stratcube.neptunebedwars;

import dev.lrxh.api.NeptuneAPIProvider;
import dev.lrxh.api.arena.IArena;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * /nbw gen add <arena> <type> [red|blue|none]
 * /nbw gen remove <arena> <id>      /nbw gen list <arena>
 * /nbw shop add <arena> [shop]      (look at the block that should become the shop chest)
 * /nbw shop remove <arena> <id>     /nbw shop list <arena>
 * /nbw status | /nbw reload
 */
final class BedwarsCommand implements TabExecutor {

    private final NeptuneBedwars plugin;

    BedwarsCommand(NeptuneBedwars plugin) {
        this.plugin = plugin;
    }

    private static void send(CommandSender to, String mm) {
        to.sendMessage(NeptuneBedwars.mm(mm));
    }

    private void usage(CommandSender to) {
        send(to, "<yellow>NeptuneBedwars");
        send(to, "<gray>/nbw gen add <arena> <type> [red|blue|none]");
        send(to, "<gray>/nbw gen remove <arena> <id>  |  /nbw gen list <arena>");
        send(to, "<gray>/nbw shop add <arena> [shop]  <dark_gray>(look at the block that becomes the chest)");
        send(to, "<gray>/nbw shop remove <arena> <id>  |  /nbw shop list <arena>");
        send(to, "<gray>/nbw editor  <dark_gray>(open the in-game shop editor)");
        send(to, "<gray>/nbw status  |  /nbw reload");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            usage(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                plugin.reloadAll();
                send(sender, "<green>NeptuneBedwars reloaded. Running matches keep their current setup until they end.");
            }
            case "status" -> {
                send(sender, "<yellow>Bedwars matches running: <white>" + plugin.sessions().activeCount());
                send(sender, "<yellow>Generator types: <white>" + String.join(", ", plugin.settings().generatorIds()));
                send(sender, "<yellow>Shops: <white>" + String.join(", ", plugin.settings().shopIds()));
            }
            case "editor" -> {
                if (sender instanceof Player player) plugin.shopEditor().openEditor(player);
                else send(sender, "<red>The shop editor can only be opened in-game.");
            }
            case "menu" -> plugin.shopEditor().menu(sender, args);
            case "item" -> plugin.shopEditor().item(sender, args);
            case "gen", "generator" -> generators(sender, args);
            case "shop" -> shops(sender, args);
            default -> usage(sender);
        }
        return true;
    }

    // ---- generators ---------------------------------------------------------

    private void generators(CommandSender sender, String[] args) {
        if (args.length < 3) {
            usage(sender);
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        IArena arena = arena(sender, args[2]);
        if (arena == null) return;
        String name = arena.getName();

        switch (action) {
            case "add" -> {
                if (!(sender instanceof Player p)) {
                    send(sender, "<red>Run this in-game, standing where the generator should be.");
                    return;
                }
                if (args.length < 4) {
                    send(sender, "<red>Usage: /nbw gen add <arena> <type> [red|blue|none]");
                    return;
                }
                String type = args[3].toLowerCase(Locale.ROOT);
                if (plugin.settings().generator(type) == null) {
                    send(sender, "<red>Unknown generator type. Available: <white>" + String.join(", ", plugin.settings().generatorIds()));
                    return;
                }
                String team = args.length > 4 ? args[4].toLowerCase(Locale.ROOT) : "none";
                if (!List.of("red", "blue", "none").contains(team)) {
                    send(sender, "<red>Team must be red, blue or none.");
                    return;
                }
                if (!insideBase(p, arena)) return;
                Location l = p.getLocation();
                var def = plugin.data().addGenerator(name, type, team, l.getBlockX() + 0.5, l.getBlockY() + 0.25, l.getBlockZ() + 0.5);
                send(sender, "<green>Added " + type + " generator #" + def.id() + " to <white>" + name + "<green>.");
            }
            case "remove" -> {
                Integer id = parseId(sender, args, 3);
                if (id == null) return;
                send(sender, plugin.data().removeGenerator(name, id)
                        ? "<green>Removed generator #" + id + "."
                        : "<red>No generator #" + id + " in " + name + ".");
            }
            case "list" -> {
                var list = plugin.data().generators(name);
                send(sender, "<yellow>" + list.size() + " generator(s) on " + name + ":");
                for (var g : list) {
                    send(sender, "<gray>#" + g.id() + " <white>" + g.type() + " <gray>team=" + g.team()
                            + " @ " + (int) g.x() + ", " + (int) g.y() + ", " + (int) g.z());
                }
            }
            default -> usage(sender);
        }
    }

    // ---- shops --------------------------------------------------------------

    private void shops(CommandSender sender, String[] args) {
        if (args.length < 3) {
            usage(sender);
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        IArena arena = arena(sender, args[2]);
        if (arena == null) return;
        String name = arena.getName();

        switch (action) {
            case "add" -> {
                if (!(sender instanceof Player p)) {
                    send(sender, "<red>Run this in-game, looking at the block that should be the shop.");
                    return;
                }
                String shop = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : "items";
                if (plugin.settings().shop(shop) == null) {
                    send(sender, "<red>Unknown shop. Defined in config.yml: <white>" + String.join(", ", plugin.settings().shopIds()));
                    return;
                }
                Block target = p.getTargetBlockExact(6);
                if (target == null) {
                    send(sender, "<red>Look at a block within 6 blocks.");
                    return;
                }
                if (!insideBase(p, arena)) return;
                // Make sure it's a chest now, so it ends up in the arena snapshot / duplicates.
                if (target.getType() != Material.CHEST) target.setType(Material.CHEST);
                var def = plugin.data().addShop(name, shop, target.getX(), target.getY(), target.getZ());
                send(sender, "<green>Added shop #" + def.id() + " (" + shop + ") to <white>" + name
                        + "<green>. <gray>If this arena uses duplicates, re-copy them so the chest is included.");
            }
            case "remove" -> {
                Integer id = parseId(sender, args, 3);
                if (id == null) return;
                send(sender, plugin.data().removeShop(name, id)
                        ? "<green>Removed shop #" + id + ". The chest block is still there; break it yourself."
                        : "<red>No shop #" + id + " in " + name + ".");
            }
            case "list" -> {
                var list = plugin.data().shops(name);
                send(sender, "<yellow>" + list.size() + " shop(s) on " + name + ":");
                for (var s : list) {
                    send(sender, "<gray>#" + s.id() + " <white>" + s.shop() + " <gray>@ " + s.x() + ", " + s.y() + ", " + s.z());
                }
            }
            default -> usage(sender);
        }
    }

    // ---- helpers ------------------------------------------------------------

    private IArena arena(CommandSender sender, String name) {
        if (name.contains("#")) {
            send(sender, "<red>Use the base arena name, not a duplicate (" + name.substring(0, name.indexOf('#')) + ").");
            return null;
        }
        IArena arena = NeptuneAPIProvider.getAPI().getArenaService().getArenaByName(name);
        if (arena == null) {
            send(sender, "<red>No Neptune arena called '" + name + "'.");
            return null;
        }
        return arena;
    }

    /** Points must be set inside the BASE arena; duplicates are shifted from there at match start. */
    private boolean insideBase(Player p, IArena arena) {
        if (!arena.isSetup() || arena.getMin() == null || arena.getMax() == null) {
            send(p, "<red>That arena isn't fully set up in Neptune yet (min/max missing).");
            return false;
        }
        Location l = p.getLocation();
        Location a = arena.getMin(), b = arena.getMax();
        boolean ok = l.getWorld() != null && l.getWorld().equals(a.getWorld())
                && l.getX() >= Math.min(a.getX(), b.getX()) && l.getX() <= Math.max(a.getX(), b.getX()) + 1
                && l.getY() >= Math.min(a.getY(), b.getY()) && l.getY() <= Math.max(a.getY(), b.getY()) + 1
                && l.getZ() >= Math.min(a.getZ(), b.getZ()) && l.getZ() <= Math.max(a.getZ(), b.getZ()) + 1;
        if (!ok) send(p, "<red>You need to be inside the base arena's region (not a duplicate) to do that.");
        return ok;
    }

    private Integer parseId(CommandSender sender, String[] args, int index) {
        if (args.length <= index) {
            send(sender, "<red>Give the id (see the list subcommand).");
            return null;
        }
        try {
            return Integer.parseInt(args[index]);
        } catch (NumberFormatException e) {
            send(sender, "<red>'" + args[index] + "' isn't a number.");
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length > 1 && (args[0].equalsIgnoreCase("menu") || args[0].equalsIgnoreCase("item"))) {
            return plugin.shopEditor().complete(args);
        }
        switch (args.length) {
            case 1 -> out.addAll(List.of("gen", "shop", "menu", "item", "editor", "status", "reload"));
            case 2 -> {
                if (args[0].equalsIgnoreCase("gen") || args[0].equalsIgnoreCase("shop")) {
                    out.addAll(List.of("add", "remove", "list"));
                }
            }
            case 3 -> {
                if (args[0].equalsIgnoreCase("gen") || args[0].equalsIgnoreCase("shop")) {
                    out.addAll(NeptuneAPIProvider.getAPI().getArenaService().getAllArenas().stream()
                            .map(IArena::getName).filter(n -> !n.contains("#")).collect(Collectors.toList()));
                }
            }
            case 4 -> {
                if (args[0].equalsIgnoreCase("gen") && args[1].equalsIgnoreCase("add")) out.addAll(plugin.settings().generatorIds());
                if (args[0].equalsIgnoreCase("shop") && args[1].equalsIgnoreCase("add")) out.addAll(plugin.settings().shopIds());
            }
            case 5 -> {
                if (args[0].equalsIgnoreCase("gen") && args[1].equalsIgnoreCase("add")) out.addAll(List.of("red", "blue", "none"));
            }
            default -> {}
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).collect(Collectors.toList());
    }
}
