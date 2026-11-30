package dev.stratcube.neptunebedwars;

import dev.lrxh.api.NeptuneAPIProvider;
import dev.lrxh.api.arena.IArena;
import dev.lrxh.api.match.IMatch;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class NeptuneBedwars extends JavaPlugin {

    private static NeptuneBedwars instance;
    private Settings settings;
    private ArenaData data;
    private SessionManager sessions;
    private ShopEditor shopEditor;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        if (NeptuneAPIProvider.getAPI() == null) {
            getLogger().severe("Neptune API not available. Disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        settings = new Settings(this);
        data = new ArenaData(this);
        data.load();
        sessions = new SessionManager(this);
        shopEditor = new ShopEditor(this);

        Bukkit.getPluginManager().registerEvents(new MatchHooks(sessions), this);
        Bukkit.getPluginManager().registerEvents(new GameListener(this, sessions), this);
        Bukkit.getPluginManager().registerEvents(shopEditor, this);

        BedwarsCommand command = new BedwarsCommand(this);
        var cmd = getCommand("nbw");
        if (cmd != null) {
            cmd.setExecutor(command);
            cmd.setTabCompleter(command);
        }

        // Generators tick every 5 server ticks.
        Bukkit.getScheduler().runTaskTimer(this, () -> sessions.tick(5), 5L, 5L);
        // Attach to matches already running (plugin reload).
        Bukkit.getScheduler().runTask(this, sessions::attachRunningMatches);
    }

    @Override
    public void onDisable() {
        if (sessions != null) sessions.stopAll();
    }

    void reloadAll() {
        reloadConfig();
        settings = new Settings(this);
        data.load();
    }

    static NeptuneBedwars get() { return instance; }

    Settings settings() { return settings; }

    ArenaData data() { return data; }

    SessionManager sessions() { return sessions; }

    ShopEditor shopEditor() { return shopEditor; }

    static Component mm(String text) {
        return MiniMessage.miniMessage().deserialize(text);
    }

    // ---- public hooks for other plugins ----------------------------------------

    /** True while a match is running bedwars mode on this arena (base name or a duplicate's name). */
    public static boolean isArenaInPlay(IArena arena) {
        return instance != null && instance.sessions.isArenaInPlay(arena.getName());
    }

    /** True if this Neptune match is running with generators/shops. */
    public static boolean isBedwarsMatch(IMatch match) {
        return instance != null && instance.sessions.forMatch(match) != null;
    }
}
