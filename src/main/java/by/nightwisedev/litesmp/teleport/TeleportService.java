package by.nightwisedev.litesmp.teleport;

import by.nightwisedev.litesmp.utils.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The single place where players actually get teleported.
 * Handles the warm-up countdown, cancelling on movement or damage, and per-feature cooldowns,
 * so /tpa, /home and /rtp all behave the same.
 */
public final class TeleportService {

    private static final String BYPASS_COOLDOWN = "litesmp.bypass.cooldown";
    private static final String BYPASS_WARMUP = "litesmp.bypass.warmup";

    private final JavaPlugin plugin;
    private final Messages messages;
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, BukkitTask> warmups = new HashMap<>();

    public TeleportService(JavaPlugin plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    /** Seconds left on the cooldown of this feature ("tpa", "home", "rtp"), 0 when free. */
    public long cooldownRemaining(Player player, String kind) {
        if (player.hasPermission(BYPASS_COOLDOWN)) {
            return 0;
        }
        Map<String, Long> own = cooldowns.get(player.getUniqueId());
        if (own == null) {
            return 0;
        }
        Long until = own.get(kind);
        if (until == null) {
            return 0;
        }
        long left = until - System.currentTimeMillis();
        if (left <= 0) {
            own.remove(kind);
            return 0;
        }
        return (left + 999) / 1000;
    }

    public boolean isWarmingUp(Player player) {
        return warmups.containsKey(player.getUniqueId());
    }

    /** Stops a pending warm-up. {@code reasonKey} is a message key shown to the player, or null for silence. */
    public void cancelWarmup(Player player, String reasonKey) {
        BukkitTask task = warmups.remove(player.getUniqueId());
        if (task == null) {
            return;
        }
        task.cancel();
        if (reasonKey != null && player.isOnline()) {
            messages.send(player, reasonKey);
        }
    }

    /**
     * Starts a teleport for {@code player}.
     *
     * @param destination evaluated at the moment of teleporting; return null to abort (e.g. target left)
     * @param kind        cooldown group: "tpa", "home" or "rtp"
     * @param successKey  message key sent after arriving
     * @return false when the teleport was refused right away (cooldown, already waiting)
     */
    public boolean teleport(Player player, Supplier<Location> destination, String kind,
                            String successKey, String... placeholders) {
        UUID id = player.getUniqueId();
        if (warmups.containsKey(id)) {
            messages.send(player, "teleport-already-pending");
            return false;
        }

        long left = cooldownRemaining(player, kind);
        if (left > 0) {
            messages.send(player, "cooldown", "seconds", String.valueOf(left));
            return false;
        }

        FileConfiguration config = plugin.getConfig();
        int warmupSeconds = player.hasPermission(BYPASS_WARMUP) ? 0 : config.getInt("teleport.warmup-seconds", 3);
        if (warmupSeconds <= 0) {
            execute(player, destination, kind, successKey, placeholders);
            return true;
        }

        boolean cancelOnMove = config.getBoolean("teleport.cancel-on-move", true);
        Location origin = player.getLocation();
        int[] ticksPassed = {0};

        messages.send(player, "warmup-started", "seconds", String.valueOf(warmupSeconds));
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) {
                cancelWarmup(player, null);
                return;
            }
            if (cancelOnMove && movedBlock(origin, player.getLocation())) {
                cancelWarmup(player, "warmup-cancelled-move");
                return;
            }
            ticksPassed[0] += 5;
            if (ticksPassed[0] >= warmupSeconds * 20) {
                cancelWarmup(player, null);
                execute(player, destination, kind, successKey, placeholders);
            }
        }, 5L, 5L);
        warmups.put(id, task);
        return true;
    }

    /** Drops all state of a player who left the server. */
    public void forget(UUID playerId) {
        BukkitTask task = warmups.remove(playerId);
        if (task != null) {
            task.cancel();
        }
        cooldowns.remove(playerId);
    }

    private void execute(Player player, Supplier<Location> destination, String kind,
                         String successKey, String[] placeholders) {
        Location target = destination.get();
        if (target == null || target.getWorld() == null || !player.isOnline()) {
            messages.send(player, "teleport-failed");
            return;
        }
        player.teleportAsync(target, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (Boolean.TRUE.equals(success)) {
                        startCooldown(player, kind);
                        messages.send(player, successKey, placeholders);
                    } else {
                        messages.send(player, "teleport-failed");
                    }
                }));
    }

    private void startCooldown(Player player, String kind) {
        int seconds = plugin.getConfig().getInt("cooldowns." + kind, 0);
        if (seconds <= 0) {
            return;
        }
        cooldowns.computeIfAbsent(player.getUniqueId(), key -> new HashMap<>())
                .put(kind, System.currentTimeMillis() + seconds * 1000L);
    }

    private static boolean movedBlock(Location from, Location to) {
        return from.getWorld() != to.getWorld()
                || from.getBlockX() != to.getBlockX()
                || from.getBlockZ() != to.getBlockZ();
    }
}
