package dev.stratcube.neptuneocm;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

final class MenuListener implements Listener {

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof KitMenu menu)) return;
        event.setCancelled(true); // nothing can be moved in or out of this menu
        if (event.getClickedInventory() == event.getView().getTopInventory()) {
            menu.toggle(event.getSlot());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof KitMenu) {
            event.setCancelled(true);
        }
    }
}
