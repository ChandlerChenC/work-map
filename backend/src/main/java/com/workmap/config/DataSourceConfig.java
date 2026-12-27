package com.workmap.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;

@Configuration
public class DataSourceConfig {

    @Bean(destroyMethod = "close")
    public ReloadableDataSource dataSource(AppProperties props) throws Exception {
        prepareDirectories(props);
        ReloadableDataSource ds = new ReloadableDataSource(props.dbPath(), props.dbPoolSize());
        ds.initialize();
        return ds;
    }

    @Bean
    public JdbcClient jdbcClient(DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }

    @Bean
    public MigrationRunner migrationRunner(DataSource dataSource) {
        return new MigrationRunner(dataSource);
    }

    private void prepareDirectories(AppProperties props) throws IOException {
        Files.createDirectories(props.dataPath());
        Files.createDirectories(props.dataPath().resolve("backups"));
        Files.createDirectories(props.logPath());
    }
}