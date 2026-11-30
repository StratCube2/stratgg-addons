package dev.stratcube.neptunebedwars;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The chest-shop GUI. Items and prices come from config.yml. */
final class ShopMenu {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    static final class Holder implements InventoryHolder {
        final BedwarsSession session;
        final Settings.ShopMenuDef def;
        private Inventory inventory;

        Holder(BedwarsSession session, Settings.ShopMenuDef def) {
            this.session = session;
            this.def = def;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private ShopMenu() {}

    static void open(Player player, BedwarsSession session, Settings.ShopMenuDef def) {
        Holder holder = new Holder(session, def);
        Inventory inv = org.bukkit.Bukkit.createInventory(holder, def.rows() * 9, MM.deserialize(def.title()));
        holder.inventory = inv;
        for (Settings.ShopEntry e : def.entries()) {
            if (e.slot() < 0 || e.slot() >= inv.getSize()) continue;
            inv.setItem(e.slot(), display(player, session, e));
        }
        player.openInventory(inv);
    }

    private static ItemStack display(Player player, BedwarsSession session, Settings.ShopEntry e) {
        Material shown = e.teamColor() && session != null && session.hasParticipant(player)
                ? session.teamWool(player, e.give()) : e.give();
        ItemStack stack = new ItemStack(shown, e.amount());
        ItemMeta meta = stack.getItemMeta();
        if (e.name() != null) meta.displayName(MM.deserialize("<!italic>" + e.name()));
        List<Component> lore = new ArrayList<>();
        lore.add(MM.deserialize("<!italic><gray>Cost: <white>" + e.costAmount() + " " + pretty(e.costMaterial())));
        lore.add(MM.deserialize("<!italic><yellow>Click to purchase"));
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    static void click(Player player, Holder holder, int slot) {
        Settings.ShopEntry entry = null;
        for (Settings.ShopEntry e : holder.def.entries()) if (e.slot() == slot) entry = e;
        if (entry == null) return;

        BedwarsSession session = holder.session;
        if (session != null && session.isClosed()) {
            player.closeInventory();
            return;
        }

        PlayerInventory inv = player.getInventory();
        if (count(inv, entry.costMaterial()) < entry.costAmount()) {
            player.sendMessage(MM.deserialize(NeptuneBedwars.get().settings().message("not-enough",
                    "<red>You need <white>{cost}<red> to buy that.")
                    .replace("{cost}", entry.costAmount() + " " + pretty(entry.costMaterial()))));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }

        Material give = entry.teamColor() && session != null && session.hasParticipant(player)
                ? session.teamWool(player, entry.give()) : entry.give();
        ItemStack stack = new ItemStack(give, entry.amount());
        if (entry.name() != null) {
            ItemMeta meta = stack.getItemMeta();
            meta.displayName(MM.deserialize("<!italic>" + entry.name()));
            stack.setItemMeta(meta);
        }

        boolean armor = entry.equip() && isArmor(give);
        if (!armor && !canFit(inv, stack)) {
            player.sendMessage(MM.deserialize(NeptuneBedwars.get().settings().message("inventory-full",
                    "<red>Your inventory is full.")));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }

        remove(inv, entry.costMaterial(), entry.costAmount());
        if (armor) {
            equipFullSet(inv, give);
        } else {
            inv.addItem(stack);
        }
        player.sendMessage(MM.deserialize(NeptuneBedwars.get().settings().message("bought",
                "<green>Purchased <white>{item}<green>.").replace("{item}", pretty(give))));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
    }

    // ---- armor ------------------------------------------------------------

    private static boolean isArmor(Material m) {
        String n = m.name();
        return n.endsWith("_BOOTS") || n.endsWith("_LEGGINGS") || n.endsWith("_CHESTPLATE") || n.endsWith("_HELMET");
    }

    /** Buying armor gives the whole matching set (leggings + boots), the way bedwars does. */
    private static void equipFullSet(PlayerInventory inv, Material anyPiece) {
        String tier = anyPiece.name().substring(0, anyPiece.name().lastIndexOf('_'));
        Material boots = Material.matchMaterial(tier + "_BOOTS");
        Material legs = Material.matchMaterial(tier + "_LEGGINGS");
        if (boots != null) inv.setBoots(new ItemStack(boots));
        if (legs != null) inv.setLeggings(new ItemStack(legs));
    }

    // ---- inventory helpers --------------------------------------------------

    static int count(PlayerInventory inv, Material m) {
        int c = 0;
        for (ItemStack s : inv.getStorageContents()) if (s != null && s.getType() == m) c += s.getAmount();
        return c;
    }

    static void remove(PlayerInventory inv, Material m, int amount) {
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length && amount > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType() != m) continue;
            int take = Math.min(s.getAmount(), amount);
            amount -= take;
            if (s.getAmount() - take <= 0) contents[i] = null;
            else s.setAmount(s.getAmount() - take);
        }
        inv.setStorageContents(contents);
    }

    private static boolean canFit(PlayerInventory inv, ItemStack stack) {
        int remaining = stack.getAmount();
        for (ItemStack s : inv.getStorageContents()) {
            if (s == null || s.getType().isAir()) return true;
            if (s.isSimilar(stack)) {
                remaining -= (s.getMaxStackSize() - s.getAmount());
                if (remaining <= 0) return true;
            }
        }
        return false;
    }

    static String pretty(Material m) {
        String[] parts = m.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
