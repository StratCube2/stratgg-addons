package dev.stratcube.neptunebedwars;

import dev.lrxh.api.NeptuneAPIProvider;
import dev.lrxh.api.arena.IArena;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Egg;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import com.destroystokyo.paper.event.entity.ThrownEggHatchEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Block tracking, shop chests, fireballs and bridge eggs. */
final class GameListener implements Listener {

    private final NeptuneBedwars plugin;
    private final SessionManager sessions;
    private final NamespacedKey fireballKey;
    private final NamespacedKey eggKey;
    private final Map<UUID, Long> fireballCooldown = new HashMap<>();

    GameListener(NeptuneBedwars plugin, SessionManager sessions) {
        this.plugin = plugin;
        this.sessions = sessions;
        this.fireballKey = new NamespacedKey(plugin, "bw_fireball");
        this.eggKey = new NamespacedKey(plugin, "bw_bridge_egg");
    }

    // ---- block tracking -----------------------------------------------------
    // Neptune only lets players break blocks it tracked itself. We track every block placed in a
    // bedwars match (including bridge eggs) so those can be broken and blown up too.

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        BedwarsSession s = sessions.forPlayer(event.getPlayer());
        if (s != null) s.trackPlaced(event.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent event) {
        BedwarsSession s = sessions.forPlayer(event.getPlayer());
        if (s == null) return;
        var loc = event.getBlock().getLocation();
        if (s.isShopBlock(loc)) {
            event.setCancelled(true);
        } else if (s.isPlaced(loc)) {
            event.setCancelled(false);
            event.setDropItems(false);
            s.untrack(loc);
        }
    }

    // ---- shop chests + fireballs -------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        BedwarsSession s = sessions.forPlayerInMatch(player);
        Action action = event.getAction();

        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            String shopId = s == null ? null : s.shopAt(event.getClickedBlock().getLocation());
            if (shopId == null && s == null && player.getGameMode() == GameMode.SURVIVAL
                    && player.hasPermission("neptunebedwars.admin")) {
                shopId = configuredShopAt(event.getClickedBlock().getLocation());
            }
            if (shopId != null) {
                event.setCancelled(true);
                Settings.ShopMenuDef def = plugin.settings().shop(shopId);
                if (def == null) {
                    player.sendMessage(NeptuneBedwars.mm("<red>This shop ('" + shopId + "') isn't defined in config.yml."));
                    return;
                }
                ShopMenu.open(player, s, def);
                return;
            }
        }

        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack hand = event.getItem();
        if (hand == null || hand.getType() != Material.FIRE_CHARGE || !plugin.settings().fireballEnabled) return;

        event.setCancelled(true);
        if (s == null || !s.hasParticipant(player)) return;

        long now = System.currentTimeMillis();
        long last = fireballCooldown.getOrDefault(player.getUniqueId(), 0L);
        if (now - last < plugin.settings().fireballCooldown * 50L) return;
        fireballCooldown.put(player.getUniqueId(), now);

        hand.setAmount(hand.getAmount() - 1);
        Vector dir = player.getEyeLocation().getDirection();
        Fireball fb = player.launchProjectile(Fireball.class, dir.clone().multiply(plugin.settings().fireballSpeed));
        fb.setYield((float) plugin.settings().fireballPower);
        fb.setIsIncendiary(false);
        fb.getPersistentDataContainer().set(fireballKey, PersistentDataType.BYTE, (byte) 1);
    }

    private String configuredShopAt(Location location) {
        var api = NeptuneAPIProvider.getAPI();
        if (api == null || location.getWorld() == null) return null;
        for (IArena arena : api.getArenaService().getAllArenas()) {
            if (arena.getName().contains("#") || arena.getMin() == null
                    || !location.getWorld().equals(arena.getMin().getWorld())) continue;
            for (ArenaData.ShopPoint shop : plugin.data().shops(arena.getName())) {
                if (shop.x() == location.getBlockX() && shop.y() == location.getBlockY()
                        && shop.z() == location.getBlockZ()) return shop.shop();
            }
        }
        return null;
    }

    private boolean isOurFireball(Entity e) {
        return e instanceof Fireball && e.getPersistentDataContainer().has(fireballKey, PersistentDataType.BYTE);
    }

    @EventHandler
    public void onExplosionPrime(ExplosionPrimeEvent event) {
        if (isOurFireball(event.getEntity())) event.setFire(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplode(EntityExplodeEvent event) {
        if (!isOurFireball(event.getEntity())) return;
        BedwarsSession s = sessions.at(event.getEntity().getLocation());
        if (s == null) {
            event.blockList().clear();
            return;
        }
        s.filterExplosion(event.blockList());
        event.setYield(0f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFireballDamage(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_EXPLOSION) return;
        if (isOurFireball(event.getDamager())) event.setDamage(plugin.settings().fireballDamage);
    }

    // ---- bridge eggs --------------------------------------------------------

    @EventHandler
    public void onEggLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Egg egg) || !plugin.settings().eggEnabled) return;
        if (!(egg.getShooter() instanceof Player player)) return;
        BedwarsSession s = sessions.forPlayer(player);
        if (s == null || !s.hasParticipant(player)) return;

        egg.getPersistentDataContainer().set(eggKey, PersistentDataType.BYTE, (byte) 1);
        Material wool = s.teamWool(player, Material.WHITE_WOOL);
        new BridgeEggTask(plugin, s, egg, player, wool).runTaskTimer(plugin, 1L, 1L);
    }

    @EventHandler
    public void onEggThrow(ThrownEggHatchEvent event) {
        if (event.getEgg().getPersistentDataContainer().has(eggKey, PersistentDataType.BYTE)) {
            event.setHatching(false);
        }
    }

    // ---- shop inventory -----------------------------------------------------

    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ShopEditor.EditorHolder
                || event.getView().getTopInventory().getHolder() instanceof ShopEditor.ItemEditorHolder
                || event.getView().getTopInventory().getHolder() instanceof ShopEditor.ShopPickerHolder
                || event.getView().getTopInventory().getHolder() instanceof ShopEditor.ShopSettingsHolder) {
            plugin.shopEditor().click(event);
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopMenu.Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) return;
        ShopMenu.click(player, holder, event.getSlot());
    }

    @EventHandler
    public void onShopDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ShopEditor.EditorHolder
                || event.getView().getTopInventory().getHolder() instanceof ShopEditor.ItemEditorHolder
                || event.getView().getTopInventory().getHolder() instanceof ShopEditor.ShopPickerHolder
                || event.getView().getTopInventory().getHolder() instanceof ShopEditor.ShopSettingsHolder) {
            plugin.shopEditor().drag(event);
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof ShopMenu.Holder) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        fireballCooldown.remove(event.getPlayer().getUniqueId());
    }
}
