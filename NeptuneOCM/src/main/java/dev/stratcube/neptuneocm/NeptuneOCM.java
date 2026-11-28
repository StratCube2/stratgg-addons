package dev.stratcube.neptuneocm;

import kernitus.plugin.OldCombatMechanics.api.OldCombatMechanicsAPI;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class NeptuneOCM extends JavaPlugin {

    private CombatManager combat;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        RegisteredServiceProvider<OldCombatMechanicsAPI> registration =
                Bukkit.getServicesManager().getRegistration(OldCombatMechanicsAPI.class);
        if (registration == null) {
            getLogger().severe("OldCombatMechanics API not available. Disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        combat = new CombatManager(this, registration.getProvider());
        combat.reload();

        Bukkit.getPluginManager().registerEvents(new MatchListener(combat), this);
        Bukkit.getPluginManager().registerEvents(new MenuListener(), this);

        // Safety net: players who forfeit mid-match (team/FFA) don't trigger MatchEndEvent for themselves.
        Bukkit.getScheduler().runTaskTimer(this, combat::sweep, 20L, 20L);
    }

    @Override
    public void onDisable() {
        if (combat != null) combat.clearAll();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("menu")) {
            if (sender instanceof Player player) {
                KitMenu.open(player, combat);
            } else {
                sender.sendMessage("Run this in-game to open the menu. Console: /" + label + " <reload|list>");
            }
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            combat.reload();
            sender.sendMessage("NeptuneOCM reloaded.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            sender.sendMessage("Modeset: " + combat.getModeset());
            sender.sendMessage("Kits: " + (combat.isAllKits() ? "*" : String.join(", ", combat.getKits())));
            sender.sendMessage("Players currently on 1.8 combat: " + combat.activeCount());
            return true;
        }
        sender.sendMessage("/" + label + " <menu|reload|list>");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("menu", "reload", "list") : List.of();
    }
}
