package by.nightwisedev.litesmp.command;

import by.nightwisedev.litesmp.teleport.TeleportService;
import by.nightwisedev.litesmp.utils.Messages;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * /rtp - teleports the player to a random safe place in the current world.
 * <p>
 * Chunks are loaded asynchronously (no server freeze), a spot is only accepted when the ground is
 * solid and harmless, there is room to stand, and the biome is not blocked (oceans by default).
 */
public final class RtpCommand implements CommandExecutor {

    /** Ground the player must never be dropped onto. */
    private static final Set<Material> UNSAFE_GROUND = Set.of(
            Material.LAVA, Material.WATER, Material.MAGMA_BLOCK, Material.CACTUS, Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE, Material.FIRE, Material.SOUL_FIRE, Material.POWDER_SNOW,
            Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE, Material.POINTED_DRIPSTONE,
            Material.COBWEB, Material.TNT, Material.BEDROCK
    );

    /** Blocks that must not be at feet or head height. */
    private static final Set<Material> UNSAFE_AIR_SPACE = Set.of(
            Material.LAVA, Material.WATER, Material.FIRE, Material.SOUL_FIRE, Material.COBWEB,
            Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW, Material.WITHER_ROSE, Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE
    );

    private final JavaPlugin plugin;
    private final Messages messages;
    private final TeleportService teleportService;
    private final Set<UUID> searching = ConcurrentHashMap.newKeySet();

