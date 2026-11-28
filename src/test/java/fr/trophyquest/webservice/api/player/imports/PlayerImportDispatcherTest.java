package fr.trophyquest.webservice.api.player.imports;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.lambda.LambdaClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class PlayerImportDispatcherTest {

    @TempDir
    Path directory;

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(LambdaPlayerImportDispatcher.class, LocalPlayerImportDispatcher.class)
            .withBean(DataSourceProperties.class)
            .withBean(PlayerImportRepository.class, () -> mock(PlayerImportRepository.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withPropertyValues("app.player-import.function-name=trophyquest-psn-fetcher:prod");

    @Test
    void should_use_only_the_local_dispatcher_even_when_prod_is_also_active() {
        // Deliberately omit LambdaClient so creating the AWS dispatcher would fail startup.
        context.withPropertyValues("spring.profiles.active=local,prod", "PSN_FETCHER_DIR=")
                .run(application -> {
                    assertThat(application).hasSingleBean(PlayerImportDispatcher.class)
                            .doesNotHaveBean(LambdaPlayerImportDispatcher.class);
                    assertThat(application.getBean(PlayerImportDispatcher.class).isAvailable()).isFalse();
                });
    }

    @Test
    void should_require_the_production_profile_for_aws_dispatch() {
        context.run(application -> assertThat(application).doesNotHaveBean(PlayerImportDispatcher.class));

        context.withPropertyValues("spring.profiles.active=prod")
                .withBean(LambdaClient.class, () -> mock(LambdaClient.class))
                .run(application -> assertThat(application).hasSingleBean(LambdaPlayerImportDispatcher.class));
    }

    @Test
    void should_pass_the_request_id_and_backend_database_to_the_local_runner() throws Exception {
        Files.createDirectory(directory.resolve("src"));
        Files.createFile(directory.resolve("src/fetcher.ts"));
        var dataSource = new DataSourceProperties();
        dataSource.setUrl("jdbc:postgresql://127.0.0.1:5433/trophyquest_local");
        dataSource.setUsername("test_user");
        dataSource.setPassword("test_password");

        var dispatcher = new LocalPlayerImportDispatcher(directory.toString(), dataSource, mock(PlayerImportRepository.class));
        var requestId = UUID.randomUUID();
        assertThat(dispatcher.isAvailable()).isTrue();
        var process = dispatcher.newProcess(requestId);
        assertThat(process.command()).containsExactly("node", "--import", "tsx", "src/fetcher.ts",
                "--request-id", requestId.toString());
        assertThat(process.directory().toPath()).isEqualTo(directory);
        assertThat(process.environment()).containsEntry("PG_HOST", "127.0.0.1")
                .containsEntry("PG_PORT", "5433")
                .containsEntry("PG_DATABASE", "trophyquest_local")
                .containsEntry("PG_USER", "test_user")
                .containsEntry("PG_PASSWORD", "test_password")
                .doesNotContainKey("LAMBDA_TASK_ROOT");
    }
}
