package fr.trophyquest.webservice.api.player.imports;

import java.io.IOException;
import java.util.UUID;

interface PlayerImportDispatcher {
    default boolean isAvailable() {
        return true;
    }

    void dispatch(UUID requestId, String onlineId) throws IOException;
}
