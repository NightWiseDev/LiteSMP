package by.nightwisedev.litesmp.teleport;

import java.util.UUID;

public record TpaRequest(
        UUID sender,
        long createdAt
) {
    public boolean isExpired(long now, long timeoutMillis) {
        return now - createdAt > timeoutMillis;
    }
}
