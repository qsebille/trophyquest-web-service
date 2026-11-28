package fr.trophyquest.webservice.api.player.imports;

import org.postgresql.Driver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;

@Component
@Profile("local")
class LocalPlayerImportDispatcher implements PlayerImportDispatcher {

    private static final Logger LOGGER = LoggerFactory.getLogger(LocalPlayerImportDispatcher.class);

    private final Path directory;
    private final DataSourceProperties dataSource;
    private final PlayerImportRepository imports;

    LocalPlayerImportDispatcher(@Value("${PSN_FETCHER_DIR:}") String directory,
                                DataSourceProperties dataSource, PlayerImportRepository imports) {
        this.directory = directory.isBlank() ? null : Path.of(directory);
        this.dataSource = dataSource;
        this.imports = imports;
    }

    @Override
    public boolean isAvailable() {
        return directory != null && Files.isRegularFile(directory.resolve("src/fetcher.ts"));
    }

    @Override
    public void dispatch(UUID requestId, String onlineId) throws IOException {
        newProcess(requestId).start().onExit().thenAccept(process -> {
            if (process.exitValue() != 0) {
                LOGGER.warn("Local PSN fetcher exited with status {} for import {}", process.exitValue(), requestId);
                imports.markFailed(requestId, false);
            }
        });
    }

    ProcessBuilder newProcess(UUID requestId) throws IOException {
        var database = Driver.parseURL(dataSource.determineUrl(), new Properties());
        if (database == null || database.getProperty("PGHOST").contains(",")) {
            throw new IOException("The local PSN fetcher requires a single PostgreSQL host.");
        }

        var builder = new ProcessBuilder("node", "--import", "tsx", "src/fetcher.ts", "--request-id", requestId.toString())
                .directory(directory.toFile())
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT);
        var environment = builder.environment();
        environment.remove("LAMBDA_TASK_ROOT");
        environment.put("PG_HOST", database.getProperty("PGHOST"));
        environment.put("PG_PORT", database.getProperty("PGPORT"));
        environment.put("PG_DATABASE", database.getProperty("PGDBNAME"));
        environment.put("PG_USER", database.getProperty("user", dataSource.determineUsername()));
        environment.put("PG_PASSWORD",
                Objects.requireNonNullElse(database.getProperty("password", dataSource.determinePassword()), ""));
        String sslMode = database.getProperty("sslmode", "");
        environment.put("PG_SSL", Boolean.toString("true".equals(database.getProperty("ssl"))
                || sslMode.equals("require") || sslMode.startsWith("verify-")));

        return builder;
    }
}
