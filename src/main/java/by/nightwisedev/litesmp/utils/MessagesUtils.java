package by.nightwisedev.litesmp.utils;

import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Text helpers: colour formatting and sound playback.
 * <p>
 * Supported formatting in messages.yml: {@code &#rrggbb}, legacy {@code &a}-style codes
 * and every MiniMessage tag (gradient, click, hover, ...).
 */
public final class MessagesUtils {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern UNSAFE_CHARS = Pattern.compile("[^A-Za-z0-9_-]");

    private static final Map<Character, String> LEGACY = Map.ofEntries(
            Map.entry('0', "<black>"), Map.entry('1', "<dark_blue>"),
            Map.entry('2', "<dark_green>"), Map.entry('3', "<dark_aqua>"),
            Map.entry('4', "<dark_red>"), Map.entry('5', "<dark_purple>"),
            Map.entry('6', "<gold>"), Map.entry('7', "<gray>"),
            Map.entry('8', "<dark_gray>"), Map.entry('9', "<blue>"),
            Map.entry('a', "<green>"), Map.entry('b', "<aqua>"),
            Map.entry('c', "<red>"), Map.entry('d', "<light_purple>"),
            Map.entry('e', "<yellow>"), Map.entry('f', "<white>"),
            Map.entry('l', "<bold>"), Map.entry('o', "<italic>"),
            Map.entry('n', "<underlined>"), Map.entry('m', "<strikethrough>"),
            Map.entry('k', "<obfuscated>"), Map.entry('r', "<reset>")
    );

    private MessagesUtils() {
    }

    /** Turns a config string into a chat component. */
    public static Component color(String input) {
        String text = HEX.matcher(input).replaceAll("<#$1>");

        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' && i + 1 < text.length()) {
                String tag = LEGACY.get(Character.toLowerCase(text.charAt(i + 1)));
                if (tag != null) {
                    sb.append(tag);
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return MINI.deserialize(sb.toString());
    }

    /**
     * Makes text typed by a player safe to put into a message: keeps letters, digits,
     * '_' and '-', so nobody can smuggle formatting or click events into a message.
     */
    public static String sanitize(String input) {
        String clean = UNSAFE_CHARS.matcher(input).replaceAll("");
        return clean.length() > 32 ? clean.substring(0, 32) : clean;
    }

    /** Plays a sound by key (for example {@code entity.player.levelup}). "none" or an invalid key is ignored. */
    public static void playSound(Player player, String soundName) {
        if (player == null || soundName == null || soundName.isBlank() || soundName.equalsIgnoreCase("none")) {
            return;
        }
        try {
            player.playSound(Sound.sound(Key.key(soundName.trim().toLowerCase()), Sound.Source.MASTER, 1f, 1f));
        } catch (InvalidKeyException ignored) {
            // A bad sound name in config.yml should never break a command.
        }
    }
}
