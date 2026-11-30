package dev.stratcube.neptunebedwars;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-game editing of shop menus, items and prices. Everything is written to config.yml
 * (the same "shops:" section you would otherwise edit by hand) and reloaded immediately.
 *
 * /nbw menu create|list|set ...
 * /nbw item list|add|remove|price|set ...
 */
final class ShopEditor implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final int EDITOR_SIZE = 54;
    private static final int SHOP_PAGE_SIZE = 45;
    private static final List<Material> CURRENCIES = List.of(
            Material.IRON_INGOT, Material.GOLD_INGOT, Material.DIAMOND, Material.EMERALD);

    static final List<String> ITEM_FIELDS = List.of(
            "material", "amount", "slot", "name", "team-color", "equip", "cost-material", "cost-amount");

    static final class ShopPickerHolder implements InventoryHolder {
        final List<String> shops;
        final int page;
        private Inventory inventory;

        ShopPickerHolder(List<String> shops, int page) {
            this.shops = shops;
            this.page = page;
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

    static final class ShopSettingsHolder implements InventoryHolder {
        final String shop;
        private Inventory inventory;

        ShopSettingsHolder(String shop) {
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
    private final Map<UUID, PendingInput> pendingInputs = new ConcurrentHashMap<>();
    private final Map<UUID, String> movingItems = new ConcurrentHashMap<>();

    private record PendingInput(String action, String shop, String item) {}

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
        send(to, "<gray>/nbw menu remove <shop>");
        send(to, "<gray>/nbw menu set <shop> rows|title <value>");
        send(to, "<gray>/nbw item list <shop>");
        send(to, "<gray>/nbw item add <shop> <key> <costMaterial> <costAmount> [slot]  <dark_gray>(gives the item you hold)");
        send(to, "<gray>/nbw item add <shop> <key> <giveMaterial> <amount> <costMaterial> <costAmount> [slot]");
        send(to, "<gray>/nbw item price <shop> <key> <costAmount> [costMaterial]");
        send(to, "<gray>/nbw item set <shop> <key> <field> <value>  <dark_gray>(" + String.join(", ", ITEM_FIELDS) + ")");
        send(to, "<gray>/nbw item remove <shop> <key>");
    }

    void openEditor(Player player) {
        openEditor(player, 0);
    }

    private void openEditor(Player player, int requestedPage) {
        List<String> shops = new ArrayList<>(plugin.settings().shopIds());
        int pages = Math.max(1, (shops.size() + SHOP_PAGE_SIZE - 1) / SHOP_PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        ShopPickerHolder holder = new ShopPickerHolder(shops, page);
        Inventory inventory = org.bukkit.Bukkit.createInventory(holder, EDITOR_SIZE,
                MM.deserialize("<yellow><bold>Shop Editor"));
        holder.inventory = inventory;
        int start = page * SHOP_PAGE_SIZE;
        for (int slot = 0; slot < SHOP_PAGE_SIZE && start + slot < shops.size(); slot++) {
            String shop = shops.get(start + slot);
            ConfigurationSection config = plugin.getConfig().getConfigurationSection("shops." + shop);
            int rows = config == null ? 4 : config.getInt("rows", 4);
            String title = config == null ? shop : config.getString("title", shop);
            inventory.setItem(slot, namedItem(Material.CHEST, "<yellow>" + shop,
                    List.of("<gray>Left-click: edit shop items", "<gray>Right-click: shop settings",
                            "<dark_gray>Title: " + title, "<dark_gray>Rows: " + rows)));
        }
        inventory.setItem(45, namedItem(Material.ARROW, "<yellow>Previous page", List.of("<gray>Page " + (page + 1) + " of " + pages)));
        inventory.setItem(49, namedItem(Material.EMERALD, "<green>Create a shop",
                List.of("<gray>Click, then type a shop ID in chat.", "<dark_gray>Type cancel to stop.")));
        inventory.setItem(53, namedItem(Material.ARROW, "<yellow>Next page", List.of("<gray>Page " + (page + 1) + " of " + pages)));
        inventory.setItem(47, namedItem(Material.PAPER, "<white>Page " + (page + 1) + "/" + pages,
                List.of("<gray>" + shops.size() + " shops")));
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
            if (slot == 49) {
                beginShopCreation(player);
                return;
            }
            int pages = Math.max(1, (holder.shops.size() + SHOP_PAGE_SIZE - 1) / SHOP_PAGE_SIZE);
            if (slot == 45 && holder.page > 0) {
                openEditor(player, holder.page - 1);
                return;
            }
            if (slot == 53 && holder.page + 1 < pages) {
                openEditor(player, holder.page + 1);
                return;
            }
            int index = holder.page * SHOP_PAGE_SIZE + slot;
            if (slot >= 0 && slot < SHOP_PAGE_SIZE && index < holder.shops.size()) {
                String shop = holder.shops.get(index);
                if (event.isRightClick()) openShopSettings(player, shop);
                else openShop(player, shop);
            }
            return;
        }
        if (top.getHolder() instanceof ShopSettingsHolder holder) {
            event.setCancelled(true);
            if (event.getClickedInventory() != top) return;
            editShopSettings(player, holder, event.getSlot());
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
            String selected = movingItems.get(player.getUniqueId());
            if (selected != null) {
                moveItem(player, holder.shop, selected, slot);
                return;
            }
            if (itemKey != null && event.isShiftClick()) {
                movingItems.put(player.getUniqueId(), itemKey);
                player.sendMessage(NeptuneBedwars.mm("<yellow>Moving <white>" + itemKey
                        + "<yellow>: click an empty slot to move it or another item to swap positions. Escape to cancel."));
                return;
            }
            if (itemKey != null) {
                openItemEditor(player, holder.shop, itemKey);
                return;
            }
            ItemStack cursor = event.getCursor();
            if (cursor == null || cursor.getType().isAir()) return;
            int rows = plugin.getConfig().getInt("shops." + holder.shop + ".rows", 4);
            if (slot >= rows * 9) {
                player.sendMessage(NeptuneBedwars.mm("<red>That slot is outside this shop's "
                        + rows + " rows. Increase its rows with <white>/nbw menu set " + holder.shop + " rows <1-6><red>."));
                return;
            }
            addItem(player, holder.shop, slot, cursor);
            return;
        }
        if (top.getHolder() instanceof ItemEditorHolder holder) {
            event.setCancelled(true);
            if (event.getClickedInventory() != top) return;
            editItem(player, holder, event.getSlot(), event.isShiftClick());
        }
    }

    void drag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof ShopPickerHolder || holder instanceof EditorHolder
                || holder instanceof ShopSettingsHolder || holder instanceof ItemEditorHolder) {
            event.setCancelled(true);
            if (holder instanceof EditorHolder && event.getWhoClicked() instanceof Player player
                    && event.getRawSlots().stream().anyMatch(slot -> slot < event.getView().getTopInventory().getSize())) {
                player.sendMessage(NeptuneBedwars.mm("<gray>Click an empty shop slot with an item on your cursor to add it."));
            }
        }
    }

    @EventHandler
    public void onClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof EditorHolder) {
            movingItems.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        PendingInput pending = pendingInputs.remove(event.getPlayer().getUniqueId());
        if (pending == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        String input = event.getMessage().trim();
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> completeInput(player, pending, input));
    }

    private void beginShopCreation(Player player) {
        pendingInputs.put(player.getUniqueId(), new PendingInput("create-shop", null, null));
        player.closeInventory();
        player.sendMessage(NeptuneBedwars.mm("<yellow>Type a new shop ID in chat (letters, numbers, - or _), or <white>cancel<yellow>."));
    }

    private void beginNameEdit(Player player, ItemEditorHolder holder) {
        pendingInputs.put(player.getUniqueId(), new PendingInput("edit-name", holder.shop, holder.item));
        player.closeInventory();
        player.sendMessage(NeptuneBedwars.mm("<yellow>Type the item's MiniMessage display name, or <white>none<yellow> to clear it, or <white>cancel<yellow>."));
    }

    private void beginTitleEdit(Player player, String shop) {
        pendingInputs.put(player.getUniqueId(), new PendingInput("edit-title", shop, null));
        player.closeInventory();
        player.sendMessage(NeptuneBedwars.mm("<yellow>Type the shop title using MiniMessage, or <white>cancel<yellow>."));
    }

    private void beginItemValueEdit(Player player, ItemEditorHolder holder, String action, String prompt) {
        pendingInputs.put(player.getUniqueId(), new PendingInput(action, holder.shop, holder.item));
        player.closeInventory();
        player.sendMessage(NeptuneBedwars.mm(prompt + " Type a value in chat, or <white>cancel<yellow>."));
    }

    private void confirmShopDelete(Player player, String shop) {
        pendingInputs.put(player.getUniqueId(), new PendingInput("delete-shop", shop, null));
        player.closeInventory();
        player.sendMessage(NeptuneBedwars.mm("<red>Delete shop <white>" + shop
                + "<red> and all its items? Type <white>DELETE " + shop + "<red> to confirm, or <white>cancel<red>."));
    }

    private void completeInput(Player player, PendingInput pending, String input) {
        if (input.equalsIgnoreCase("cancel")) {
            player.sendMessage(NeptuneBedwars.mm("<gray>Shop editor input cancelled."));
            return;
        }
        if (pending.action().equals("delete-shop")) {
            if (!input.equals("DELETE " + pending.shop())) {
                player.sendMessage(NeptuneBedwars.mm("<red>Confirmation didn't match. The shop was not deleted."));
                openShopSettings(player, pending.shop());
                return;
            }
            int registrations = deleteShop(pending.shop());
            if (registrations < 0) {
                player.sendMessage(NeptuneBedwars.mm("<red>That shop no longer exists."));
                openEditor(player);
                return;
            }
            player.sendMessage(NeptuneBedwars.mm("<green>Deleted shop <white>" + pending.shop()
                    + "<green> and its items and " + registrations + " arena chest registration(s)."));
            openEditor(player);
            return;
        }
        if (pending.action().equals("edit-title")) {
            ConfigurationSection shop = plugin.getConfig().getConfigurationSection("shops." + pending.shop());
            if (shop == null) {
                player.sendMessage(NeptuneBedwars.mm("<red>That shop no longer exists."));
                openEditor(player);
                return;
            }
            shop.set("title", input);
            commit(player, "<green>Updated the title for <white>" + pending.shop() + "<green>.");
            openShopSettings(player, pending.shop());
            return;
        }
        if (pending.action().equals("edit-cost-material")) {
            Material material = Material.matchMaterial(input);
            if (material == null || !material.isItem() || material.isAir()) {
                player.sendMessage(NeptuneBedwars.mm("<red>That isn't a valid item material."));
                openItemEditor(player, pending.shop(), pending.item());
                return;
            }
            ConfigurationSection item = itemConfig(pending.shop(), pending.item());
            if (item == null) {
                openShop(player, pending.shop());
                return;
            }
            item.set("cost.material", material.name());
            saveEditorChanges();
            openItemEditor(player, pending.shop(), pending.item());
            return;
        }
        if (pending.action().equals("edit-material")) {
            Material material = Material.matchMaterial(input);
            if (material == null || !material.isItem() || material.isAir()) {
                player.sendMessage(NeptuneBedwars.mm("<red>That isn't a valid item material."));
                openItemEditor(player, pending.shop(), pending.item());
                return;
            }
            ConfigurationSection item = itemConfig(pending.shop(), pending.item());
            if (item == null) {
                openShop(player, pending.shop());
                return;
            }
            item.set("material", material.name());
            saveEditorChanges();
            openItemEditor(player, pending.shop(), pending.item());
            return;
        }
        if (pending.action().equals("edit-amount") || pending.action().equals("edit-cost")) {
            int minimum = 1;
            int maximum = pending.action().equals("edit-amount") ? 64 : 2304;
            Integer value = integer(player, input, minimum, maximum,
                    pending.action().equals("edit-amount") ? "item quantity" : "cost");
            if (value == null) {
                openItemEditor(player, pending.shop(), pending.item());
                return;
            }
            ConfigurationSection item = itemConfig(pending.shop(), pending.item());
            if (item == null) {
                openShop(player, pending.shop());
                return;
            }
            item.set(pending.action().equals("edit-amount") ? "amount" : "cost.amount", value);
            saveEditorChanges();
            openItemEditor(player, pending.shop(), pending.item());
            return;
        }
        if (pending.action().equals("create-shop")) {
            String id = input.toLowerCase(Locale.ROOT);
            if (!validId(id)) {
                player.sendMessage(NeptuneBedwars.mm("<red>Shop names may only use a-z, 0-9, _ and -."));
                openEditor(player);
                return;
            }
            ConfigurationSection shops = plugin.getConfig().getConfigurationSection("shops");
            if (findKey(shops, id) != null) {
                player.sendMessage(NeptuneBedwars.mm("<red>A shop called '" + id + "' already exists."));
                openEditor(player);
                return;
            }
            if (shops == null) shops = plugin.getConfig().createSection("shops");
            ConfigurationSection shop = shops.createSection(id);
            shop.set("title", "<yellow><bold>" + id);
            shop.set("rows", 4);
            shop.createSection("items");
            commit(player, "<green>Created shop <white>" + id + "<green>. Add items by holding one and clicking an empty slot; shift-click an item to move it.");
            openShop(player, id);
            return;
        }
        ConfigurationSection item = itemConfig(pending.shop(), pending.item());
        if (item == null) {
            player.sendMessage(NeptuneBedwars.mm("<red>That shop item no longer exists."));
            openShop(player, pending.shop());
            return;
        }
        item.set("name", input.equalsIgnoreCase("none") ? null : input);
        saveEditorChanges();
        player.sendMessage(NeptuneBedwars.mm("<green>Updated the display name for <white>" + pending.item() + "<green>."));
        openItemEditor(player, pending.shop(), pending.item());
    }

    private void openShop(Player player, String shop) {
        EditorHolder holder = new EditorHolder(shop);
        int rows = Math.max(1, Math.min(6, plugin.getConfig().getInt("shops." + shop + ".rows", 4)));
        Inventory inventory = org.bukkit.Bukkit.createInventory(holder, rows * 9,
                MM.deserialize("<yellow>Editing: <white>" + shop));
        holder.inventory = inventory;
        ConfigurationSection items = shopItems(shop);
        if (items != null) {
            for (String key : items.getKeys(false)) {
                ConfigurationSection item = items.getConfigurationSection(key);
                if (item == null) continue;
                int slot = item.getInt("slot", -1);
                Material material = Material.matchMaterial(item.getString("material", ""));
                if (slot < 0 || slot >= inventory.getSize() || material == null || material.isAir()) continue;
                String name = item.getString("name");
                List<String> lore = List.of(
                        "<gray>Cost: <white>" + item.getInt("cost.amount", 1) + " "
                                + ShopMenu.pretty(Material.matchMaterial(item.getString("cost.material", "IRON_INGOT")) == null
                                ? Material.IRON_INGOT : Material.matchMaterial(item.getString("cost.material", "IRON_INGOT"))),
                        "<yellow>Click to edit",
                        "<gray>Shift-click, then click another slot to move/swap");
                inventory.setItem(slot, namedItem(material, name == null ? "<yellow>" + key : name, lore,
                        Math.max(1, Math.min(64, item.getInt("amount", 1)))));
            }
        }
        player.sendMessage(NeptuneBedwars.mm("<gray>Click an item to edit it. Shift-click it, then click a destination to move/swap. "
                + "Hold an item and click an empty slot to add it."));
        player.openInventory(inventory);
    }

    private void openShopSettings(Player player, String shop) {
        ConfigurationSection config = plugin.getConfig().getConfigurationSection("shops." + shop);
        if (config == null) {
            player.sendMessage(NeptuneBedwars.mm("<red>That shop no longer exists."));
            openEditor(player);
            return;
        }
        ShopSettingsHolder holder = new ShopSettingsHolder(shop);
        Inventory inventory = org.bukkit.Bukkit.createInventory(holder, 27,
                MM.deserialize("<yellow>Shop settings: <white>" + shop));
        holder.inventory = inventory;
        inventory.setItem(4, namedItem(Material.NAME_TAG, "<yellow>Edit shop title",
                List.of("<gray>Current: " + config.getString("title", "<yellow>Shop"),
                        "<gray>Click to enter MiniMessage text in chat")));
        inventory.setItem(11, namedItem(Material.RED_DYE, "<red>Fewer rows",
                List.of("<gray>Current: " + config.getInt("rows", 4), "<gray>Minimum: 1")));
        inventory.setItem(13, namedItem(Material.BOOK, "<yellow>Menu rows: " + config.getInt("rows", 4),
                List.of("<gray>Each row adds 9 item slots")));
        inventory.setItem(15, namedItem(Material.LIME_DYE, "<green>More rows",
                List.of("<gray>Current: " + config.getInt("rows", 4), "<gray>Maximum: 6")));
        inventory.setItem(22, namedItem(Material.TNT, "<red>Delete shop",
                List.of("<gray>Deletes this shop and all its items",
                        "<dark_gray>Requires typing DELETE " + shop + " in chat")));
        inventory.setItem(26, namedItem(Material.OAK_DOOR, "<gray>Back to shops",
                List.of("<gray>Return to the shop list")));
        player.openInventory(inventory);
    }

    private void editShopSettings(Player player, ShopSettingsHolder holder, int slot) {
        ConfigurationSection shop = plugin.getConfig().getConfigurationSection("shops." + holder.shop);
        if (shop == null) {
            openEditor(player);
            return;
        }
        switch (slot) {
            case 4 -> beginTitleEdit(player, holder.shop);
            case 11, 15 -> {
                int currentRows = Math.max(1, Math.min(6, shop.getInt("rows", 4)));
                int rows = Math.max(1, Math.min(6, currentRows + (slot == 11 ? -1 : 1)));
                if (rows == currentRows) return;
                ConfigurationSection items = shop.getConfigurationSection("items");
                if (items != null) {
                    for (String key : items.getKeys(false)) {
                        ConfigurationSection item = items.getConfigurationSection(key);
                        if (item != null && item.getInt("slot", 0) >= rows * 9) {
                            player.sendMessage(NeptuneBedwars.mm("<red>Move <white>" + key
                                    + "<red> into the first " + rows + " row(s) before reducing the shop size."));
                            return;
                        }
                    }
                }
                shop.set("rows", rows);
                commit(player, "<green>" + holder.shop + " now has " + rows + " row(s).");
                openShopSettings(player, holder.shop);
            }
            case 22 -> confirmShopDelete(player, holder.shop);
            case 26 -> openEditor(player);
            default -> { }
        }
    }

    private void moveItem(Player player, String shop, String itemKey, int destination) {
        ConfigurationSection items = shopItems(shop);
        ConfigurationSection item = itemConfig(shop, itemKey);
        int size = Math.max(9, Math.min(EDITOR_SIZE,
                plugin.getConfig().getInt("shops." + shop + ".rows", 4) * 9));
        if (item == null || destination < 0 || destination >= size) {
            movingItems.remove(player.getUniqueId());
            openShop(player, shop);
            return;
        }
        int source = item.getInt("slot", -1);
        if (source == destination) {
            movingItems.remove(player.getUniqueId());
            openShop(player, shop);
            return;
        }
        String otherKey = itemAt(items, destination);
        if (otherKey != null) {
            ConfigurationSection other = items.getConfigurationSection(otherKey);
            if (other != null) other.set("slot", source);
        }
        item.set("slot", destination);
        movingItems.remove(player.getUniqueId());
        saveEditorChanges();
        player.sendMessage(NeptuneBedwars.mm("<green>Moved <white>" + itemKey + "<green> to slot "
                + destination + (otherKey == null ? "." : " and swapped with " + otherKey + ".")));
        openShop(player, shop);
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

        inventory.setItem(4, namedItem(material, "<yellow>Edit sold item",
                List.of("<gray>Current: " + material.name(),
                        "<gray>Hold a material and click to use it, or click empty-handed to type a material name."),
                        Math.max(1, Math.min(64, amount))));
        inventory.setItem(5, namedItem(Material.NAME_TAG, "<yellow>Edit display name",
                List.of("<gray>Current: " + item.getString("name", "<yellow>" + itemKey),
                        "<gray>Click to enter MiniMessage text in chat")));
        inventory.setItem(10, namedItem(currency, "<yellow>Previous currency",
                List.of("<gray>Click: cycle standard currency left",
                        "<gray>Shift-click: enter any cost material")));
        inventory.setItem(11, namedItem(Material.RED_DYE, "<red>Lower cost", List.of("<gray>Current: " + cost)));
        inventory.setItem(12, namedItem(Material.LEATHER_BOOTS, "<yellow>Toggle team color",
                List.of("<gray>Current: " + item.getBoolean("team-color", false))));
        inventory.setItem(13, namedItem(currency, "<yellow>Cost: " + cost + " " + ShopMenu.pretty(currency),
                List.of("<gray>Price the player pays", "<gray>Click to enter the exact cost in chat")));
        inventory.setItem(14, namedItem(Material.IRON_CHESTPLATE, "<yellow>Toggle armor equip",
                List.of("<gray>Current: " + item.getBoolean("equip", false))));
        inventory.setItem(15, namedItem(Material.LIME_DYE, "<green>Raise cost", List.of("<gray>Current: " + cost)));
        inventory.setItem(16, namedItem(currency, "<yellow>Next currency",
                List.of("<gray>Click: cycle standard currency right",
                        "<gray>Shift-click: enter any cost material")));
        inventory.setItem(19, namedItem(Material.RED_DYE, "<red>Lower item quantity", List.of("<gray>Current: " + amount)));
        inventory.setItem(20, namedItem(material, "<yellow>Quantity: " + amount,
                List.of("<gray>Amount given per purchase", "<gray>Click to enter an exact quantity in chat"),
                Math.max(1, Math.min(64, amount))));
        inventory.setItem(21, namedItem(Material.LIME_DYE, "<green>Raise item quantity", List.of("<gray>Current: " + amount)));
        inventory.setItem(22, namedItem(Material.BARRIER, "<red>Remove item", List.of("<gray>Remove this shop item")));
        inventory.setItem(23, namedItem(Material.ARROW, "<yellow>Move slot left", List.of("<gray>Current slot: " + slot)));
        inventory.setItem(24, namedItem(Material.PAPER, "<yellow>Slot: " + slot, List.of("<gray>Position in the shop")));
        inventory.setItem(25, namedItem(Material.ARROW, "<yellow>Move slot right", List.of("<gray>Current slot: " + slot)));
        inventory.setItem(26, namedItem(Material.OAK_DOOR, "<gray>Back to shop", List.of("<gray>Return to the shop layout")));
        player.openInventory(inventory);
    }

    private void editItem(Player player, ItemEditorHolder holder, int slot, boolean shiftClick) {
        ConfigurationSection item = itemConfig(holder.shop, holder.item);
        if (item == null) {
            openShop(player, holder.shop);
            return;
        }
        if (slot == 4) {
            ItemStack cursor = player.getItemOnCursor();
            if (cursor == null || cursor.getType().isAir()) {
                beginItemValueEdit(player, holder, "edit-material",
                        "<yellow>Enter a Bukkit item material name (for example DIAMOND_SWORD).");
                return;
            }
            if (!cursor.getType().isItem()) return;
            item.set("material", cursor.getType().name());
            saveEditorChanges();
            openItemEditor(player, holder.shop, holder.item);
            return;
        }
        if (slot == 5) {
            beginNameEdit(player, holder);
            return;
        }
        if (slot == 13) {
            beginItemValueEdit(player, holder, "edit-cost", "<yellow>Current cost: "
                    + item.getInt("cost.amount", 1) + ". Valid range: 1-2304.");
            return;
        }
        if (slot == 20) {
            beginItemValueEdit(player, holder, "edit-amount", "<yellow>Current quantity: "
                    + item.getInt("amount", 1) + ". Valid range: 1-64.");
            return;
        }
        if ((slot == 10 || slot == 16) && shiftClick) {
            beginItemValueEdit(player, holder, "edit-cost-material",
                    "<yellow>Enter a cost material name (for example IRON_INGOT).");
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
                int menuSize = Math.max(9, Math.min(EDITOR_SIZE,
                        plugin.getConfig().getInt("shops." + holder.shop + ".rows", 4) * 9));
                int oldSlot = Math.max(0, Math.min(menuSize - 1, item.getInt("slot", 0)));
                int newSlot = Math.floorMod(oldSlot + (slot == 23 ? -1 : 1), menuSize);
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
        player.sendMessage(NeptuneBedwars.mm("<green>Added <white>" + key + "<green> to " + shop
                + " for 1 Iron Ingot. Your held item was not consumed; click the entry to edit all its settings."));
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
        send(sender, message + " <dark_gray>(saved and live)");
    }

    private int deleteShop(String shop) {
        ConfigurationSection shops = plugin.getConfig().getConfigurationSection("shops");
        String key = findKey(shops, shop);
        if (key == null) return -1;
        shops.set(key, null);
        int registrations = plugin.data().removeShopReferences(key);
        plugin.saveConfig();
        plugin.reloadAll();
        return registrations;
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
            case "remove" -> {
                if (args.length < 3) {
                    usage(sender);
                    return;
                }
                String key = findKey(shops, args[2]);
                if (key == null) {
                    send(sender, "<red>No shop called '" + args[2] + "'.");
                    return;
                }
                int registered = deleteShop(key);
                if (registered < 0) {
                    send(sender, "<red>No shop called '" + args[2] + "'.");
                    return;
                }
                send(sender, "<green>Removed shop <white>" + key + "<green> and " + registered
                        + " arena chest registration(s).");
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
            case 2 -> out.addAll(item ? List.of("list", "add", "remove", "price", "set")
                    : List.of("create", "list", "remove", "set"));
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
