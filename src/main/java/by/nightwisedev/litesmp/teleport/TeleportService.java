package by.nightwisedev.litesmp.teleport;

import by.nightwisedev.litesmp.utils.Messages;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The single place where players actually get teleported.
 * Handles the warm-up countdown, cancelling on movement or damage, and per-feature cooldowns,
 * so /tpa, /home and /rtp all behave the same.
 * <p>
 * Works on Paper and on Folia: everything that touches a player runs on that player's own
 * scheduler, and the maps are thread-safe.
 */
public final class TeleportService {

    private static final String BYPASS_COOLDOWN = "litesmp.bypass.cooldown";
    private static final String BYPASS_WARMUP = "litesmp.bypass.warmup";

    private final JavaPlugin plugin;
    private final Messages messages;
    private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, ScheduledTask> warmups = new ConcurrentHashMap<>();

    public TeleportService(JavaPlugin plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    /** A destination that is already known. */
    public static CompletableFuture<Location> fixed(Location location) {
        return CompletableFuture.completedFuture(location);
    }

    /**
     * Reads another player's current location safely. On Folia a player can only be read from
     * the thread that owns them, so the read is scheduled there. Completes with null if the player is gone.
     */
    public CompletableFuture<Location> locationOf(Player target) {
        CompletableFuture<Location> future = new CompletableFuture<>();
        ScheduledTask task = target.getScheduler().run(plugin,
                scheduled -> future.complete(target.getLocation()),
                () -> future.complete(null));
        if (task == null) {
            future.complete(null);
        }
        return future;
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
        ScheduledTask task = warmups.remove(player.getUniqueId());
        if (task == null) {
            return;
        }
        task.cancel();
        if (reasonKey != null && player.isOnline()) {
            messages.send(player, reasonKey);
        }
    }

    /**
     * Starts a teleport for {@code player}. Call it from the thread that owns the player
     * (a command handler or the player's own scheduler).
     *
     * @param destination evaluated when the warm-up ends; complete with null to abort (e.g. target left)
     * @param kind        cooldown group: "tpa", "home" or "rtp"
     * @param successKey  message key sent after arriving
     * @return false when the teleport was refused right away (cooldown, already waiting)
     */
    public boolean teleport(Player player, Supplier<CompletableFuture<Location>> destination, String kind,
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
        ScheduledTask task = player.getScheduler().runAtFixedRate(plugin, scheduled -> {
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
        }, () -> warmups.remove(id), 5L, 5L);

        if (task == null) { // the player was removed right now
            return false;
        }
        warmups.put(id, task);
        return true;
    }

    /** Drops all state of a player who left the server. */
    public void forget(UUID playerId) {
        ScheduledTask task = warmups.remove(playerId);
        if (task != null) {
            task.cancel();
        }
        cooldowns.remove(playerId);
    }

    private void execute(Player player, Supplier<CompletableFuture<Location>> destination, String kind,
                         String successKey, String[] placeholders) {
        destination.get().whenComplete((target, error) -> {
            if (error != null || target == null || target.getWorld() == null) {
                runFor(player, () -> messages.send(player, "teleport-failed"));
                return;
            }
            runFor(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                player.teleportAsync(target, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(success ->
                        runFor(player, () -> {
                            if (Boolean.TRUE.equals(success)) {
                                startCooldown(player, kind);
                                messages.send(player, successKey, placeholders);
                            } else {
                                messages.send(player, "teleport-failed");
                            }
                        }));
            });
        });
    }

    /** Runs code on the thread that owns this player. */
    private void runFor(Player player, Runnable action) {
        player.getScheduler().run(plugin, scheduled -> action.run(), null);
    }

    private void startCooldown(Player player, String kind) {
        int seconds = plugin.getConfig().getInt("cooldowns." + kind, 0);
        if (seconds <= 0) {
            return;
        }
        cooldowns.computeIfAbsent(player.getUniqueId(), key -> new ConcurrentHashMap<>())
                .put(kind, System.currentTimeMillis() + seconds * 1000L);
    }

    private static boolean movedBlock(Location from, Location to) {
        return from.getWorld() != to.getWorld()
                || from.getBlockX() != to.getBlockX()
                || from.getBlockZ() != to.getBlockZ();
    }
}
