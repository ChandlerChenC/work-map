package com.workmap.mapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Repository
public class SettingsDao {

    private final JdbcClient jdbc;

    public SettingsDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, String> all() {
        Map<String, String> map = new LinkedHashMap<>();
        jdbc.sql("SELECT setting_key, setting_value FROM system_settings ORDER BY setting_key")
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getString(2)))
                .list().forEach(e -> map.put(e.getKey(), e.getValue()));
        return map;
    }

    public Optional<String> get(String key) {
        return jdbc.sql("SELECT setting_value FROM system_settings WHERE setting_key = :k")
                .param("k", key).query(String.class).optional();
    }

    public void put(String key, String value, String now) {
        jdbc.sql("""
                INSERT INTO system_settings(setting_key, setting_value, updated_at)
                VALUES(:k, :v, :now)
                ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value,
                    updated_at = excluded.updated_at
                """).param("k", key).param("v", value).param("now", now).update();
    }
}