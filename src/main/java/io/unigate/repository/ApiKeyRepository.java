package io.unigate.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import io.unigate.model.entity.ApiKey;
import lombok.RequiredArgsConstructor;

/** 数据面密钥持久化。 */
@Repository
@RequiredArgsConstructor
public class ApiKeyRepository {
    private final JdbcTemplate jdbc;

    private static final RowMapper<ApiKey> MAPPER = (rs, n) -> {
        ApiKey k = new ApiKey();
        k.setId(rs.getString("id"));
        k.setName(rs.getString("name"));
        k.setToken(rs.getString("token"));
        k.setQuota(rs.getLong("quota"));
        k.setUsed(rs.getLong("used"));
        k.setEnabled(rs.getBoolean("enabled"));
        k.setCreatedAt(rs.getTimestamp("created_at") == null ? null : rs.getTimestamp("created_at").toLocalDateTime());
        return k;
    };

    public Optional<ApiKey> findByToken(String token) {
        return jdbc.query("SELECT * FROM api_keys WHERE token=?", MAPPER, token).stream().findFirst();
    }

    public List<ApiKey> findAll() {
        return jdbc.query("SELECT * FROM api_keys ORDER BY created_at DESC", MAPPER);
    }

    public void save(ApiKey k) {
        jdbc.update("INSERT INTO api_keys(id,name,token,quota,used,enabled) VALUES(?,?,?,?,?,?)",
                k.getId(), k.getName(), k.getToken(), k.getQuota(), k.getUsed(), k.isEnabled());
    }

    public void update(ApiKey k) {
        jdbc.update("UPDATE api_keys SET name=?,quota=?,enabled=? WHERE id=?", k.getName(), k.getQuota(), k.isEnabled(), k.getId());
    }

    public void delete(String id) {
        jdbc.update("DELETE FROM api_keys WHERE id=?", id);
    }

    public void incrementUsed(String id) {
        jdbc.update("UPDATE api_keys SET used=used+1 WHERE id=?", id);
    }
}
