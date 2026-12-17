package by.nightwisedev.litesmp.command;

import by.nightwisedev.litesmp.teleport.AcceptResponse;
import by.nightwisedev.litesmp.teleport.DeclineResponse;
import by.nightwisedev.litesmp.teleport.TeleportService;
import by.nightwisedev.litesmp.teleport.TpaManager;
import by.nightwisedev.litesmp.utils.Messages;
import by.nightwisedev.litesmp.utils.MessagesUtils;
import by.nightwisedev.litesmp.utils.PlayerUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /tpa, /tpaccept, /tpdeny and /tpcancel. */
public final class TpaCommand implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final Messages messages;
    private final TpaManager tpaManager;
    private final TeleportService teleportService;

    public TpaCommand(JavaPlugin plugin, Messages messages, TpaManager tpaManager, TeleportService teleportService) {
        this.plugin = plugin;
        this.messages = messages;
        this.tpaManager = tpaManager;
        this.teleportService = teleportService;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "players-only");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "tpa" -> request(player, args);
            case "tpaccept" -> accept(player);
            case "tpdeny" -> deny(player);
            case "tpcancel" -> cancel(player);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String @NotNull [] args) {
        if (sender instanceof Player player && command.getName().equalsIgnoreCase("tpa") && args.length == 1) {
            return PlayerUtils.visibleNames(player, args[0]);
        }
        return List.of();
    }

    private void request(Player player, String[] args) {
        if (args.length == 0) {
            messages.send(player, "tpa-usage");
            return;
        }
        Player target = PlayerUtils.findVisible(player, args[0]);
        if (target == null) {
            messages.send(player, "player-not-found", "player", MessagesUtils.sanitize(args[0]));
            return;
        }
        if (target.equals(player)) {
            messages.send(player, "tpa-self");
            return;
        }

        long cooldown = teleportService.cooldownRemaining(player, "tpa");
        if (cooldown > 0) {
            messages.send(player, "cooldown", "seconds", String.valueOf(cooldown));
            return;
        }

        if (tpaManager.send(player.getUniqueId(), target.getUniqueId(), timeoutMillis()) == TpaManager.SendResult.ALREADY_PENDING) {
            messages.send(player, "tpa-already-sent", "player", target.getName());
            return;
        }

        String seconds = String.valueOf(timeoutMillis() / 1000);
        messages.send(player, "tpa-sent", "player", target.getName(), "seconds", seconds);
        messages.send(target, "tpa-received", "player", player.getName(), "seconds", seconds);
    }

    private void accept(Player target) {
        AcceptResponse response = tpaManager.accept(target.getUniqueId(), timeoutMillis());
        switch (response.result()) {
            case NO_REQUEST -> messages.send(target, "tpa-no-request");
            case EXPIRED -> messages.send(target, "tpa-expired");
            case ACCEPTED -> {
                Player requester = Bukkit.getPlayer(response.sender());
                if (requester == null) {
                    messages.send(target, "tpa-sender-offline", "player", nameOf(response.sender()));
                    return;
                }
                messages.send(target, "tpa-accepted-target", "player", requester.getName());
                messages.send(requester, "tpa-accepted-sender", "player", target.getName());
                // The requester travels to the target, to wherever the target is when the warm-up ends.
                // Start it on the requester's own thread (matters on Folia).
                String targetName = target.getName();
                requester.getScheduler().run(plugin, scheduled -> teleportService.teleport(requester,
                        () -> teleportService.locationOf(target), "tpa", "tpa-teleported", "player", targetName), null);
            }
        }
    }

    private void deny(Player target) {
        DeclineResponse response = tpaManager.decline(target.getUniqueId());
        switch (response.result()) {
            case NO_REQUEST -> messages.send(target, "tpa-no-request");
            case DECLINED -> {
                // The target always sees a normal "declined" message, even if the sender has left.
                Player requester = Bukkit.getPlayer(response.sender());
                messages.send(target, "tpa-denied-target", "player", requester != null ? requester.getName() : nameOf(response.sender()));
                messages.send(requester, "tpa-denied-sender", "player", target.getName());
            }
        }
    }

    private void cancel(Player player) {
        UUID targetId = tpaManager.cancel(player.getUniqueId());
        if (targetId == null) {
            messages.send(player, "tpa-cancel-none");
            return;
        }
        messages.send(player, "tpa-cancelled", "player", nameOf(targetId));
    }

    private long timeoutMillis() {
        return Math.max(1, plugin.getConfig().getInt("tpa.timeout-seconds", 30)) * 1000L;
    }

    private static String nameOf(UUID id) {
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name != null ? name : "Unknown";
    }
}
