package io.unigate.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import io.unigate.model.entity.RequestLog;
import lombok.RequiredArgsConstructor;

/** 审计日志持久化与检索。 */
@Repository
@RequiredArgsConstructor
public class RequestLogRepository {
    private final JdbcTemplate jdbc;

    private static final RowMapper<RequestLog> MAPPER = (rs, n) -> {
        RequestLog l = new RequestLog();
        l.setId(rs.getString("id"));
        l.setTraceId(rs.getString("trace_id"));
        l.setApiKeyId(rs.getString("api_key_id"));
        l.setChannelId(rs.getString("channel_id"));
        l.setProtocol(rs.getString("protocol"));
        l.setModel(rs.getString("model"));
        l.setStatus((Integer) rs.getObject("status"));
        l.setLatencyMs(rs.getObject("latency_ms", Long.class));
        l.setPromptTokens(rs.getInt("prompt_tokens"));
        l.setCompletionTokens(rs.getInt("completion_tokens"));
        l.setRiskLevel(rs.getString("risk_level"));
        l.setRiskDetail(rs.getString("risk_detail"));
        l.setRequestBody(rs.getString("request_body"));
        l.setResponseBody(rs.getString("response_body"));
        l.setError(rs.getString("error"));
        l.setCreatedAt(rs.getTimestamp("created_at") == null ? null : rs.getTimestamp("created_at").toLocalDateTime());
        return l;
    };

    public void save(RequestLog l) {
        jdbc.update("INSERT INTO request_logs(id,trace_id,api_key_id,channel_id,protocol,model,status,latency_ms,prompt_tokens,completion_tokens,risk_level,risk_detail,request_body,response_body,error) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                l.getId(), l.getTraceId(), l.getApiKeyId(), l.getChannelId(), l.getProtocol(), l.getModel(),
                l.getStatus(), l.getLatencyMs(), l.getPromptTokens(), l.getCompletionTokens(),
                l.getRiskLevel(), l.getRiskDetail(), truncate(l.getRequestBody()), truncate(l.getResponseBody()),
                truncate(l.getError()));
    }

    private String truncate(String s) {
        if (s == null) return null;
        return s.length() > 20000 ? s.substring(0, 20000) : s;
    }

    /** 多条件检索，keyword 模糊匹配 model / trace_id / request_body。 */
    public List<RequestLog> search(String keyword, String apiKeyId, String channelId, int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM request_logs WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(keyword)) {
            sql.append(" AND (model LIKE ? OR trace_id LIKE ? OR request_body LIKE ?)");
            String kw = "%" + keyword + "%";
            args.add(kw); args.add(kw); args.add(kw);
        }
        if (StringUtils.hasText(apiKeyId)) { sql.append(" AND api_key_id=?"); args.add(apiKeyId); }
        if (StringUtils.hasText(channelId)) { sql.append(" AND channel_id=?"); args.add(channelId); }
        sql.append(" ORDER BY created_at DESC LIMIT ?");
        args.add(limit);
        return jdbc.query(sql.toString(), MAPPER, args.toArray());
    }

    public int deleteBefore(java.time.LocalDateTime time) {
        return jdbc.update("DELETE FROM request_logs WHERE created_at < ?", java.sql.Timestamp.valueOf(time));
    }

    public int deleteAll() {
        return jdbc.update("DELETE FROM request_logs");
    }

    public long count() {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM request_logs", Long.class);
        return n == null ? 0 : n;
    }
}
