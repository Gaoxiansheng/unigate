package io.unigate.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import io.unigate.model.entity.Channel;
import io.unigate.model.entity.ChannelKey;
import io.unigate.util.Json;
import lombok.RequiredArgsConstructor;

/** 渠道与渠道 Key 持久化。 */
@Repository
@RequiredArgsConstructor
public class ChannelRepository {
    private final JdbcTemplate jdbc;

    private static final RowMapper<Channel> CHANNEL = (rs, n) -> {
        Channel c = new Channel();
        c.setId(rs.getString("id"));
        c.setName(rs.getString("name"));
        c.setProtocol(rs.getString("protocol"));
        c.setBaseUrl(rs.getString("base_url"));
        c.setModels(parseList(rs.getString("models")));
        c.setPriority(rs.getInt("priority"));
        c.setWeight(rs.getInt("weight"));
        c.setEnabled(rs.getBoolean("enabled"));
        String mm = rs.getString("model_mapping");
        c.setModelMapping(mm == null ? java.util.Map.of() : Json.read(mm, new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, String>>() {}));
        String eh = rs.getString("extra_headers");
        c.setExtraHeaders(eh == null ? java.util.Map.of() : Json.read(eh, new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, String>>() {}));
        c.setDescription(rs.getString("description"));
        c.setCreatedAt(rs.getTimestamp("created_at") == null ? null : rs.getTimestamp("created_at").toLocalDateTime());
        c.setUpdatedAt(rs.getTimestamp("updated_at") == null ? null : rs.getTimestamp("updated_at").toLocalDateTime());
        return c;
    };

    private static final RowMapper<ChannelKey> KEY = (rs, n) -> {
        ChannelKey k = new ChannelKey();
        k.setId(rs.getString("id"));
        k.setChannelId(rs.getString("channel_id"));
        k.setApiKey(rs.getString("api_key"));
        k.setWeight(rs.getInt("weight"));
        k.setEnabled(rs.getBoolean("enabled"));
        k.setCreatedAt(rs.getTimestamp("created_at") == null ? null : rs.getTimestamp("created_at").toLocalDateTime());
        return k;
    };

    private static List<String> parseList(String s) {
        if (s == null || s.isBlank()) return List.of();
        return Json.read(s, new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
    }

    public List<Channel> findAllEnabled() {
        return jdbc.query("SELECT * FROM channels WHERE enabled = TRUE ORDER BY priority DESC, name", CHANNEL);
    }

    public List<Channel> findAll() {
        return jdbc.query("SELECT * FROM channels ORDER BY priority DESC, name", CHANNEL);
    }

    public Optional<Channel> findById(String id) {
        return jdbc.query("SELECT * FROM channels WHERE id = ?", CHANNEL, id).stream().findFirst();
    }

    public void save(Channel c) {
        jdbc.update("INSERT INTO channels(id,name,protocol,base_url,models,priority,weight,enabled,model_mapping,extra_headers,description) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                c.getId(), c.getName(), c.getProtocol(), c.getBaseUrl(), Json.str(c.getModels()),
                c.getPriority(), c.getWeight(), c.isEnabled(), Json.str(c.getModelMapping() == null ? java.util.Map.of() : c.getModelMapping()),
                Json.str(c.getExtraHeaders() == null ? java.util.Map.of() : c.getExtraHeaders()), c.getDescription());
    }

    public void update(Channel c) {
        jdbc.update("UPDATE channels SET name=?,protocol=?,base_url=?,models=?,priority=?,weight=?,enabled=?,model_mapping=?,extra_headers=?,description=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",
                c.getName(), c.getProtocol(), c.getBaseUrl(), Json.str(c.getModels()), c.getPriority(), c.getWeight(),
                c.isEnabled(), Json.str(c.getModelMapping() == null ? java.util.Map.of() : c.getModelMapping()),
                Json.str(c.getExtraHeaders() == null ? java.util.Map.of() : c.getExtraHeaders()), c.getDescription(), c.getId());
    }

    public void delete(String id) {
        jdbc.update("DELETE FROM channels WHERE id=?", id);
    }

    public List<ChannelKey> findKeys(String channelId) {
        return jdbc.query("SELECT * FROM channel_keys WHERE channel_id=? AND enabled=TRUE", KEY, channelId);
    }

    public List<ChannelKey> findAllKeys(String channelId) {
        return jdbc.query("SELECT * FROM channel_keys WHERE channel_id=?", KEY, channelId);
    }

    public void addKey(ChannelKey k) {
        jdbc.update("INSERT INTO channel_keys(id,channel_id,api_key,weight,enabled) VALUES(?,?,?,?,?)",
                k.getId(), k.getChannelId(), k.getApiKey(), k.getWeight(), k.isEnabled());
    }

    public void deleteKey(String id) {
        jdbc.update("DELETE FROM channel_keys WHERE id=?", id);
    }
}
