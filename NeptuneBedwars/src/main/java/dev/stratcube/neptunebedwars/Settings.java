package dev.stratcube.neptunebedwars;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.*;

/** Parsed view of config.yml. */
final class Settings {

    record GeneratorType(String id, Material material, int amount, int interval, int maxNearby, double radius) {}

    record ShopEntry(String key, int slot, Material give, int amount, String name, Material costMaterial,
                     int costAmount, boolean teamColor, boolean equip) {}

    record ShopMenuDef(String id, String title, int rows, List<ShopEntry> entries) {}

    private final Set<String> kits = new HashSet<>();
    private final Map<String, GeneratorType> generators = new LinkedHashMap<>();
    private final Map<String, ShopMenuDef> shops = new LinkedHashMap<>();
    private final Set<Material> blastProof = new HashSet<>();
    private final Map<String, String> messages = new HashMap<>();

    boolean fireballEnabled;
    int fireballCooldown;
    double fireballSpeed, fireballPower, fireballDamage;

    boolean eggEnabled;
    int eggMaxBlocks, eggMaxTicks, eggYOffset;
    double eggStartDistance;

    Settings(NeptuneBedwars plugin) {
        FileConfiguration c = plugin.getConfig();

        for (String k : c.getStringList("kits")) kits.add(k.toLowerCase(Locale.ROOT));

        ConfigurationSection gens = c.getConfigurationSection("generators");
        if (gens != null) {
            for (String id : gens.getKeys(false)) {
                ConfigurationSection s = gens.getConfigurationSection(id);
                if (s == null) continue;
                Material m = Material.matchMaterial(s.getString("material", ""));
                if (m == null) {
                    plugin.getLogger().warning("Generator '" + id + "' has an invalid material, skipping.");
                    continue;
                }
                generators.put(id.toLowerCase(Locale.ROOT), new GeneratorType(id.toLowerCase(Locale.ROOT), m,
                        Math.max(1, s.getInt("amount", 1)), Math.max(5, s.getInt("interval-ticks", 20)),
                        Math.max(1, s.getInt("max-nearby", 16)), s.getDouble("radius", 2.5)));
            }
        }

        fireballEnabled = c.getBoolean("fireball.enabled", true);
        fireballCooldown = c.getInt("fireball.cooldown-ticks", 10);
        fireballSpeed = c.getDouble("fireball.speed", 1.2);
        fireballPower = c.getDouble("fireball.explosion-power", 2.0);
        fireballDamage = c.getDouble("fireball.damage", 3.0);
        for (String n : c.getStringList("fireball.blast-proof")) {
            Material m = Material.matchMaterial(n);
            if (m != null) blastProof.add(m);
        }

        eggEnabled = c.getBoolean("bridge-egg.enabled", true);
        eggMaxBlocks = c.getInt("bridge-egg.max-blocks", 40);
        eggMaxTicks = c.getInt("bridge-egg.max-ticks", 60);
        eggYOffset = c.getInt("bridge-egg.y-offset", -2);
        eggStartDistance = c.getDouble("bridge-egg.start-distance", 2.5);

        ConfigurationSection shopSec = c.getConfigurationSection("shops");
        if (shopSec != null) {
            for (String shopId : shopSec.getKeys(false)) {
                ConfigurationSection s = shopSec.getConfigurationSection(shopId);
                if (s == null) continue;
                List<ShopEntry> entries = new ArrayList<>();
                ConfigurationSection items = s.getConfigurationSection("items");
                if (items != null) {
                    for (String key : items.getKeys(false)) {
                        ConfigurationSection i = items.getConfigurationSection(key);
                        if (i == null) continue;
                        Material give = Material.matchMaterial(i.getString("material", ""));
                        Material cost = Material.matchMaterial(i.getString("cost.material", ""));
                        if (give == null || cost == null) {
                            plugin.getLogger().warning("Shop '" + shopId + "' item '" + key + "' has an invalid material, skipping.");
                            continue;
                        }
                        entries.add(new ShopEntry(key, i.getInt("slot", 0), give, Math.max(1, i.getInt("amount", 1)),
                                i.getString("name"), cost, Math.max(1, i.getInt("cost.amount", 1)),
                                i.getBoolean("team-color", false), i.getBoolean("equip", false)));
                    }
                }
                shops.put(shopId.toLowerCase(Locale.ROOT), new ShopMenuDef(shopId.toLowerCase(Locale.ROOT),
                        s.getString("title", "<yellow>Shop"), Math.max(1, Math.min(6, s.getInt("rows", 4))), entries));
            }
        }

        ConfigurationSection msg = c.getConfigurationSection("messages");
        if (msg != null) for (String k : msg.getKeys(false)) messages.put(k, msg.getString(k, ""));
    }

    boolean isBedwarsKitName(String name) {
        return name != null && kits.contains(name.toLowerCase(Locale.ROOT));
    }

    GeneratorType generator(String id) {
        return id == null ? null : generators.get(id.toLowerCase(Locale.ROOT));
    }

    Set<String> generatorIds() { return generators.keySet(); }

    ShopMenuDef shop(String id) {
        return id == null ? null : shops.get(id.toLowerCase(Locale.ROOT));
    }

    Set<String> shopIds() { return shops.keySet(); }

    boolean isBlastProof(Material m) {
        return blastProof.contains(m) || m.name().contains("GLASS");
    }

    String message(String key, String fallback) {
        return messages.getOrDefault(key, fallback);
    }
}
