package io.unigate.controller.admin;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import io.unigate.common.ApiException;
import io.unigate.common.R;
import io.unigate.config.AppProperties;
import io.unigate.model.dto.ApiKeyDTO;
import io.unigate.model.dto.AuditRuleDTO;
import io.unigate.model.dto.ChannelDTO;
import io.unigate.model.entity.ApiKey;
import io.unigate.model.entity.AuditRule;
import io.unigate.model.entity.Channel;
import io.unigate.model.entity.ChannelKey;
import io.unigate.repository.*;
import lombok.RequiredArgsConstructor;

/** 管理面 REST API（统一前缀 /api/admin， Bearer Token 鉴权由 AdminAuthFilter 完成）。 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final ChannelRepository channelRepo;
    private final ApiKeyRepository keyRepo;
    private final RequestLogRepository logRepo;
    private final AuditRuleRepository ruleRepo;
    private final SettingRepository settingRepo;
    private final AppProperties props;

    // ---------- 登录 ----------
    @PostMapping("/login")
    public R<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String token = body.get("token");
        if (token == null || !token.equals(props.getAdminToken())) {
            throw ApiException.unauthorized("管理令牌无效");
        }
        return R.ok(Map.of("token", token, "service", "UniGate"));
    }

    // ---------- 渠道 ----------
    @GetMapping("/channels")
    public R<List<Map<String, Object>>> channels() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Channel c : channelRepo.findAll()) {
            Map<String, Object> m = toMap(c);
            m.put("keys", channelRepo.findAllKeys(c.getId()).stream().map(this::maskKey).toList());
            out.add(m);
        }
        return R.ok(out);
    }

    @PostMapping("/channels")
    public R<Map<String, Object>> addChannel(@RequestBody ChannelDTO dto) {
        Channel c = fromDto(dto, UUID.randomUUID().toString());
        channelRepo.save(c);
        if (dto.getKeys() != null) for (ChannelDTO.KeyInput k : dto.getKeys()) {
            if (k.getApiKey() == null || k.getApiKey().isBlank()) continue;
            ChannelKey ck = new ChannelKey();
            ck.setId(UUID.randomUUID().toString());
            ck.setChannelId(c.getId());
            ck.setApiKey(k.getApiKey().trim());
            ck.setWeight(Math.max(1, k.getWeight()));
            ck.setEnabled(true);
            channelRepo.addKey(ck);
        }
        return R.ok(toMap(c));
    }

    @PutMapping("/channels/{id}")
    public R<Void> updateChannel(@PathVariable String id, @RequestBody ChannelDTO dto) {
        Channel c = fromDto(dto, id);
        channelRepo.update(c);
        if (dto.getKeys() != null) for (ChannelDTO.KeyInput k : dto.getKeys()) {
            if (k.getApiKey() == null || k.getApiKey().isBlank()) continue;
            ChannelKey ck = new ChannelKey();
            ck.setId(UUID.randomUUID().toString());
            ck.setChannelId(id);
            ck.setApiKey(k.getApiKey().trim());
            ck.setWeight(Math.max(1, k.getWeight()));
            ck.setEnabled(true);
            channelRepo.addKey(ck);
        }
        return R.ok();
    }

    @DeleteMapping("/channels/{id}")
    public R<Void> deleteChannel(@PathVariable String id) {
        channelRepo.delete(id);
        return R.ok();
    }

    @PostMapping("/channels/{channelId}/keys")
    public R<Void> addKey(@PathVariable String channelId, @RequestBody ChannelDTO.KeyInput input) {
        if (input.getApiKey() == null || input.getApiKey().isBlank()) throw ApiException.badRequest("API Key 不能为空");
        ChannelKey ck = new ChannelKey();
        ck.setId(UUID.randomUUID().toString());
        ck.setChannelId(channelId);
        ck.setApiKey(input.getApiKey().trim());
        ck.setWeight(Math.max(1, input.getWeight()));
        ck.setEnabled(true);
        channelRepo.addKey(ck);
        return R.ok();
    }

    @DeleteMapping("/channels/keys/{keyId}")
    public R<Void> deleteKey(@PathVariable String keyId) {
        channelRepo.deleteKey(keyId);
        return R.ok();
    }

    // ---------- API 密钥 ----------
    @GetMapping("/keys")
    public R<List<ApiKey>> keys() {
        return R.ok(keyRepo.findAll());
    }

    @PostMapping("/keys")
    public R<ApiKey> addKey(@RequestBody ApiKeyDTO dto) {
        ApiKey k = new ApiKey();
        k.setId(UUID.randomUUID().toString());
        k.setName(dto.getName() == null ? "未命名密钥" : dto.getName());
        k.setToken("sk-ug-" + UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        k.setQuota(dto.getQuota());
        k.setEnabled(dto.isEnabled());
        k.setUsed(0);
        keyRepo.save(k);
        return R.ok(k);
    }

    @PutMapping("/keys/{id}")
    public R<Void> updateKey(@PathVariable String id, @RequestBody ApiKeyDTO dto) {
        ApiKey k = keyRepo.findAll().stream().filter(x -> x.getId().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("密钥不存在"));
        k.setName(dto.getName());
        k.setQuota(dto.getQuota());
        k.setEnabled(dto.isEnabled());
        keyRepo.update(k);
        return R.ok();
    }

    @DeleteMapping("/keys/{id}")
    public R<Void> deleteKeyApi(@PathVariable String id) {
        keyRepo.delete(id);
        return R.ok();
    }

    // ---------- 审计日志 ----------
    @GetMapping("/logs")
    public R<List<Map<String, Object>>> logs(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String apiKeyId,
                                              @RequestParam(required = false) String channelId,
                                              @RequestParam(defaultValue = "100") int limit) {
        return R.ok(logRepo.search(keyword, apiKeyId, channelId, Math.min(limit, 500)).stream().map(l -> {
            Map<String, Object> m = io.unigate.util.Json.toMap(l);
            return m;
        }).toList());
    }

    @DeleteMapping("/logs")
    public R<Void> clearLogs(@RequestParam(required = false) String before) {
        if (before != null && !before.isBlank()) {
            logRepo.deleteBefore(LocalDateTime.parse(before));
        } else {
            logRepo.deleteAll();
        }
        return R.ok();
    }

    // ---------- 审计规则 ----------
    @GetMapping("/rules")
    public R<List<AuditRule>> rules() {
        return R.ok(ruleRepo.findAll());
    }

    @PostMapping("/rules")
    public R<AuditRule> addRule(@RequestBody AuditRuleDTO dto) {
        AuditRule r = fromDto(dto, UUID.randomUUID().toString());
        r.setBuiltin(false);
        ruleRepo.save(r);
        return R.ok(r);
    }

    @PutMapping("/rules/{id}")
    public R<Void> updateRule(@PathVariable String id, @RequestBody AuditRuleDTO dto) {
        ruleRepo.update(fromDto(dto, id));
        return R.ok();
    }

    @DeleteMapping("/rules/{id}")
    public R<Void> deleteRule(@PathVariable String id) {
        ruleRepo.delete(id);
        return R.ok();
    }

    // ---------- 设置 ----------
    @GetMapping("/settings")
    public R<Map<String, Object>> settings() {
        Map<String, Object> m = new HashMap<>();
        m.put("maxAttempts", props.getMaxAttempts());
        m.put("streamFailover", props.isStreamFailover());
        m.put("auditEnabled", props.getAudit().isEnabled());
        m.put("adminTokenConfigured", props.getAdminToken() != null && props.getAdminToken().length() >= 32);
        settingRepo.get("extra").ifPresent(v -> m.put("extra", v));
        return R.ok(m);
    }

    @PostMapping("/settings")
    public R<Void> saveSettings(@RequestBody Map<String, Object> body) {
        if (body.containsKey("extra")) settingRepo.set("extra", String.valueOf(body.get("extra")));
        return R.ok();
    }

    // ---------- 统计 ----------
    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        Map<String, Object> m = new HashMap<>();
        m.put("totalLogs", logRepo.count());
        m.put("activeChannels", channelRepo.findAllEnabled().size());
        m.put("totalChannels", channelRepo.findAll().size());
        m.put("apiKeys", keyRepo.findAll().size());
        m.put("auditRules", ruleRepo.count());
        return R.ok(m);
    }

    // ---------- 辅助 ----------
    private Map<String, Object> toMap(Channel c) {
        Map<String, Object> m = io.unigate.util.Json.toMap(c);
        return m;
    }

    private Map<String, Object> maskKey(ChannelKey k) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", k.getId());
        String v = k.getApiKey();
        m.put("apiKey", v == null ? "" : (v.length() <= 8 ? "****" : v.substring(0, 4) + "****" + v.substring(v.length() - 4)));
        m.put("weight", k.getWeight());
        m.put("enabled", k.isEnabled());
        return m;
    }

    private Channel fromDto(ChannelDTO d, String id) {
        Channel c = new Channel();
        c.setId(id);
        c.setName(d.getName());
        c.setProtocol(d.getProtocol() == null ? "openai" : d.getProtocol());
        c.setBaseUrl(d.getBaseUrl());
        c.setModels(d.getModels());
        c.setPriority(d.getPriority());
        c.setWeight(d.getWeight());
        c.setEnabled(d.isEnabled());
        c.setModelMapping(d.getModelMapping());
        c.setExtraHeaders(d.getExtraHeaders());
        c.setDescription(d.getDescription());
        return c;
    }

    private AuditRule fromDto(AuditRuleDTO d, String id) {
        AuditRule r = new AuditRule();
        r.setId(id);
        r.setName(d.getName());
        r.setCategory(d.getCategory());
        r.setPattern(d.getPattern());
        r.setSeverity(d.getSeverity());
        r.setStrategy(d.getStrategy());
        r.setEnabled(d.isEnabled());
        r.setDescription(d.getDescription());
        return r;
    }
}
