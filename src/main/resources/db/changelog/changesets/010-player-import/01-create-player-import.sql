--liquibase formatted sql

--changeset trophyquest:010-player-import
CREATE TABLE app.player_import
(
    id                   uuid PRIMARY KEY,
    online_id            text        NOT NULL,
    normalized_online_id text        NOT NULL,
    status               text        NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'PROFILE_UNAVAILABLE', 'PRIVATE_TROPHIES', 'FAILED')),
    expires_at           timestamptz NOT NULL DEFAULT (now() + interval '30 minutes'),
    attempts             integer     NOT NULL DEFAULT 0,
    player_id            uuid REFERENCES psn.player (id) ON DELETE CASCADE,
    CHECK ((status = 'SUCCEEDED') = (player_id IS NOT NULL))
);

CREATE UNIQUE INDEX uq_pending_player_import ON app.player_import (normalized_online_id)
    WHERE status = 'PENDING';

CREATE TABLE app.player_import_requester
(
    import_id         uuid NOT NULL REFERENCES app.player_import (id) ON DELETE CASCADE,
    requester_subject text NOT NULL,
    PRIMARY KEY (import_id, requester_subject)
);
