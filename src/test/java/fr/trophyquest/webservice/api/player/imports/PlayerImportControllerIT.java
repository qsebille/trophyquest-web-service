package fr.trophyquest.webservice.api.player.imports;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.trophyquest.webservice.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlayerImportControllerIT extends IntegrationTestBase {

    private static final String ENDPOINT = "/api/player/imports";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @MockitoBean
    PlayerImportDispatcher dispatcher;

    @BeforeEach
    void configure_tokens_and_fetcher() {
        when(jwtDecoder.decode(any())).thenAnswer(invocation -> {
            String token = invocation.getArgument(0);
            return Jwt.withTokenValue(token).header("alg", "RS256").subject(token).build();
        });
        when(dispatcher.isAvailable()).thenReturn(true);
    }

    @Test
    void should_reject_anonymous_requests_and_invalid_online_ids() throws Exception {
        mvc.perform(post(ENDPOINT).contentType(MediaType.APPLICATION_JSON).content("{\"onlineId\":\"PlayerOne\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(ENDPOINT + "/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(post(ENDPOINT).header(HttpHeaders.AUTHORIZATION, "Bearer alice")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"onlineId\":\"invalid id\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(dispatcher);
    }

    @Test
    void should_share_one_import_between_concurrent_requests_and_allow_retry_after_private_trophies() throws Exception {
        UUID requestId;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> submit("alice", "SharedProfile"));
            var second = executor.submit(() -> submit("bob", "sharedprofile"));
            requestId = first.get();
            assertThat(second.get()).isEqualTo(requestId);
        }
        verify(dispatcher).dispatch(any(UUID.class), any(String.class));

        String statusUrl = ENDPOINT + "/" + requestId;
        mvc.perform(get(statusUrl).header(HttpHeaders.AUTHORIZATION, "Bearer carol"))
                .andExpect(status().isNotFound());
        jdbc.update("UPDATE app.player_import SET status = 'PRIVATE_TROPHIES' WHERE id = ?", requestId);
        mvc.perform(get(statusUrl).header(HttpHeaders.AUTHORIZATION, "Bearer bob"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRIVATE_TROPHIES"));

        assertThat(submit("bob", "SharedProfile")).isNotEqualTo(requestId);
        verify(dispatcher, times(2)).dispatch(any(UUID.class), any(String.class));
    }

    @Test
    void should_return_the_existing_player_without_dispatching_an_import() throws Exception {
        var playerId = UUID.randomUUID();
        jdbc.update("INSERT INTO psn.player (id, pseudo) VALUES (?, ?)", playerId, "ImportTestPlayer");
        try {
            mvc.perform(post(ENDPOINT).header(HttpHeaders.AUTHORIZATION, "Bearer alice")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"onlineId\":\"importtestplayer\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ALREADY_EXISTS"))
                    .andExpect(jsonPath("$.playerId").value(playerId.toString()));
            verifyNoInteractions(dispatcher);
        } finally {
            jdbc.update("DELETE FROM psn.player WHERE id = ?", playerId);
        }
    }

    @Test
    void should_leave_new_players_untouched_when_imports_are_unavailable() throws Exception {
        when(dispatcher.isAvailable()).thenReturn(false);
        mvc.perform(post(ENDPOINT).header(HttpHeaders.AUTHORIZATION, "Bearer alice")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"onlineId\":\"LocalDisabled\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNAVAILABLE"));
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM app.player_import WHERE normalized_online_id = 'localdisabled'", Long.class))
                .isZero();
    }

    private UUID submit(String subject, String onlineId) throws Exception {
        String response = mvc.perform(post(ENDPOINT).header(HttpHeaders.AUTHORIZATION, "Bearer " + subject)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"onlineId\":\"" + onlineId + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(response).get("requestId").asText());
    }
}
