package dev.stratcube.neptuneocm;

import dev.lrxh.api.NeptuneAPI;
import dev.lrxh.api.NeptuneAPIProvider;
import dev.lrxh.api.kit.IKit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Chest GUI listing every Neptune kit. Click a kit to toggle 1.8 (OCM) combat for it. */
final class KitMenu implements InventoryHolder {

    static final int MAX_KITS = 54;

    private final CombatManager combat;
    private final List<IKit> kits;
    private final Inventory inventory;

    private KitMenu(CombatManager combat, List<IKit> kits) {
        this.combat = combat;
        this.kits = kits;
        int rows = Math.max(1, Math.min(6, (kits.size() + 8) / 9));
        this.inventory = Bukkit.createInventory(this, rows * 9, Component.text("1.8 Combat Kits"));
        render();
    }

    /** Opens the menu, or tells the player why it can't. */
    static void open(Player player, CombatManager combat) {
        NeptuneAPI api = NeptuneAPIProvider.getAPI();
        if (api == null) {
            player.sendMessage(Component.text("Neptune API isn't available.", NamedTextColor.RED));
            return;
        }
        List<IKit> kits = new ArrayList<>(api.getKitService().getAllKits());
        if (kits.isEmpty()) {
            player.sendMessage(Component.text("Neptune has no kits yet.", NamedTextColor.RED));
            return;
        }
        if (kits.size() > MAX_KITS) {
            player.sendMessage(Component.text("Showing the first " + MAX_KITS + " of " + kits.size()
                    + " kits. Edit config.yml for the rest.", NamedTextColor.YELLOW));
            kits = kits.subList(0, MAX_KITS);
        }
        player.openInventory(new KitMenu(combat, kits).getInventory());
    }

    void toggle(int slot) {
        if (slot < 0 || slot >= kits.size()) return;
        IKit kit = kits.get(slot);
        List<String> allNames = kits.stream().map(IKit::getName).toList();
        combat.setKitEnabled(kit.getName(), !combat.usesOcm(kit), allNames);
        inventory.setItem(slot, buildItem(kit));
    }

    private void render() {
        for (int i = 0; i < kits.size(); i++) {
            inventory.setItem(i, buildItem(kits.get(i)));
        }
    }

    private ItemStack buildItem(IKit kit) {
        boolean enabled = combat.usesOcm(kit);

        ItemStack icon = kit.getIcon();
        ItemStack item = (icon == null || icon.getType().isAir()) ? new ItemStack(Material.BARRIER) : icon.clone();
        item.setAmount(1);

        ItemMeta meta = item.getItemMeta();
        meta.displayName(plain(kit.getName(), NamedTextColor.WHITE));
        meta.lore(List.of(
                plain(enabled ? "1.8 combat: ENABLED" : "1.8 combat: DISABLED",
                        enabled ? NamedTextColor.GREEN : NamedTextColor.RED),
                plain("Click to " + (enabled ? "disable" : "enable"), NamedTextColor.GRAY),
                plain("Applies to new matches.", NamedTextColor.DARK_GRAY)));
        meta.setEnchantmentGlintOverride(enabled);
        item.setItemMeta(meta);
        return item;
    }

    private static Component plain(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
