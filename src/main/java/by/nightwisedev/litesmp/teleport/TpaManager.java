package by.nightwisedev.litesmp.teleport;

import by.nightwisedev.litesmp.config.SettingsLines;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TpaManager {

    private final Map<UUID,TpaRequest> requestMap;
    private final JavaPlugin plugin;

    private FileConfiguration config;

    public TpaManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.requestMap = new ConcurrentHashMap<>();

        config = plugin.getConfig();
    }

    public void send(UUID sender,UUID received) {
        TpaRequest tpaRequest = new TpaRequest(sender,System.currentTimeMillis());

        requestMap.put(received,tpaRequest);
    }
    public AcceptResult accept(UUID uuid) {
        int expiredTime = config.getInt(SettingsLines.TELEPORT_EXPIRED_TIME);

        if(expiredTime <= 0) {
            expiredTime = 30;
        }

        long timeoutMillis = expiredTime * 1000L;

        TpaRequest tpaRequest = requestMap.remove(uuid);

        long now = System.currentTimeMillis();

        if(tpaRequest == null) {
            return AcceptResult.NO_REQUEST;
        }

        if(!tpaRequest.isExpired(now, timeoutMillis)) {
            Player senderPlayer = Bukkit.getPlayer(tpaRequest.sender());
            Player receivedPlayer = Bukkit.getPlayer(uuid);

            if(senderPlayer == null) {
                return AcceptResult.SENDER_OFFLINE;
            }
            if (receivedPlayer == null) {
                return AcceptResult.NO_REQUEST;
            }
            senderPlayer.teleport(receivedPlayer.getLocation());

            return AcceptResult.ACCEPT;
        }
        return AcceptResult.EXPIRED;
    }
    public DeclineResult decline(UUID uuid) {
        TpaRequest tpaRequest = requestMap.remove(uuid);
        if(tpaRequest == null) {
            return DeclineResult.NO_REQUEST;
        }

        Player senderPlayer = Bukkit.getPlayer(tpaRequest.sender());
        Player receivedPlayer = Bukkit.getPlayer(uuid);

        if(senderPlayer == null) {
            return DeclineResult.SENDER_OFFLINE;
        }
        if(receivedPlayer == null) {
            return DeclineResult.NO_REQUEST;
        }
        return DeclineResult.DECLINE;
    }
}
