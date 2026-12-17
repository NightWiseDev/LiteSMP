package by.nightwisedev.litesmp;

import by.nightwisedev.litesmp.command.AdminCommand;
import by.nightwisedev.litesmp.command.HomeCommands;
import by.nightwisedev.litesmp.command.RtpCommand;
import by.nightwisedev.litesmp.command.TpaCommand;
import by.nightwisedev.litesmp.home.HomeManager;
import by.nightwisedev.litesmp.home.HomeStorage;
import by.nightwisedev.litesmp.listener.PlayerListener;
import by.nightwisedev.litesmp.teleport.TeleportService;
import by.nightwisedev.litesmp.teleport.TpaManager;
import by.nightwisedev.litesmp.utils.Messages;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.util.Locale;

public final class LiteSMP extends JavaPlugin {

    private Messages messages;
    private HomeManager homeManager;
    private TpaManager tpaManager;
    private boolean sharedStorage;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        messages = new Messages(this);
        homeManager = createHomeManager();
        if (homeManager == null) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        tpaManager = new TpaManager();
        TeleportService teleportService = new TeleportService(this, messages);

        TpaCommand tpaCommand = new TpaCommand(this, messages, tpaManager, teleportService);
        register("tpa", tpaCommand);
        register("tpaccept", tpaCommand);
        register("tpdeny", tpaCommand);
        register("tpcancel", tpaCommand);

        HomeCommands homeCommands = new HomeCommands(this, messages, homeManager, teleportService);
        register("sethome", homeCommands);
        register("home", homeCommands);
        register("delhome", homeCommands);
        register("homes", homeCommands);

        register("rtp", new RtpCommand(this, messages, teleportService));
        register("litesmp", new AdminCommand(this, messages));

        getServer().getPluginManager().registerEvents(
                new PlayerListener(this, tpaManager, teleportService, homeManager, sharedStorage), this);

        // Clean out requests nobody answered, every 30 seconds.
        getServer().getGlobalRegionScheduler().runAtFixedRate(this,
                scheduled -> tpaManager.purgeExpired(Math.max(1, getConfig().getInt("tpa.timeout-seconds", 30)) * 1000L),
                600L, 600L);
    }

    @Override
    public void onDisable() {
        if (homeManager != null) {
            homeManager.close();
        }
    }

    /** Re-reads config.yml and messages.yml. Storage settings need a server restart. */
    public void reloadAll() {
        reloadConfig();
        messages.reload();
    }

    /**
     * Opens the database chosen in config.yml. If MySQL cannot be reached the plugin falls back to a
     * local SQLite file and says so loudly; if even SQLite fails the plugin disables itself.
     */
    private HomeManager createHomeManager() {
        FileConfiguration config = getConfig();
        String type = config.getString("storage.type", "sqlite").toLowerCase(Locale.ROOT);

        if (type.equals("mysql")) {
            HomeStorage mysql = HomeStorage.mysql(
                    config.getString("storage.mysql.host", "localhost"),
                    config.getInt("storage.mysql.port", 3306),
                    config.getString("storage.mysql.database", "litesmp"),
                    config.getString("storage.mysql.username", "root"),
                    config.getString("storage.mysql.password", ""),
                    config.getBoolean("storage.mysql.use-ssl", false),
                    getLogger());
            HomeManager manager = open(mysql);
            if (manager != null) {
                sharedStorage = true;
                return manager;
            }
            getLogger().warning("MySQL is not usable - using the local SQLite file instead. "
                    + "Homes saved now will NOT be in your MySQL database.");
        } else if (!type.equals("sqlite")) {
            getLogger().warning("Unknown storage.type '" + type + "' - using sqlite.");
        }

        HomeManager manager = open(HomeStorage.sqlite(new File(getDataFolder(), "homes.db"), getLogger()));
        if (manager == null) {
            getLogger().severe("No database could be opened. LiteSMP is disabled.");
        }
        return manager;
    }

    private HomeManager open(HomeStorage storage) {
        try {
            storage.init();
            HomeManager manager = new HomeManager(this, storage);
            manager.load();
            getLogger().info("Using " + storage.typeName() + " storage.");
            return manager;
        } catch (SQLException e) {
            getLogger().severe("Could not open " + storage.typeName() + " storage: " + e.getMessage());
            storage.close();
            return null;
        }
    }

    private void register(String name, CommandExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Command /" + name + " is missing from plugin.yml");
            return;
        }
        command.setExecutor(executor);
        if (executor instanceof TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }
}
