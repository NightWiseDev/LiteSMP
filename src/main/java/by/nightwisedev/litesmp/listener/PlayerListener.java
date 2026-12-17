package by.nightwisedev.litesmp.listener;

import by.nightwisedev.litesmp.home.HomeManager;
import by.nightwisedev.litesmp.teleport.TeleportService;
import by.nightwisedev.litesmp.teleport.TpaManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class PlayerListener implements Listener {

    private final JavaPlugin plugin;
    private final TpaManager tpaManager;
    private final TeleportService teleportService;
    private final HomeManager homeManager;
    private final boolean sharedStorage;

    public PlayerListener(JavaPlugin plugin, TpaManager tpaManager, TeleportService teleportService,
                          HomeManager homeManager, boolean sharedStorage) {
        this.plugin = plugin;
        this.tpaManager = tpaManager;
        this.teleportService = teleportService;
        this.homeManager = homeManager;
        this.sharedStorage = sharedStorage;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (sharedStorage) {
            // MySQL may be shared between servers: pick up homes set elsewhere.
            homeManager.refresh(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        tpaManager.forget(event.getPlayer().getUniqueId());
        teleportService.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player
                && plugin.getConfig().getBoolean("teleport.cancel-on-damage", true)) {
            teleportService.cancelWarmup(player, "warmup-cancelled-damage");
        }
    }
}
