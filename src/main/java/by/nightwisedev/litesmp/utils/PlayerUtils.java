package by.nightwisedev.litesmp.utils;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

public final class PlayerUtils {

    private PlayerUtils() {
    }

    /** Finds an online player by exact name. Players hidden from the viewer (vanish) count as not found. */
    public static Player findVisible(Player viewer, String name) {
        Player target = Bukkit.getPlayerExact(name);
        if (target == null || !viewer.canSee(target)) {
            return null;
        }
        return target;
    }

    /** Names of online players the viewer can see, starting with the typed prefix. The viewer is excluded. */
    public static List<String> visibleNames(Player viewer, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream()
                .filter(p -> !p.equals(viewer) && viewer.canSee(p))
                .map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(lower))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }
}
