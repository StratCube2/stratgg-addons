package dev.stratcube.neptunebedwars;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * In-game editing of shop menus, items and prices. Everything is written to config.yml
 * (the same "shops:" section you would otherwise edit by hand) and reloaded immediately.
 *
 * /nbw menu create|list|set ...
 * /nbw item list|add|remove|price|set ...
 */
final class ShopEditor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final int EDITOR_SIZE = 54;
    private static final List<Material> CURRENCIES = List.of(
            Material.IRON_INGOT, Material.GOLD_INGOT, Material.DIAMOND, Material.EMERALD);

    static final List<String> ITEM_FIELDS = List.of(
            "material", "amount", "slot", "name", "team-color", "equip", "cost-material", "cost-amount");

    static final class ShopPickerHolder implements InventoryHolder {
        final List<String> shops;
        private Inventory inventory;

        ShopPickerHolder(List<String> shops) {
            this.shops = shops;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    static final class EditorHolder implements InventoryHolder {
        final String shop;
        private Inventory inventory;

        EditorHolder(String shop) {
            this.shop = shop;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    static final class ItemEditorHolder implements InventoryHolder {
        final String shop;
        final String item;
        private Inventory inventory;

        ItemEditorHolder(String shop, String item) {
            this.shop = shop;
            this.item = item;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final NeptuneBedwars plugin;

    ShopEditor(NeptuneBedwars plugin) {
        this.plugin = plugin;
    }

    private static void send(CommandSender to, String mm) {
        to.sendMessage(NeptuneBedwars.mm(mm));
    }

    static void usage(CommandSender to) {
        send(to, "<yellow>Shop editing");
        send(to, "<gray>/nbw editor  <dark_gray>(open the in-game editor)");
        send(to, "<gray>/nbw menu create <shop> [rows] [title...]  |  /nbw menu list");
        send(to, "<gray>/nbw menu set <shop> rows|title <value>");
        send(to, "<gray>/nbw item list <shop>");
        send(to, "<gray>/nbw item add <shop> <key> <costMaterial> <costAmount> [slot]  <dark_gray>(gives the item you hold)");
        send(to, "<gray>/nbw item add <shop> <key> <giveMaterial> <amount> <costMaterial> <costAmount> [slot]");
        send(to, "<gray>/nbw item price <shop> <key> <costAmount> [costMaterial]");
        send(to, "<gray>/nbw item set <shop> <key> <field> <value>  <dark_gray>(" + String.join(", ", ITEM_FIELDS) + ")");
        send(to, "<gray>/nbw item remove <shop> <key>");
    }

    void openEditor(Player player) {
        List<String> shops = new ArrayList<>(plugin.settings().shopIds());
        ShopPickerHolder holder = new ShopPickerHolder(shops);
        Inventory inventory = org.bukkit.Bukkit.createInventory(holder, EDITOR_SIZE,
                MM.deserialize("<yellow><bold>Shop Editor"));
        holder.inventory = inventory;
        for (int slot = 0; slot < shops.size() && slot < inventory.getSize(); slot++) {
            String shop = shops.get(slot);
            inventory.setItem(slot, namedItem(Material.CHEST, "<yellow>" + shop,
                    List.of("<gray>Click to edit this shop.")));
        }
        player.openInventory(inventory);
    }

    void click(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(event.getWhoClicked() instanceof Player player)) {
            event.setCancelled(true);
            return;
        }

        if (top.getHolder() instanceof ShopPickerHolder holder) {
            event.setCancelled(true);
            if (event.getClickedInventory() != top) return;
            int slot = event.getSlot();
            if (slot >= 0 && slot < holder.shops.size()) openShop(player, holder.shops.get(slot));
            return;
        }
        if (top.getHolder() instanceof EditorHolder holder) {
            if (event.getClickedInventory() != top) {
                if (event.isShiftClick()) event.setCancelled(true);
                return;
            }
            event.setCancelled(true);
            int slot = event.getSlot();
            ConfigurationSection items = shopItems(holder.shop);
            String itemKey = itemAt(items, slot);
            if (itemKey != null) {
                openItemEditor(player, holder.shop, itemKey);
                return;
            }
            ItemStack cursor = event.getCursor();
            if (cursor == null || cursor.getType().isAir()) return;
            addItem(player, holder.shop, slot, cursor);
            return;
        }
        if (top.getHolder() instanceof ItemEditorHolder holder) {
            event.setCancelled(true);
            if (event.getClickedInventory() != top) return;
            editItem(player, holder, event.getSlot());
        }
    }

    void drag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof ShopPickerHolder || holder instanceof EditorHolder || holder instanceof ItemEditorHolder) {
            event.setCancelled(true);
            if (holder instanceof EditorHolder && event.getWhoClicked() instanceof Player player
                    && event.getRawSlots().stream().anyMatch(slot -> slot < EDITOR_SIZE)) {
                player.sendMessage(NeptuneBedwars.mm("<gray>Click an empty shop slot with an item on your cursor to add it."));
            }
        }
    }

    private void openShop(Player player, String shop) {
        EditorHolder holder = new EditorHolder(shop);
        Inventory inventory = org.bukkit.Bukkit.createInventory(holder, EDITOR_SIZE,
                MM.deserialize("<yellow>Editing: <white>" + shop));
        holder.inventory = inventory;
        ConfigurationSection items = shopItems(shop);
        if (items != null) {
            for (String key : items.getKeys(false)) {
                ConfigurationSection item = items.getConfigurationSection(key);
                if (item == null) continue;
                int slot = item.getInt("slot", -1);
                Material material = Material.matchMaterial(item.getString("material", ""));
                if (slot < 0 || slot >= EDITOR_SIZE || material == null || material.isAir()) continue;
                String name = item.getString("name");
                List<String> lore = List.of(
                        "<gray>Cost: <white>" + item.getInt("cost.amount", 1) + " "
                                + ShopMenu.pretty(Material.matchMaterial(item.getString("cost.material", "IRON_INGOT")) == null
                                ? Material.IRON_INGOT : Material.matchMaterial(item.getString("cost.material", "IRON_INGOT"))),
                        "<yellow>Click to edit");
                inventory.setItem(slot, namedItem(material, name == null ? "<yellow>" + key : name, lore,
                        Math.max(1, Math.min(64, item.getInt("amount", 1)))));
            }
        }
        player.openInventory(inventory);
    }

    private void openItemEditor(Player player, String shop, String itemKey) {
        ConfigurationSection item = itemConfig(shop, itemKey);
        if (item == null) {
            openShop(player, shop);
            return;
        }
        ItemEditorHolder holder = new ItemEditorHolder(shop, itemKey);
        Inventory inventory = org.bukkit.Bukkit.createInventory(holder, 27,
                MM.deserialize("<yellow>Edit: <white>" + itemKey));
        holder.inventory = inventory;

        Material material = Material.matchMaterial(item.getString("material", "PAPER"));
        if (material == null || material.isAir()) material = Material.PAPER;
        Material currency = Material.matchMaterial(item.getString("cost.material", "IRON_INGOT"));
        if (currency == null || currency.isAir()) currency = Material.IRON_INGOT;
        int cost = item.getInt("cost.amount", 1);
        int amount = item.getInt("amount", 1);
        int slot = item.getInt("slot", 0);

        inventory.setItem(4, namedItem(material, item.getString("name", "<yellow>" + itemKey),
                List.of("<gray>Shop item preview"), Math.max(1, Math.min(64, amount))));
        inventory.setItem(10, namedItem(currency, "<yellow>Previous currency", List.of("<gray>Cycle cost currency left")));
        inventory.setItem(11, namedItem(Material.RED_DYE, "<red>Lower cost", List.of("<gray>Current: " + cost)));
        inventory.setItem(12, namedItem(Material.LEATHER_BOOTS, "<yellow>Toggle team color",
                List.of("<gray>Current: " + item.getBoolean("team-color", false))));
        inventory.setItem(13, namedItem(currency, "<yellow>Cost: " + cost + " " + ShopMenu.pretty(currency),
                List.of("<gray>Price the player pays")));
        inventory.setItem(14, namedItem(Material.IRON_CHESTPLATE, "<yellow>Toggle armor equip",
                List.of("<gray>Current: " + item.getBoolean("equip", false))));
        inventory.setItem(15, namedItem(Material.LIME_DYE, "<green>Raise cost", List.of("<gray>Current: " + cost)));
        inventory.setItem(16, namedItem(currency, "<yellow>Next currency", List.of("<gray>Cycle cost currency right")));
        inventory.setItem(19, namedItem(Material.RED_DYE, "<red>Lower item quantity", List.of("<gray>Current: " + amount)));
        inventory.setItem(20, namedItem(material, "<yellow>Quantity: " + amount, List.of("<gray>Amount given per purchase"),
                Math.max(1, Math.min(64, amount))));
        inventory.setItem(21, namedItem(Material.LIME_DYE, "<green>Raise item quantity", List.of("<gray>Current: " + amount)));
        inventory.setItem(22, namedItem(Material.BARRIER, "<red>Remove item", List.of("<gray>Remove this shop item")));
        inventory.setItem(23, namedItem(Material.ARROW, "<yellow>Move slot left", List.of("<gray>Current slot: " + slot)));
        inventory.setItem(24, namedItem(Material.PAPER, "<yellow>Slot: " + slot, List.of("<gray>Position in the shop")));
        inventory.setItem(25, namedItem(Material.ARROW, "<yellow>Move slot right", List.of("<gray>Current slot: " + slot)));
        inventory.setItem(26, namedItem(Material.OAK_DOOR, "<gray>Back to shop", List.of("<gray>Return to the shop layout")));
        player.openInventory(inventory);
    }

    private void editItem(Player player, ItemEditorHolder holder, int slot) {
        ConfigurationSection item = itemConfig(holder.shop, holder.item);
        if (item == null) {
            openShop(player, holder.shop);
            return;
        }
        if (slot == 4) {
            ItemStack cursor = player.getItemOnCursor();
            if (cursor == null || cursor.getType().isAir()) return;
            item.set("material", cursor.getType().name());
            player.setItemOnCursor(new ItemStack(Material.AIR));
            saveEditorChanges();
            openItemEditor(player, holder.shop, holder.item);
            return;
        }
        switch (slot) {
            case 10, 16 -> {
                Material current = Material.matchMaterial(item.getString("cost.material", "IRON_INGOT"));
                int index = CURRENCIES.indexOf(current);
                if (index < 0) index = slot == 10 ? 0 : -1;
                int next = Math.floorMod(index + (slot == 10 ? -1 : 1), CURRENCIES.size());
                item.set("cost.material", CURRENCIES.get(next).name());
            }
            case 11 -> item.set("cost.amount", Math.max(1, item.getInt("cost.amount", 1) - 1));
            case 12 -> item.set("team-color", !item.getBoolean("team-color", false));
            case 14 -> item.set("equip", !item.getBoolean("equip", false));
            case 15 -> item.set("cost.amount", Math.min(2304, item.getInt("cost.amount", 1) + 1));
            case 19 -> item.set("amount", Math.max(1, item.getInt("amount", 1) - 1));
            case 21 -> item.set("amount", Math.min(64, item.getInt("amount", 1) + 1));
            case 23, 25 -> {
                int oldSlot = Math.floorMod(item.getInt("slot", 0), EDITOR_SIZE);
                int newSlot = Math.floorMod(oldSlot + (slot == 23 ? -1 : 1), EDITOR_SIZE);
                ConfigurationSection items = shopItems(holder.shop);
                String other = itemAt(items, newSlot);
                if (other != null && !other.equalsIgnoreCase(holder.item)) {
                    ConfigurationSection otherItem = items.getConfigurationSection(other);
                    if (otherItem != null) otherItem.set("slot", oldSlot);
                }
                item.set("slot", newSlot);
            }
            case 22 -> {
                ConfigurationSection items = shopItems(holder.shop);
                if (items != null) items.set(holder.item, null);
                saveEditorChanges();
                player.sendMessage(NeptuneBedwars.mm("<green>Removed <white>" + holder.item + "<green> from " + holder.shop + "."));
                openShop(player, holder.shop);
                return;
            }
            case 26 -> {
                openShop(player, holder.shop);
                return;
            }
            default -> {
                return;
            }
        }
        saveEditorChanges();
        openItemEditor(player, holder.shop, holder.item);
    }

    private void addItem(Player player, String shop, int slot, ItemStack stack) {
        ConfigurationSection items = shopItems(shop);
        if (items == null) {
            ConfigurationSection shops = plugin.getConfig().getConfigurationSection("shops");
            if (shops == null) shops = plugin.getConfig().createSection("shops");
            ConfigurationSection menu = shops.getConfigurationSection(shop);
            if (menu == null) return;
            items = menu.createSection("items");
        }
        String key = "item-" + slot;
        for (int suffix = 2; items.contains(key); suffix++) key = "item-" + slot + "-" + suffix;
        items.set(key + ".slot", slot);
        items.set(key + ".material", stack.getType().name());
        items.set(key + ".amount", stack.getAmount());
        items.set(key + ".cost.material", Material.IRON_INGOT.name());
        items.set(key + ".cost.amount", 1);
        Component displayName = stack.getItemMeta().displayName();
        if (displayName != null) items.set(key + ".name", MM.serialize(displayName));
        saveEditorChanges();
        player.setItemOnCursor(new ItemStack(Material.AIR));
        player.sendMessage(NeptuneBedwars.mm("<green>Added <white>" + key + "<green> to " + shop
                + " for 1 Iron Ingot. Click the item to edit its price."));
        openShop(player, shop);
    }

    private ConfigurationSection shopItems(String shop) {
        return plugin.getConfig().getConfigurationSection("shops." + shop + ".items");
    }

    private ConfigurationSection itemConfig(String shop, String item) {
        return plugin.getConfig().getConfigurationSection("shops." + shop + ".items." + item);
    }

    private static String itemAt(ConfigurationSection items, int slot) {
        if (items == null) return null;
        for (String key : items.getKeys(false)) {
            ConfigurationSection item = items.getConfigurationSection(key);
            if (item != null && item.getInt("slot", -1) == slot) return key;
        }
        return null;
    }

    private void saveEditorChanges() {
        plugin.saveConfig();
        plugin.reloadAll();
    }

    private static ItemStack namedItem(Material material, String name, List<String> lore) {
        return namedItem(material, name, lore, 1);
    }

    private static ItemStack namedItem(Material material, String name, List<String> lore, int amount) {
        ItemStack stack = new ItemStack(material, amount);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(MM.deserialize("<!italic>" + name));
        List<Component> lines = lore.stream().map(line -> MM.deserialize("<!italic>" + line)).toList();
        meta.lore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    // ---- helpers ----------------------------------------------------------

    private static String findKey(ConfigurationSection parent, String name) {
        if (parent == null) return null;
        for (String k : parent.getKeys(false)) if (k.equalsIgnoreCase(name)) return k;
        return null;
    }

    private static boolean validId(String s) {
        return s.matches("[a-z0-9_-]+");
    }

    private static Material item(CommandSender sender, String name) {
        Material m = Material.matchMaterial(name);
        if (m == null || !m.isItem() || m.isAir()) {
            send(sender, "<red>'" + name + "' isn't a valid item material (e.g. IRON_INGOT, DIAMOND_SWORD).");
            return null;
        }
        return m;
    }

    private static Integer integer(CommandSender sender, String s, int min, int max, String what) {
        try {
            int v = Integer.parseInt(s);
            if (v < min || v > max) {
                send(sender, "<red>" + what + " must be between " + min + " and " + max + ".");
                return null;
            }
            return v;
        } catch (NumberFormatException e) {
            send(sender, "<red>'" + s + "' isn't a number (" + what + ").");
            return null;
        }
    }

    private static String join(String[] args, int from) {
        return String.join(" ", Arrays.copyOfRange(args, from, args.length));
    }

    private void commit(CommandSender sender, String message) {
        plugin.saveConfig();
        plugin.reloadAll();
        send(sender, message + " <dark_gray>(live: applies the next time a shop is opened)");
    }

    private static String slotOwner(ConfigurationSection items, int slot, String exceptKey) {
        for (String k : items.getKeys(false)) {
            if (k.equalsIgnoreCase(exceptKey)) continue;
            ConfigurationSection i = items.getConfigurationSection(k);
            if (i != null && i.getInt("slot", -1) == slot) return k;
        }
        return null;
    }

    private static int firstFreeSlot(ConfigurationSection items, int size) {
        for (int s = 0; s < size; s++) if (slotOwner(items, s, "") == null) return s;
        return -1;
    }

    // ---- /nbw menu --------------------------------------------------------

    void menu(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender);
            return;
        }
        ConfigurationSection shops = plugin.getConfig().getConfigurationSection("shops");
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                send(sender, "<yellow>Shops: <white>" + String.join(", ", plugin.settings().shopIds()));
            }
            case "create" -> {
                if (args.length < 3) {
                    usage(sender);
                    return;
                }
                String id = args[2].toLowerCase(Locale.ROOT);
                if (!validId(id)) {
                    send(sender, "<red>Shop names may only use a-z, 0-9, _ and -.");
                    return;
                }
                if (findKey(shops, id) != null) {
                    send(sender, "<red>A shop called '" + id + "' already exists.");
                    return;
                }
                int rows = 4;
                if (args.length > 3) {
                    Integer r = integer(sender, args[3], 1, 6, "rows");
                    if (r == null) return;
                    rows = r;
                }
                String title = args.length > 4 ? join(args, 4) : "<yellow><bold>" + id;
                if (shops == null) shops = plugin.getConfig().createSection("shops");
                ConfigurationSection menu = shops.createSection(id);
                menu.set("title", title);
                menu.set("rows", rows);
                menu.createSection("items");
                commit(sender, "<green>Created shop <white>" + id + "<green>. Add items with /nbw item add, place it with /nbw shop add <arena> " + id + ".");
            }
            case "set" -> {
                if (args.length < 5) {
                    usage(sender);
                    return;
                }
                String key = findKey(shops, args[2]);
                if (key == null) {
                    send(sender, "<red>Unknown shop. Available: <white>" + String.join(", ", plugin.settings().shopIds()));
                    return;
                }
                ConfigurationSection menu = shops.getConfigurationSection(key);
                switch (args[3].toLowerCase(Locale.ROOT)) {
                    case "rows" -> {
                        Integer r = integer(sender, args[4], 1, 6, "rows");
                        if (r == null) return;
                        ConfigurationSection items = menu.getConfigurationSection("items");
                        if (items != null) {
                            for (String k : items.getKeys(false)) {
                                ConfigurationSection i = items.getConfigurationSection(k);
                                if (i != null && i.getInt("slot", 0) >= r * 9) {
                                    send(sender, "<red>Item '" + k + "' is in slot " + i.getInt("slot")
                                            + ", outside " + r + " row(s). Move it first with /nbw item set.");
                                    return;
                                }
                            }
                        }
                        menu.set("rows", r);
                        commit(sender, "<green>" + key + " now has " + r + " row(s).");
                    }
                    case "title" -> {
                        menu.set("title", join(args, 4));
                        commit(sender, "<green>Title of " + key + " updated.");
                    }
                    default -> send(sender, "<red>Use rows or title.");
                }
            }
            default -> usage(sender);
        }
    }

    // ---- /nbw item --------------------------------------------------------

    void item(CommandSender sender, String[] args) {
        if (args.length < 3) {
            usage(sender);
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        ConfigurationSection shops = plugin.getConfig().getConfigurationSection("shops");
        String shopKey = findKey(shops, args[2]);
        if (shopKey == null) {
            send(sender, "<red>Unknown shop. Available: <white>" + String.join(", ", plugin.settings().shopIds())
                    + " <gray>(create one with /nbw menu create)");
            return;
        }
        ConfigurationSection menu = shops.getConfigurationSection(shopKey);
        ConfigurationSection items = menu.getConfigurationSection("items");
        if (items == null) items = menu.createSection("items");
        int size = EDITOR_SIZE;

        if (action.equals("list")) {
            send(sender, "<yellow>" + items.getKeys(false).size() + " item(s) in " + shopKey + ":");
            for (String k : items.getKeys(false)) {
                ConfigurationSection i = items.getConfigurationSection(k);
                if (i == null) continue;
                send(sender, "<gray>" + k + " <white>slot " + i.getInt("slot", 0) + " <gray>gives <white>"
                        + i.getInt("amount", 1) + "x " + i.getString("material") + " <gray>for <white>"
                        + i.getInt("cost.amount", 1) + " " + i.getString("cost.material"));
            }
            return;
        }

        if (args.length < 4) {
            usage(sender);
            return;
        }
        String keyArg = args[3].toLowerCase(Locale.ROOT);
        String existing = findKey(items, keyArg);

        switch (action) {
            case "add" -> {
                if (!validId(keyArg)) {
                    send(sender, "<red>Item keys may only use a-z, 0-9, _ and -.");
                    return;
                }
                if (existing != null) {
                    send(sender, "<red>'" + existing + "' already exists. Use /nbw item price or /nbw item set to change it.");
                    return;
                }
                Material give, cost;
                int amount, costAmount;
                String slotArg = null;

                if (args.length == 6 || args.length == 7) {
                    // held-item form
                    if (!(sender instanceof Player p)) {
                        send(sender, "<red>Console must use the long form: /nbw item add <shop> <key> <giveMaterial> <amount> <costMaterial> <costAmount> [slot]");
                        return;
                    }
                    ItemStack hand = p.getInventory().getItemInMainHand();
                    if (hand.getType().isAir()) {
                        send(sender, "<red>Hold the item the shop should sell (its type and stack size are used).");
                        return;
                    }
                    give = hand.getType();
                    amount = hand.getAmount();
                    cost = item(sender, args[4]);
                    Integer ca = integer(sender, args[5], 1, 2304, "cost amount");
                    if (cost == null || ca == null) return;
                    costAmount = ca;
                    if (args.length == 7) slotArg = args[6];
                } else if (args.length == 8 || args.length == 9) {
                    give = item(sender, args[4]);
                    Integer am = integer(sender, args[5], 1, 64, "amount");
                    cost = item(sender, args[6]);
                    Integer ca = integer(sender, args[7], 1, 2304, "cost amount");
                    if (give == null || am == null || cost == null || ca == null) return;
                    amount = am;
                    costAmount = ca;
                    if (args.length == 9) slotArg = args[8];
                } else {
                    usage(sender);
                    return;
                }

                int slot;
                if (slotArg != null) {
                    Integer s = integer(sender, slotArg, 0, size - 1, "slot");
                    if (s == null) return;
                    String owner = slotOwner(items, s, "");
                    if (owner != null) {
                        send(sender, "<red>Slot " + s + " is already used by '" + owner + "'.");
                        return;
                    }
                    slot = s;
                } else {
                    slot = firstFreeSlot(items, size);
                    if (slot < 0) {
                        send(sender, "<red>The shop is full. Add rows with /nbw menu set " + shopKey + " rows <1-6>.");
                        return;
                    }
                }

                String path = keyArg;
                items.set(path + ".slot", slot);
                items.set(path + ".material", give.name());
                items.set(path + ".amount", amount);
                items.set(path + ".cost.material", cost.name());
                items.set(path + ".cost.amount", costAmount);
                commit(sender, "<green>Added <white>" + keyArg + "<green>: " + amount + "x " + give.name()
                        + " for " + costAmount + " " + cost.name() + " in slot " + slot + ".");
            }
            case "remove" -> {
                if (existing == null) {
                    send(sender, "<red>No item '" + keyArg + "' in " + shopKey + ".");
                    return;
                }
                items.set(existing, null);
                commit(sender, "<green>Removed <white>" + existing + "<green> from " + shopKey + ".");
            }
            case "price" -> {
                if (existing == null) {
                    send(sender, "<red>No item '" + keyArg + "' in " + shopKey + ".");
                    return;
                }
                if (args.length < 5) {
                    usage(sender);
                    return;
                }
                Integer ca = integer(sender, args[4], 1, 2304, "cost amount");
                if (ca == null) return;
                if (args.length > 5) {
                    Material cm = item(sender, args[5]);
                    if (cm == null) return;
                    items.set(existing + ".cost.material", cm.name());
                }
                items.set(existing + ".cost.amount", ca);
                commit(sender, "<green>" + existing + " now costs <white>" + ca + " "
                        + items.getString(existing + ".cost.material") + "<green>.");
            }
            case "set" -> {
                if (existing == null) {
                    send(sender, "<red>No item '" + keyArg + "' in " + shopKey + ".");
                    return;
                }
                if (args.length < 6) {
                    usage(sender);
                    return;
                }
                String field = args[4].toLowerCase(Locale.ROOT);
                String value = join(args, 5);
                switch (field) {
                    case "material" -> {
                        Material m = item(sender, value);
                        if (m == null) return;
                        items.set(existing + ".material", m.name());
                    }
                    case "cost-material" -> {
                        Material m = item(sender, value);
                        if (m == null) return;
                        items.set(existing + ".cost.material", m.name());
                    }
                    case "amount" -> {
                        Integer v = integer(sender, value, 1, 64, "amount");
                        if (v == null) return;
                        items.set(existing + ".amount", v);
                    }
                    case "cost-amount" -> {
                        Integer v = integer(sender, value, 1, 2304, "cost amount");
                        if (v == null) return;
                        items.set(existing + ".cost.amount", v);
                    }
                    case "slot" -> {
                        Integer v = integer(sender, value, 0, size - 1, "slot");
                        if (v == null) return;
                        String owner = slotOwner(items, v, existing);
                        if (owner != null) {
                            send(sender, "<red>Slot " + v + " is already used by '" + owner + "'.");
                            return;
                        }
                        items.set(existing + ".slot", v);
                    }
                    case "name" -> items.set(existing + ".name",
                            value.equalsIgnoreCase("none") ? null : value);
                    case "team-color", "equip" -> {
                        if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                            send(sender, "<red>" + field + " must be true or false.");
                            return;
                        }
                        items.set(existing + "." + field, Boolean.parseBoolean(value));
                    }
                    default -> {
                        send(sender, "<red>Unknown field. Use: <white>" + String.join(", ", ITEM_FIELDS));
                        return;
                    }
                }
                commit(sender, "<green>Updated <white>" + existing + "<green> (" + field + ").");
            }
            default -> usage(sender);
        }
    }

    // ---- tab completion ---------------------------------------------------

    List<String> complete(String[] args) {
        List<String> out = new ArrayList<>();
        boolean item = args[0].equalsIgnoreCase("item");
        ConfigurationSection shops = plugin.getConfig().getConfigurationSection("shops");
        switch (args.length) {
            case 2 -> out.addAll(item ? List.of("list", "add", "remove", "price", "set") : List.of("create", "list", "set"));
            case 3 -> {
                String a = args[1].toLowerCase(Locale.ROOT);
                if (!(a.equals("create") || a.equals("list") && !item)) out.addAll(plugin.settings().shopIds());
            }
            case 4 -> {
                String a = args[1].toLowerCase(Locale.ROOT);
                if (item && List.of("remove", "price", "set").contains(a)) {
                    String sk = findKey(shops, args[2]);
                    if (sk != null) {
                        ConfigurationSection items = shops.getConfigurationSection(sk + ".items");
                        if (items != null) out.addAll(items.getKeys(false));
                    }
                } else if (!item && a.equals("set")) {
                    out.addAll(List.of("rows", "title"));
                }
            }
            case 5 -> {
                String a = args[1].toLowerCase(Locale.ROOT);
                if (item && a.equals("set")) out.addAll(ITEM_FIELDS);
                if (item && a.equals("add")) out.addAll(materials());
            }
            default -> {
                if (item && args[1].equalsIgnoreCase("add") && (args.length == 6 || args.length == 7 || args.length == 8)) {
                    out.addAll(materials());
                }
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }

    private static List<String> materials() {
        return List.of("IRON_INGOT", "GOLD_INGOT", "DIAMOND", "EMERALD");
    }
}
