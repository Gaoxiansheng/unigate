package io.unigate.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import io.unigate.audit.AuditResult;
import io.unigate.model.entity.AuditRule;
import lombok.RequiredArgsConstructor;

/** 审计规则持久化。 */
@Repository
@RequiredArgsConstructor
public class AuditRuleRepository {
    private final JdbcTemplate jdbc;

    private static final RowMapper<AuditRule> MAPPER = (rs, n) -> {
        AuditRule r = new AuditRule();
        r.setId(rs.getString("id"));
        r.setName(rs.getString("name"));
        r.setCategory(rs.getString("category"));
        r.setPattern(rs.getString("pattern"));
        r.setSeverity(rs.getString("severity"));
        r.setStrategy(rs.getString("strategy"));
        r.setEnabled(rs.getBoolean("enabled"));
        r.setBuiltin(rs.getBoolean("builtin"));
        r.setDescription(rs.getString("description"));
        r.setCreatedAt(rs.getTimestamp("created_at") == null ? null : rs.getTimestamp("created_at").toLocalDateTime());
        return r;
    };

    public List<AuditRule> findAllEnabled() {
        return jdbc.query("SELECT * FROM audit_rules WHERE enabled=TRUE ORDER BY category,name", MAPPER);
    }

    public List<AuditRule> findAll() {
        return jdbc.query("SELECT * FROM audit_rules ORDER BY builtin DESC, category, name", MAPPER);
    }

    public void save(AuditRule r) {
        jdbc.update("INSERT INTO audit_rules(id,name,category,pattern,severity,strategy,enabled,builtin,description) VALUES(?,?,?,?,?,?,?,?,?)",
                r.getId(), r.getName(), r.getCategory(), r.getPattern(), r.getSeverity(),
                r.getStrategy(), r.isEnabled(), r.isBuiltin(), r.getDescription());
    }

    public void update(AuditRule r) {
        jdbc.update("UPDATE audit_rules SET name=?,category=?,pattern=?,severity=?,strategy=?,enabled=?,description=? WHERE id=?",
                r.getName(), r.getCategory(), r.getPattern(), r.getSeverity(), r.getStrategy(),
                r.isEnabled(), r.getDescription(), r.getId());
    }

    public void delete(String id) {
        jdbc.update("DELETE FROM audit_rules WHERE id=?", id);
    }

    public int count() {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM audit_rules", Long.class);
        return n == null ? 0 : n.intValue();
    }
}
