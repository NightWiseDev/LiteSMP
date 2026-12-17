package by.nightwisedev.litesmp.command;

import by.nightwisedev.litesmp.home.Home;
import by.nightwisedev.litesmp.home.HomeManager;
import by.nightwisedev.litesmp.teleport.TeleportService;
import by.nightwisedev.litesmp.utils.Messages;
import by.nightwisedev.litesmp.utils.MessagesUtils;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** /sethome, /home, /delhome and /homes. */
public final class HomeCommands implements CommandExecutor, TabCompleter {

    private static final Pattern VALID_NAME = Pattern.compile("[a-z0-9_-]{1,16}");

    private final JavaPlugin plugin;
    private final Messages messages;
    private final HomeManager homeManager;
    private final TeleportService teleportService;

    public HomeCommands(JavaPlugin plugin, Messages messages, HomeManager homeManager, TeleportService teleportService) {
        this.plugin = plugin;
        this.messages = messages;
        this.homeManager = homeManager;
        this.teleportService = teleportService;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "players-only");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "sethome" -> setHome(player, args);
            case "home" -> home(player, args);
            case "delhome" -> deleteHome(player, args);
            case "homes" -> listHomes(player);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String @NotNull [] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (sender instanceof Player player && args.length == 1 && (name.equals("home") || name.equals("delhome"))) {
            String typed = args[0].toLowerCase(Locale.ROOT);
            return homeManager.homesOf(player.getUniqueId()).keySet().stream()
                    .filter(home -> home.startsWith(typed))
                    .toList();
        }
        return List.of();
    }

    private void setHome(Player player, String[] args) {
        String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : defaultName();
        if (!VALID_NAME.matcher(name).matches()) {
            messages.send(player, "home-invalid-name");
            return;
        }
        if (plugin.getConfig().getStringList("homes.blocked-worlds").contains(player.getWorld().getName())) {
            messages.send(player, "home-blocked-world");
            return;
        }

        Map<String, Home> own = homeManager.homesOf(player.getUniqueId());
        int limit = limitOf(player);
        boolean replacing = own.containsKey(name);
        if (!replacing && own.size() >= limit) {
            messages.send(player, "home-limit", "limit", String.valueOf(limit));
            return;
        }

        homeManager.set(player.getUniqueId(), name, Home.of(player.getLocation()));
        messages.send(player, replacing ? "home-updated" : "home-set", "name", name);
    }

    private void home(Player player, String[] args) {
        Map<String, Home> own = homeManager.homesOf(player.getUniqueId());
        if (own.isEmpty()) {
            messages.send(player, "home-none");
            return;
        }

        String name;
        if (args.length > 0) {
            name = args[0].toLowerCase(Locale.ROOT);
        } else if (own.size() == 1) {
            name = own.keySet().iterator().next();
        } else if (own.containsKey(defaultName())) {
            name = defaultName();
        } else {
            listHomes(player);
            return;
        }

        Home home = own.get(name);
        if (home == null) {
            messages.send(player, "home-not-found", "name", MessagesUtils.sanitize(name));
            return;
        }
        Location location = home.toLocation();
        if (location == null) {
            messages.send(player, "home-world-missing", "name", name);
            return;
        }
        teleportService.teleport(player, () -> TeleportService.fixed(location), "home", "home-teleported", "name", name);
    }

    private void deleteHome(Player player, String[] args) {
        if (args.length == 0) {
            messages.send(player, "delhome-usage");
            return;
        }
        String name = args[0].toLowerCase(Locale.ROOT);
        if (homeManager.remove(player.getUniqueId(), name)) {
            messages.send(player, "home-deleted", "name", name);
        } else {
            messages.send(player, "home-not-found", "name", MessagesUtils.sanitize(name));
        }
    }

    private void listHomes(Player player) {
        Map<String, Home> own = homeManager.homesOf(player.getUniqueId());
        if (own.isEmpty()) {
            messages.send(player, "home-none");
            return;
        }
        int limit = limitOf(player);
        String entries = own.keySet().stream()
                .map(name -> messages.raw("homes-entry", "name", name))
                .collect(Collectors.joining(messages.raw("homes-separator")));
        messages.send(player, "homes-list",
                "count", String.valueOf(own.size()),
                "limit", limit == Integer.MAX_VALUE ? "∞" : String.valueOf(limit),
                "homes", entries);
    }

    private String defaultName() {
        return plugin.getConfig().getString("homes.default-name", "home").toLowerCase(Locale.ROOT);
    }

    /** Highest of: unlimited permission, litesmp.homes.&lt;n&gt; permissions, and the default from config.yml. */
    private int limitOf(Player player) {
        if (player.hasPermission("litesmp.homes.unlimited")) {
            return Integer.MAX_VALUE;
        }
        int limit = plugin.getConfig().getInt("homes.default-limit", 3);
        int highestChecked = plugin.getConfig().getInt("homes.max-permission-check", 100);
        for (int n = highestChecked; n > limit; n--) {
            if (player.hasPermission("litesmp.homes." + n)) {
                return n;
            }
        }
        return limit;
    }
}
