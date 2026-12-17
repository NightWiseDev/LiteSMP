package by.nightwisedev.litesmp.home;

import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * Homes of all players. Reads come from memory (fast); every change is also written to the
 * database in the background through {@link HomeStorage}.
 * <p>
 * The maps are thread-safe because on Folia different regions run commands at the same time.
 * Home names are case-insensitive and stored in lower case.
 */
public final class HomeManager {

    private final JavaPlugin plugin;
    private final HomeStorage storage;
    private final Map<UUID, Map<String, Home>> homes = new ConcurrentHashMap<>();

    public HomeManager(JavaPlugin plugin, HomeStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    /** Loads all homes from the database. */
    public void load() throws SQLException {
        homes.clear();
        storage.loadAll().forEach((owner, own) -> homes.put(owner, new ConcurrentSkipListMap<>(own)));
    }

    /** All homes of a player, sorted by name. The returned map is read-only. */
    public Map<String, Home> homesOf(UUID owner) {
        Map<String, Home> own = homes.get(owner);
        return own == null ? Collections.emptyMap() : Collections.unmodifiableMap(own);
    }

    public void set(UUID owner, String name, Home home) {
        homes.computeIfAbsent(owner, key -> new ConcurrentSkipListMap<>()).put(name, home);
        storage.save(owner, name, home);
    }

    public boolean remove(UUID owner, String name) {
        Map<String, Home> own = homes.get(owner);
        if (own == null || own.remove(name) == null) {
            return false;
        }
        homes.computeIfPresent(owner, (key, value) -> value.isEmpty() ? null : value);
        storage.delete(owner, name);
        return true;
    }

    /**
     * Re-reads one player's homes from the database. Only needed when the database is shared
     * between several servers (MySQL), so changes made on another server show up here.
     */
    public void refresh(UUID owner) {
        storage.loadPlayer(owner).thenAccept(fresh -> {
            if (fresh.isEmpty()) {
                homes.remove(owner);
            } else {
                homes.put(owner, new ConcurrentSkipListMap<>(fresh));
            }
        }).exceptionally(error -> {
            plugin.getLogger().warning("Could not refresh homes: " + error.getMessage());
            return null;
        });
    }

    public void close() {
        storage.close();
    }
}
