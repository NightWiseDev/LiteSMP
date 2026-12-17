package by.nightwisedev.litesmp.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

public class MessagesUtils {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");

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

    /** "&#ff0000Привет &aмир <gradient:#ff0000:#0000ff>градиент</gradient>" -> Component */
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

    public static void sendPlayer(Player player,String message) {
        player.sendMessage(color(message));
    }
    public static void sendPlayer(UUID uuid, String message) {
        Player player = Bukkit.getPlayer(uuid);
        if(player == null) return;

        player.sendMessage(color(message));
    }
}
