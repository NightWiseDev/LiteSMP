package by.nightwisedev.litesmp.teleport;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps pending teleport requests. Pure data: no Bukkit, no messages, no config,
 * so the rules (one request per target, expiry) are easy to reason about.
 * <p>
 * Key = the player who RECEIVED the request, value = who sent it and when.
 */
public final class TpaManager {

    public enum SendResult {
        SENT,
        ALREADY_PENDING
    }

    private final Map<UUID, TpaRequest> requests = new ConcurrentHashMap<>();

    /** A new request to the same target replaces an older one from somebody else. */
    public SendResult send(UUID sender, UUID target, long timeoutMillis) {
        long now = System.currentTimeMillis();
        TpaRequest existing = requests.get(target);
        if (existing != null && existing.sender().equals(sender) && !existing.isExpired(now, timeoutMillis)) {
            return SendResult.ALREADY_PENDING;
        }
        requests.put(target, new TpaRequest(sender, now));
        return SendResult.SENT;
    }

    /** Takes the request addressed to {@code target}; it can only be used once. */
    public AcceptResponse accept(UUID target, long timeoutMillis) {
        TpaRequest request = requests.remove(target);
        if (request == null) {
            return new AcceptResponse(AcceptResult.NO_REQUEST, null);
        }
        if (request.isExpired(System.currentTimeMillis(), timeoutMillis)) {
            return new AcceptResponse(AcceptResult.EXPIRED, request.sender());
        }
        return new AcceptResponse(AcceptResult.ACCEPTED, request.sender());
    }

    public DeclineResponse decline(UUID target) {
        TpaRequest request = requests.remove(target);
        if (request == null) {
            return new DeclineResponse(DeclineResult.NO_REQUEST, null);
        }
        return new DeclineResponse(DeclineResult.DECLINED, request.sender());
    }

    /** Cancels the request this player sent. Returns the target it was addressed to, or null. */
    public UUID cancel(UUID sender) {
        for (Map.Entry<UUID, TpaRequest> entry : requests.entrySet()) {
            if (entry.getValue().sender().equals(sender)) {
                requests.remove(entry.getKey());
                return entry.getKey();
            }
        }
        return null;
    }

    /** Forgets everything that involves this player (called when they leave). */
    public void forget(UUID player) {
        requests.remove(player);
        requests.values().removeIf(request -> request.sender().equals(player));
    }

    public void purgeExpired(long timeoutMillis) {
        long now = System.currentTimeMillis();
        requests.values().removeIf(request -> request.isExpired(now, timeoutMillis));
    }
}
