--liquibase formatted sql

--changeset trophyquest:011-game-player-count
CREATE OR REPLACE VIEW app.game AS
SELECT g.id,
       g.name,
       COALESCE(g.aws_cover_url, g.igdb_cover_url)           AS cover_url,
       COALESCE(g.aws_background_url, g.igdb_background_url) AS background_url,
       g.summary,
       g.genres,
       g.themes,
       match_suites.platforms                                AS platforms,
       g.official_website,
       g.wikia_website,
       g.release_date,
       match_suites.suite_count                              AS nb_suites,
       COALESCE(played_suites.count, 0)                      AS nb_players,
       screenshots.url                                       AS screenshot_urls,
       match_suites.platinum_trophy_count                    AS nb_platinum_trophies,
       match_suites.gold_trophy_count                        AS nb_gold_trophies,
       match_suites.silver_trophy_count                      AS nb_silver_trophies,
       match_suites.bronze_trophy_count                      AS nb_bronze_trophies
FROM igdb.game g

         INNER JOIN(SELECT im.matched_game_id                                        AS game_id,
                           COUNT(DISTINCT s.id)                                      AS suite_count,
                           COUNT(DISTINCT t.id) FILTER (WHERE t.color = 'platinum' ) AS platinum_trophy_count,
                           COUNT(DISTINCT t.id) FILTER (WHERE t.color = 'gold' )     AS gold_trophy_count,
                           COUNT(DISTINCT t.id) FILTER (WHERE t.color = 'silver' )   AS silver_trophy_count,
                           COUNT(DISTINCT t.id) FILTER (WHERE t.color = 'bronze' )   AS bronze_trophy_count,
                           COALESCE(
                                           ARRAY_AGG(DISTINCT p.platform ORDER BY p.platform)
                                           FILTER (WHERE p.platform IS NOT NULL),
                                           ARRAY []::text[]
                           )                                                         AS platforms
                    FROM psn.suite s
                             JOIN app.igdb_matching im ON im.suite_id = s.id
                             LEFT JOIN psn.trophy t ON t.suite_id = s.id
                             LEFT JOIN LATERAL UNNEST(s.platforms) AS p(platform) ON TRUE
                    WHERE im.matched_game_id IS NOT NULL
                    GROUP BY im.matched_game_id) match_suites ON match_suites.game_id = g.id

         LEFT JOIN(SELECT im.matched_game_id,
                          COUNT(DISTINCT ps.player_id)
                   FROM psn.played_suite ps
                            LEFT JOIN psn.suite s ON s.id = ps.suite_id
                            LEFT JOIN app.igdb_matching im ON im.suite_id = s.id
                   WHERE im.matched_game_id IS NOT NULL
                   GROUP BY im.matched_game_id) played_suites ON played_suites.matched_game_id = g.id

         LEFT JOIN (SELECT s.game_id,
                           ARRAY_AGG(DISTINCT COALESCE(s.aws_url, s.igdb_url)) AS url
                    FROM igdb.screenshot s
                    GROUP BY s.game_id) screenshots ON screenshots.game_id = g.id
;
