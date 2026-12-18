package io.unigate.repository;

import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** 系统设置键值存储。 */
@Repository
@RequiredArgsConstructor
public class SettingRepository {
    private final JdbcTemplate jdbc;

    public Optional<String> get(String key) {
        return jdbc.query("SELECT setting_value FROM app_settings WHERE setting_key=?",
                rs -> rs.next() ? Optional.ofNullable(rs.getString(1)) : Optional.empty(), key);
    }

    public void set(String key, String value) {
        jdbc.update("INSERT INTO app_settings(setting_key,setting_value,updated_at) VALUES(?,?,CURRENT_TIMESTAMP) "
                + "ON DUPLICATE KEY UPDATE setting_value=VALUES(setting_value), updated_at=CURRENT_TIMESTAMP", key, value);
    }
}
