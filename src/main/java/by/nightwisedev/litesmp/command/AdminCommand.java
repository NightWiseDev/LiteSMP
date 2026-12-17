package by.nightwisedev.litesmp.command;

import by.nightwisedev.litesmp.LiteSMP;
import by.nightwisedev.litesmp.utils.Messages;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** /litesmp [reload|help] */
public final class AdminCommand implements CommandExecutor, TabCompleter {

    private final LiteSMP plugin;
    private final Messages messages;

    public AdminCommand(LiteSMP plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String @NotNull [] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadAll();
            messages.send(sender, "reloaded");
            return true;
        }
        messages.send(sender, "admin-help", "version", plugin.getPluginMeta().getVersion());
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String @NotNull [] args) {
        if (args.length == 1 && "reload".startsWith(args[0].toLowerCase())) {
            return List.of("reload");
        }
        return List.of();
    }
}
