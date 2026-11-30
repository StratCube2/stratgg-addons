package dev.stratcube.neptunebedwars;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generators and shops, stored per BASE arena in arenas.yml.
 * Coordinates are the ones in the base arena; duplicates get them shifted at match start.
 */
final class ArenaData {

    record GeneratorDef(int id, String type, String team, double x, double y, double z) {}

    record ShopPoint(int id, String shop, int x, int y, int z) {}

    private final NeptuneBedwars plugin;
    private File file;
    private YamlConfiguration yaml = new YamlConfiguration();

    ArenaData(NeptuneBedwars plugin) {
        this.plugin = plugin;
    }

    void load() {
        plugin.getDataFolder().mkdirs();
        file = new File(plugin.getDataFolder(), "arenas.yml");
        yaml = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    private void save() {
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save arenas.yml: " + e.getMessage());
        }
    }

    private static String key(String arena) {
        return arena.toLowerCase(Locale.ROOT).replace('.', '_');
    }

    boolean hasData(String arena) {
        return !generators(arena).isEmpty() || !shops(arena).isEmpty();
    }

    // ---- generators -----------------------------------------------------

    List<GeneratorDef> generators(String arena) {
        List<GeneratorDef> out = new ArrayList<>();
        ConfigurationSection sec = yaml.getConfigurationSection("arenas." + key(arena) + ".generators");
        if (sec == null) return out;
        for (String k : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(k);
            if (s == null) continue;
            try {
                out.add(new GeneratorDef(Integer.parseInt(k), s.getString("type", "iron"), s.getString("team", "none"),
                        s.getDouble("x"), s.getDouble("y"), s.getDouble("z")));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    GeneratorDef addGenerator(String arena, String type, String team, double x, double y, double z) {
        int id = generators(arena).stream().mapToInt(GeneratorDef::id).max().orElse(0) + 1;
        String path = "arenas." + key(arena) + ".generators." + id;
        yaml.set(path + ".type", type);
        yaml.set(path + ".team", team);
        yaml.set(path + ".x", x);
        yaml.set(path + ".y", y);
        yaml.set(path + ".z", z);
        save();
        return new GeneratorDef(id, type, team, x, y, z);
    }

    boolean removeGenerator(String arena, int id) {
        String path = "arenas." + key(arena) + ".generators." + id;
        if (!yaml.contains(path)) return false;
        yaml.set(path, null);
        save();
        return true;
    }

    // ---- shops ----------------------------------------------------------

    List<ShopPoint> shops(String arena) {
        List<ShopPoint> out = new ArrayList<>();
        ConfigurationSection sec = yaml.getConfigurationSection("arenas." + key(arena) + ".shops");
        if (sec == null) return out;
        for (String k : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(k);
            if (s == null) continue;
            try {
                out.add(new ShopPoint(Integer.parseInt(k), s.getString("shop", "items"),
                        s.getInt("x"), s.getInt("y"), s.getInt("z")));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    ShopPoint addShop(String arena, String shop, int x, int y, int z) {
        int id = shops(arena).stream().mapToInt(ShopPoint::id).max().orElse(0) + 1;
        String path = "arenas." + key(arena) + ".shops." + id;
        yaml.set(path + ".shop", shop);
        yaml.set(path + ".x", x);
        yaml.set(path + ".y", y);
        yaml.set(path + ".z", z);
        save();
        return new ShopPoint(id, shop, x, y, z);
    }

    boolean removeShop(String arena, int id) {
        String path = "arenas." + key(arena) + ".shops." + id;
        if (!yaml.contains(path)) return false;
        yaml.set(path, null);
        save();
        return true;
    }

    int removeShopReferences(String shop) {
        ConfigurationSection arenas = yaml.getConfigurationSection("arenas");
        if (arenas == null) return 0;
        int removed = 0;
        for (String arena : arenas.getKeys(false)) {
            ConfigurationSection shops = arenas.getConfigurationSection(arena + ".shops");
            if (shops == null) continue;
            for (String id : new ArrayList<>(shops.getKeys(false))) {
                ConfigurationSection point = shops.getConfigurationSection(id);
                if (point != null && shop.equalsIgnoreCase(point.getString("shop", ""))) {
                    shops.set(id, null);
                    removed++;
                }
            }
        }
        if (removed > 0) save();
        return removed;
    }
}