    public RtpCommand(JavaPlugin plugin, Messages messages, TeleportService teleportService) {
        this.plugin = plugin;
        this.messages = messages;
        this.teleportService = teleportService;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "players-only");
            return true;
        }

        // /rtp may be typed in the worlds listed in enabled-worlds (for example a spawn/hub world).
        List<String> enabledWorlds = plugin.getConfig().getStringList("rtp.enabled-worlds");
        if (!enabledWorlds.contains(player.getWorld().getName())) {
            messages.send(player, "rtp-disabled-world");
            return true;
        }
        // Where the player lands: the world they stand in, or the fixed target-world.
        String targetName = plugin.getConfig().getString("rtp.target-world", "current");
        World world = player.getWorld();
        if (targetName != null && !targetName.isBlank() && !targetName.equalsIgnoreCase("current")) {
            World target = Bukkit.getWorld(targetName);
            if (target == null) {
                plugin.getLogger().warning("rtp.target-world '" + targetName + "' does not exist (use the world folder name).");
                messages.send(player, "rtp-failed");
                return true;
            }
            world = target;
        }
        if (searching.contains(player.getUniqueId())) {
            messages.send(player, "rtp-already-searching");
            return true;
        }
        long cooldown = teleportService.cooldownRemaining(player, "rtp");
        if (cooldown > 0) {
            messages.send(player, "cooldown", "seconds", String.valueOf(cooldown));
            return true;
        }
        if (teleportService.isWarmingUp(player)) {
            messages.send(player, "teleport-already-pending");
            return true;
        }

        searching.add(player.getUniqueId());
        messages.send(player, "rtp-searching");
        // Remember where the player looks now; the search itself runs on other threads.
        float yaw = player.getLocation().getYaw();
        float pitch = player.getLocation().getPitch();
        tryRandomSpot(player, world, 0, yaw, pitch);
        return true;
    }

    /**
     * One search attempt: pick a spot, load its chunk without blocking, test it on the thread that
     * owns that chunk (required on Folia), retry on failure.
     */
    private void tryRandomSpot(Player player, World world, int attempt, float yaw, float pitch) {
        FileConfiguration config = plugin.getConfig();
        int maxAttempts = Math.max(1, config.getInt("rtp.max-attempts", 12));

        if (!player.isOnline()) {
            searching.remove(player.getUniqueId());
            return;
        }
        if (attempt >= maxAttempts) {
            searching.remove(player.getUniqueId());
            runFor(player, () -> messages.send(player, "rtp-failed"));
            return;
        }

        int[] xz = randomColumn(world);
        int chunkX = xz[0] >> 4;
        int chunkZ = xz[1] >> 4;
        world.getChunkAtAsync(chunkX, chunkZ).whenComplete((chunk, error) -> {
            if (error != null) {
                tryRandomSpot(player, world, attempt + 1, yaw, pitch);
                return;
            }
            Bukkit.getRegionScheduler().run(plugin, world, chunkX, chunkZ, scheduled -> {
                Location safe = findSafeSpot(world, xz[0], xz[1]);
                if (safe == null) {
                    tryRandomSpot(player, world, attempt + 1, yaw, pitch);
                    return;
                }
                searching.remove(player.getUniqueId());
                safe.setYaw(yaw);
                safe.setPitch(pitch);
                // Back to the player's own thread before touching the player.
                runFor(player, () -> teleportService.teleport(player,
                        () -> TeleportService.fixed(safe), "rtp", "rtp-teleported"));
            });
        });
    }

    private void runFor(Player player, Runnable action) {
        player.getScheduler().run(plugin, scheduled -> action.run(), null);
    }

    /** A random X/Z in a ring between min-radius and max-radius around the configured centre. */
    private int[] randomColumn(World world) {
        FileConfiguration config = plugin.getConfig();
        double min = Math.max(0, config.getInt("rtp.min-radius", 250));
        double max = Math.max(min + 1, config.getInt("rtp.max-radius", 5000));

        double centerX;
        double centerZ;
        String center = config.getString("rtp.center", "spawn").trim().toLowerCase(Locale.ROOT);
        if (center.equals("border")) {
            centerX = world.getWorldBorder().getCenter().getX();
            centerZ = world.getWorldBorder().getCenter().getZ();
        } else if (center.contains(",")) {
            String[] parts = center.split(",");
            try {
                centerX = Double.parseDouble(parts[0].trim());
                centerZ = Double.parseDouble(parts[1].trim());
            } catch (NumberFormatException e) {
                centerX = world.getSpawnLocation().getX();
                centerZ = world.getSpawnLocation().getZ();
            }
        } else {
            centerX = world.getSpawnLocation().getX();
            centerZ = world.getSpawnLocation().getZ();
        }

        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(0, Math.PI * 2);
        // sqrt keeps spots evenly spread over the ring instead of bunched near the inner edge
        double distance = Math.sqrt(random.nextDouble(min * min, max * max));
        return new int[]{(int) Math.floor(centerX + Math.cos(angle) * distance),
                (int) Math.floor(centerZ + Math.sin(angle) * distance)};
    }

    /** Returns a standing position above the surface of this column, or null if it is not safe. */
    private Location findSafeSpot(World world, int x, int z) {
        WorldBorder border = world.getWorldBorder();
        int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (y <= world.getMinHeight() || y + 2 >= world.getMaxHeight()) {
            return null;
        }

        Block ground = world.getBlockAt(x, y, z);
        Block feet = ground.getRelative(0, 1, 0);
        Block head = ground.getRelative(0, 2, 0);

        if (!ground.getType().isSolid() || UNSAFE_GROUND.contains(ground.getType())) {
            return null;
        }
        if (!isFreeSpace(feet) || !isFreeSpace(head)) {
            return null;
        }
        if (isBlockedBiome(ground)) {
            return null;
        }

        Location spot = new Location(world, x + 0.5, y + 1, z + 0.5);
        if (!border.isInside(spot)) {
            return null;
        }
        return spot;
    }

    private static boolean isFreeSpace(Block block) {
        Material type = block.getType();
        return block.isPassable() && !block.isLiquid() && !UNSAFE_AIR_SPACE.contains(type);
    }

    private boolean isBlockedBiome(Block block) {
        String biome = block.getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
        for (String blocked : plugin.getConfig().getStringList("rtp.blocked-biomes")) {
            if (biome.contains(blocked.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
