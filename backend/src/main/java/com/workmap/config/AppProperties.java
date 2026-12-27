package com.workmap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.nio.file.Path;
import java.nio.file.Paths;

@ConfigurationProperties(prefix = "workmap")
public record AppProperties(
        @DefaultValue("./data") String dataDir,
        @DefaultValue("") String logDir,
        @DefaultValue("WORKMAP_SESSION") String sessionCookieName,
        @DefaultValue("false") boolean cookieSecure,
        @DefaultValue("false") boolean trustForwardedHeaders,
        @DefaultValue("1") int dbPoolSize,
        @DefaultValue("168") int defaultSessionHours,
        @DefaultValue Backup backup
) {

    public record Backup(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("0 0 3 * * *") String cron,
            @DefaultValue("14") int autoRetain,
            @DefaultValue("5") int manualRetain
    ) {
    }

    public Path dataPath() {
        return Paths.get(dataDir).toAbsolutePath().normalize();
    }

    public Path dbPath() {
        return dataPath().resolve("workmap.db");
    }

    public Path backupPath() {
        return dataPath().resolve("backups");
    }

    public Path logPath() {
        if (logDir != null && !logDir.isBlank()) {
            return Paths.get(logDir).toAbsolutePath().normalize();
        }
        return dataPath().resolve("logs");
    }
}