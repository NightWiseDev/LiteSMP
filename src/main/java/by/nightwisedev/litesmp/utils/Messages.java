package by.nightwisedev.litesmp.utils;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads messages.yml and sends messages to players.
 * <p>
 * Every message key can have a matching sound in config.yml ({@code sounds.<key>}),
 * so one {@link #send} call shows the text and plays the sound.
 * Missing keys fall back to the defaults bundled in the jar.
 */
public final class Messages {

    private final JavaPlugin plugin;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private volatile FileConfiguration messages = new YamlConfiguration();
    private volatile String prefix = "";

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);

        try (InputStream in = plugin.getResource("messages.yml")) {
            if (in != null) {
                loaded.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not read default messages.yml: " + e.getMessage());
        }

        messages = loaded;
        prefix = loaded.getString("prefix", "");
        warned.clear();
    }

    /**
     * Returns the message text with {prefix} and placeholders replaced.
     *
     * @param placeholders pairs of name, value: {@code "player", "Steve", "seconds", "5"}
     */
    public String raw(String key, String... placeholders) {
        List<String> lines = messages.isList(key) ? messages.getStringList(key) : null;
        String text;
        if (lines != null) {
            text = String.join("\n", lines);
        } else {
            text = messages.getString(key);
        }
        if (text == null || text.isEmpty()) {
            if (warned.add(key)) {
                plugin.getLogger().warning("Missing message in messages.yml: " + key);
            }
            return "";
        }
        text = text.replace("{prefix}", prefix);
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            text = text.replace("{" + placeholders[i] + "}", placeholders[i + 1]);
        }
        return text;
    }

    /** Sends the message and plays the sound that belongs to the same key. */
    public void send(CommandSender to, String key, String... placeholders) {
        if (to == null) {
            return;
        }
        String text = raw(key, placeholders);
        if (!text.isEmpty()) {
            to.sendMessage(MessagesUtils.color(text));
        }
        if (to instanceof Player player) {
            MessagesUtils.playSound(player, plugin.getConfig().getString("sounds." + key));
        }
    }

    public void send(UUID playerId, String key, String... placeholders) {
        Player player = playerId == null ? null : plugin.getServer().getPlayer(playerId);
        send(player, key, placeholders);
    }
}
