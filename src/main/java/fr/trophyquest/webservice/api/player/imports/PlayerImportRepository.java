package fr.trophyquest.webservice.api.player.imports;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
class PlayerImportRepository {

    private final JdbcTemplate jdbc;

    PlayerImportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public PendingImport findOrCreate(String onlineId, String subject) {
        String normalized = onlineId.toLowerCase(Locale.ROOT);
        jdbc.update("""
                UPDATE app.player_import SET status = 'FAILED'
                WHERE normalized_online_id = ? AND status = 'PENDING' AND expires_at <= now()
                """, normalized);

        UUID candidate = UUID.randomUUID();
        UUID id = jdbc.queryForObject("""
                INSERT INTO app.player_import (id, online_id, normalized_online_id)
                VALUES (?, ?, ?)
                ON CONFLICT (normalized_online_id) WHERE status = 'PENDING'
                DO UPDATE SET normalized_online_id = EXCLUDED.normalized_online_id
                RETURNING id
                """, UUID.class, candidate, onlineId, normalized);
        jdbc.update("""
                INSERT INTO app.player_import_requester (import_id, requester_subject)
                VALUES (?, ?) ON CONFLICT DO NOTHING
                """, id, subject);
        return new PendingImport(id, candidate.equals(id));
    }

    Optional<PlayerImportResponse> findForRequester(UUID id, String subject) {
        return jdbc.query("""
                SELECT i.id, i.player_id,
                       CASE WHEN i.status = 'PENDING' AND i.expires_at <= now() THEN 'FAILED'
                            ELSE i.status END AS status
                FROM app.player_import i
                JOIN app.player_import_requester r ON r.import_id = i.id
                WHERE i.id = ? AND r.requester_subject = ?
                """, (rs, row) -> new PlayerImportResponse(
                rs.getObject("id", UUID.class),
                PlayerImportResponse.Status.valueOf(rs.getString("status")),
                rs.getObject("player_id", UUID.class)), id, subject).stream().findFirst();
    }

    void markFailed(UUID id, boolean beforeStartOnly) {
        jdbc.update("""
                UPDATE app.player_import SET status = 'FAILED'
                WHERE id = ? AND status = 'PENDING' AND (NOT ? OR attempts = 0)
                """, id, beforeStartOnly);
    }

    record PendingImport(UUID id, boolean created) {
    }
}
