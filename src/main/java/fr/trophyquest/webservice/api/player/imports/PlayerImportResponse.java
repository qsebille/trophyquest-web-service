package fr.trophyquest.webservice.api.player.imports;

import java.util.UUID;

public record PlayerImportResponse(UUID requestId, Status status, UUID playerId) {
    public enum Status {
        PENDING,
        SUCCEEDED,
        ALREADY_EXISTS,
        PROFILE_UNAVAILABLE,
        PRIVATE_TROPHIES,
        UNAVAILABLE,
        FAILED
    }
}
