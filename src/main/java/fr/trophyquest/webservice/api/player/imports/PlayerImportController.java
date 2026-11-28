package fr.trophyquest.webservice.api.player.imports;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/player/imports")
public class PlayerImportController {

    private final PlayerImportService imports;

    PlayerImportController(PlayerImportService imports) {
        this.imports = imports;
    }

    @PostMapping
    public ResponseEntity<PlayerImportResponse> request(@RequestBody ImportRequest request,
                                                        @AuthenticationPrincipal Jwt token) {
        var result = imports.request(request.onlineId(), token.getSubject());
        var status = result.status() == PlayerImportResponse.Status.PENDING ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(result);
    }

    @GetMapping("/{requestId}")
    public ResponseEntity<PlayerImportResponse> status(@PathVariable("requestId") UUID requestId,
                                                       @AuthenticationPrincipal Jwt token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(imports.find(requestId, token.getSubject()));
    }

    public record ImportRequest(String onlineId) {
    }
}
