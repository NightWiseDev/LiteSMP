package by.nightwisedev.litesmp.home;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** A saved home position. The world is stored by name so a missing world never corrupts the data file. */
public record Home(String world, double x, double y, double z, float yaw, float pitch) {

    public static Home of(Location location) {
        return new Home(location.getWorld().getName(), location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    /** Returns the location, or null when the world is not loaded any more. */
    public Location toLocation() {
        World bukkitWorld = Bukkit.getWorld(world);
        if (bukkitWorld == null) {
            return null;
        }
        return new Location(bukkitWorld, x, y, z, yaw, pitch);
    }
}
