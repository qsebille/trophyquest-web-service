package fr.trophyquest.webservice.api.player.imports;

import fr.trophyquest.webservice.domain.repository.PlayerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import static fr.trophyquest.webservice.api.player.imports.PlayerImportResponse.Status.ALREADY_EXISTS;
import static fr.trophyquest.webservice.api.player.imports.PlayerImportResponse.Status.PENDING;
import static fr.trophyquest.webservice.api.player.imports.PlayerImportResponse.Status.UNAVAILABLE;

@Service
class PlayerImportService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlayerImportService.class);
    private static final Pattern ONLINE_ID = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{2,15}");

    private final PlayerRepository players;
    private final PlayerImportRepository imports;
    private final Optional<PlayerImportDispatcher> dispatcher;

    PlayerImportService(PlayerRepository players, PlayerImportRepository imports,
                        Optional<PlayerImportDispatcher> dispatcher) {
        this.players = players;
        this.imports = imports;
        this.dispatcher = dispatcher;
    }

    PlayerImportResponse request(String input, String subject) {
        String onlineId = input == null ? "" : input.strip();
        if (!ONLINE_ID.matcher(onlineId).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid PSN Online ID.");
        }

        return players.findFirstByPseudoIgnoreCaseOrderByIdAsc(onlineId)
                .map(player -> new PlayerImportResponse(null, ALREADY_EXISTS, player.getId()))
                .orElseGet(() -> submit(onlineId, subject));
    }

    PlayerImportResponse find(UUID requestId, String subject) {
        return imports.findForRequester(requestId, subject)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private PlayerImportResponse submit(String onlineId, String subject) {
        var availableDispatcher = dispatcher.filter(PlayerImportDispatcher::isAvailable);
        if (availableDispatcher.isEmpty()) {
            return new PlayerImportResponse(null, UNAVAILABLE, null);
        }
        var request = imports.findOrCreate(onlineId, subject);
        if (request.created()) {
            try {
                availableDispatcher.get().dispatch(request.id(), onlineId);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Could not dispatch player import {}", request.id(), exception);
                imports.markFailed(request.id(), true);
                return find(request.id(), subject);
            }
            return new PlayerImportResponse(request.id(), PENDING, null);
        }
        return find(request.id(), subject);
    }
}
