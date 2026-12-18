/* UniGate 管理控制台 - 原生 JS SPA */
const App = (() => {
    let token = sessionStorage.getItem('ug_token') || '';
    const $ = (s) => document.querySelector(s);
    const escapeHtml = (s) => String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));

    async function api(path, options = {}) {
        const opts = { ...options, headers: { 'Content-Type': 'application/json', 'Authorization': 'Bearer ' + token, ...(options.headers || {}) } };
        const resp = await fetch('/api/admin' + path, opts);
        if (resp.status === 401) { logout(); throw new Error('登录已过期'); }
        const data = await resp.json().catch(() => ({}));
        if (!resp.ok || (data.code !== undefined && data.code !== 0)) throw new Error(data.message || ('请求失败: ' + resp.status));
        return data.data;
    }

    function toast(msg) {
        const t = $('#toast'); t.textContent = msg; t.classList.remove('hidden');
        clearTimeout(toast._t); toast._t = setTimeout(() => t.classList.add('hidden'), 2600);
    }

    function showApp() {
        $('#login-screen').classList.add('hidden');
        $('#app').classList.remove('hidden');
        loadPage('dashboard');
    }

    function logout() {
        token = ''; sessionStorage.removeItem('ug_token');
        $('#app').classList.add('hidden'); $('#login-screen').classList.remove('hidden');
    }

    // ---------- 登录 ----------
    $('#login-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const t = $('#admin-token').value.trim();
        try {
            const r = await fetch('/api/admin/login', { method: 'POST', headers: {'Content-Type':'application/json'}, body: JSON.stringify({ token: t }) });
            const d = await r.json();
            if (!r.ok || d.code !== 0) throw new Error(d.message || '登录失败');
            token = t; sessionStorage.setItem('ug_token', t); showApp();
        } catch (err) { toast(err.message); }
    });
    $('#logout-btn').addEventListener('click', logout);

    // ---------- 导航 ----------
    const pageTitles = {
        dashboard: ['仪表盘', '网关运行概览与关键指标'],
        channels: ['渠道管理', '配置上游供应商、负载均衡与故障切换'],
        keys: ['API 密钥', '管理下游应用访问凭证与配额'],
        logs: ['审计日志', '每一次调用的完整请求与响应记录'],
        rules: ['安全审计', '风险规则与处置策略'],
        settings: ['设置中心', '服务与审计配置'],
        docs: ['接入指南', '多协议接入示例']
    };
    document.querySelectorAll('.nav-item').forEach(btn => {
        btn.addEventListener('click', () => loadPage(btn.dataset.page));
    });

    function go(page) {
        document.querySelector(`.nav-item[data-page="${page}"]`)?.click();
    }

    async function loadPage(page) {
        document.querySelectorAll('.nav-item').forEach(b => b.classList.toggle('active', b.dataset.page === page));
        document.querySelectorAll('.page').forEach(p => p.classList.toggle('active', p.id === 'page-' + page));
        const [title, desc] = pageTitles[page] || ['', ''];
        $('#page-title').textContent = title; $('#page-desc').textContent = desc;
        const loaders = { dashboard: loadDashboard, channels: loadChannels, keys: loadKeys, logs: loadLogs, rules: loadRules, settings: loadSettings, docs: loadDocs };
        try { await loaders[page]?.(); } catch (e) { toast(e.message); }
    }

    // ---------- 仪表盘 ----------
    async function loadDashboard() {
        const s = await api('/stats');
        $('#stat-grid').innerHTML = [
            ['渠道总数', s.totalChannels, '已启用 ' + s.activeChannels],
            ['API 密钥', s.apiKeys, '数据面凭证'],
            ['审计日志', s.totalLogs, '累计调用记录'],
            ['安全规则', s.auditRules, '内置 + 自定义']
        ].map(([label, val, hint]) => `<div class="stat-card accent"><div class="label">${label}</div><div class="value">${val}</div><div class="hint">${hint}</div></div>`).join('');
        const logs = await api('/logs?limit=5');
        $('#recent-logs').innerHTML = logs.length ? '<table><thead><tr><th>时间</th><th>协议</th><th>模型</th><th>状态</th><th>风险</th></tr></thead><tbody>' +
            logs.map(l => `<tr><td>${fmtTime(l.createdAt)}</td><td>${escapeHtml(l.protocol)}</td><td>${escapeHtml(l.model)}</td><td>${l.status}</td><td>${riskBadge(l.riskLevel)}</td></tr>`).join('') + '</tbody></table>'
            : '<div class="empty">暂无调用记录，接入后这里会显示最近的请求</div>';
    }

    // ---------- 渠道 ----------
    async function loadChannels() {
        const list = await api('/channels');
        const body = document.querySelector('#page-channels .content-body') || createSectionBody('channels');
        body.innerHTML = list.length ? '<table><thead><tr><th>名称</th><th>协议</th><th>Base URL</th><th>优先级/权重</th><th>Keys</th><th>状态</th><th>操作</th></tr></thead><tbody>' +
            list.map(c => `<tr>
                <td><b>${escapeHtml(c.name)}</b><div class="muted" style="font-size:11px">${escapeHtml(c.description||'')}</div></td>
                <td><span class="badge proto">${escapeHtml(c.protocol)}</span></td>
                <td class="cell-limit" title="${escapeHtml(c.baseUrl)}">${escapeHtml(c.baseUrl)}</td>
                <td>${c.priority} / ${c.weight}</td>
                <td>${(c.keys||[]).length}</td>
                <td><span class="badge ${c.enabled?'on':'off'}">${c.enabled?'启用':'停用'}</span></td>
                <td><div class="row-actions"><button class="link" onclick="App.editChannel('${c.id}')">编辑</button><button class="link danger" onclick="App.delChannel('${c.id}')">删除</button></div></td>
            </tr>`).join('') + '</tbody></table>' : '<div class="empty">还没有渠道，点击「新建渠道」开始配置</div>';
    }

    function createSectionBody(page) {
        const sec = $('#page-' + page);
        const div = document.createElement('div'); div.className = 'content-body';
        sec.appendChild(div); return div;
    }

    let channelCache = {};
    async function openChannelModal(id) {
        let c = { name:'', protocol:'openai', baseUrl:'', models:[], priority:0, weight:1, enabled:true, modelMapping:{}, extraHeaders:{}, keys:[] };
        if (id) {
            const list = await api('/channels');
            c = list.find(x => x.id === id) || c;
            c.models = c.models || [];
        }
        channelCache = c;
        showModal(id ? '编辑渠道' : '新建渠道', channelFormHtml(c), async () => {
            const dto = collectChannelForm();
            if (!dto.name || !dto.baseUrl) { toast('名称和 Base URL 必填'); return false; }
            if (id) await api('/channels/' + id, { method:'PUT', body: JSON.stringify(dto) });
            else await api('/channels', { method:'POST', body: JSON.stringify(dto) });
            toast('渠道已保存'); loadChannels(); return true;
        });
    }

    function channelFormHtml(c) {
        return `<div class="form-grid">
            <div class="form-row"><label>名称</label><input id="f-name" value="${escapeHtml(c.name)}"></div>
            <div class="form-row"><label>上游协议</label><select id="f-protocol">
                ${['openai','anthropic','gemini'].map(p => `<option value="${p}" ${c.protocol===p?'selected':''}>${p}</option>`).join('')}
            </select><div class="form-hint">openai 兼容 OpenAI/DeepSeek/智谱/Moonshot 等</div></div>
        </div>
        <div class="form-row"><label>Base URL</label><input id="f-base" value="${escapeHtml(c.baseUrl)}" placeholder="https://api.openai.com/v1"></div>
        <div class="form-row"><label>支持模型（逗号分隔，留空表示支持全部）</label><input id="f-models" value="${escapeHtml((c.models||[]).join(', '))}" placeholder="gpt-4o, deepseek-chat"></div>
        <div class="form-grid">
            <div class="form-row"><label>优先级（越大越优先）</label><input id="f-priority" type="number" value="${c.priority}"></div>
            <div class="form-row"><label>权重（负载比例）</label><input id="f-weight" type="number" value="${c.weight}"></div>
        </div>
        <div class="form-row"><label>模型映射（每行 下游=上游）</label><textarea id="f-mapping" rows="3" placeholder="gpt-4o=deepseek-chat">${escapeHtml(mappingToText(c.modelMapping))}</textarea></div>
        <div class="form-row"><label>API Key（每行一个，可留空稍后添加）</label><textarea id="f-keys" rows="3" placeholder="sk-xxxx"></textarea></div>
        <div class="form-row"><label><input type="checkbox" id="f-enabled" ${c.enabled?'checked':''} style="width:auto;margin-right:6px">启用该渠道</label></div>`;
    }

    function mappingToText(m) { return m ? Object.entries(m).map(([k,v]) => k + '=' + v).join('\n') : ''; }
    function textToMapping(s) { const o = {}; (s||'').split('\n').forEach(l => { const i = l.indexOf('='); if (i>0) o[l.slice(0,i).trim()] = l.slice(i+1).trim(); }); return o; }

    function collectChannelForm() {
        return {
            name: $('#f-name').value.trim(), protocol: $('#f-protocol').value, baseUrl: $('#f-base').value.trim(),
            models: $('#f-models').value.split(',').map(s=>s.trim()).filter(Boolean),
            priority: parseInt($('#f-priority').value)||0, weight: parseInt($('#f-weight').value)||1,
            enabled: $('#f-enabled').checked, modelMapping: textToMapping($('#f-mapping').value), extraHeaders: {},
            keys: $('#f-keys').value.split('\n').map(s=>s.trim()).filter(Boolean).map(k => ({apiKey:k, weight:1}))
        };
    }

    async function editChannel(id) { await openChannelModal(id); }
    async function delChannel(id) {
        if (!confirm('确定删除该渠道？')) return;
        try { await api('/channels/' + id, { method:'DELETE' }); toast('已删除'); loadChannels(); } catch(e) { toast(e.message); }
    }

    // ---------- 密钥 ----------
    async function loadKeys() {
        const list = await api('/keys');
        const body = document.querySelector('#page-keys .content-body') || createSectionBody('keys');
        body.innerHTML = list.length ? '<table><thead><tr><th>名称</th><th>Token</th><th>已用</th><th>配额</th><th>状态</th><th>操作</th></tr></thead><tbody>' +
            list.map(k => `<tr>
                <td>${escapeHtml(k.name)}</td>
                <td><code class="cell-limit">${escapeHtml(k.token)}</code> <button class="link" onclick="App.copy('${escapeHtml(k.token)}')">复制</button></td>
                <td>${k.used}</td><td>${k.quota < 0 ? '不限' : k.quota}</td>
                <td><span class="badge ${k.enabled?'on':'off'}">${k.enabled?'启用':'停用'}</span></td>
                <td><button class="link danger" onclick="App.delKey('${k.id}')">删除</button></td>
            </tr>`).join('') + '</tbody></table>' : '<div class="empty">暂无密钥</div>';
    }

    function openKeyModal() {
        showModal('新建 API 密钥', `<div class="form-row"><label>名称</label><input id="k-name" placeholder="例如：生产环境"></div>
            <div class="form-row"><label>配额（-1 表示不限）</label><input id="k-quota" type="number" value="-1"></div>`, async () => {
            await api('/keys', { method:'POST', body: JSON.stringify({ name: $('#k-name').value.trim()||'未命名', quota: parseInt($('#k-quota').value)||-1, enabled:true }) });
            toast('密钥已创建'); loadKeys(); return true;
        });
    }
    async function delKey(id) {
        if (!confirm('确定删除该密钥？')) return;
        try { await api('/keys/' + id, { method:'DELETE' }); toast('已删除'); loadKeys(); } catch(e) { toast(e.message); }
    }
    function copy(text) {
        navigator.clipboard?.writeText(text).then(() => toast('已复制')).catch(() => toast('复制失败，请手动选择'));
    }

    // ---------- 日志 ----------
    async function loadLogs() {
        const kw = $('#log-search').value.trim();
        const list = await api('/logs?limit=200' + (kw ? '&keyword=' + encodeURIComponent(kw) : ''));
        $('#log-count').textContent = '共 ' + list.length + ' 条';
        $('#log-table').innerHTML = '<thead><tr><th>时间</th><th>Trace ID</th><th>协议</th><th>模型</th><th>渠道</th><th>状态</th><th>延迟</th><th>风险</th><th></th></tr></thead><tbody>' +
            list.map(l => `<tr>
                <td>${fmtTime(l.createdAt)}</td>
                <td class="cell-limit" style="font-family:monospace;font-size:11px">${escapeHtml((l.traceId||'').slice(0,12))}</td>
                <td>${escapeHtml(l.protocol)}</td><td>${escapeHtml(l.model)}</td>
                <td class="cell-limit">${escapeHtml((l.channelId||'').slice(0,8))}</td>
                <td>${statusBadge(l.status)}</td><td>${l.latencyMs}ms</td>
                <td>${riskBadge(l.riskLevel)}</td>
                <td><button class="link" onclick="App.showLogDetail('${l.id}')">详情</button></td>
            </tr>`).join('') + '</tbody>';
        window._logs = list;
    }
    function showLogDetail(id) {
        const l = (window._logs||[]).find(x => x.id === id); if (!l) return;
        const d = $('#log-detail'); d.classList.remove('hidden');
        d.innerHTML = `<div class="panel-head"><h3>请求详情 · ${escapeHtml(l.traceId||'')}</h3><button class="modal-close" onclick="document.getElementById('log-detail').classList.add('hidden')">×</button></div>
            <div class="panel-body">
                <p class="muted">风险：${riskBadge(l.riskLevel)}　延迟：${l.latencyMs}ms　Token：${l.promptTokens}/${l.completionTokens}${l.error ? '　错误：'+escapeHtml(l.error) : ''}</p>
                <h4 style="margin:12px 0 6px">请求体</h4><pre class="code-block">${escapeHtml(pretty(l.requestBody))}</pre>
                <h4 style="margin:12px 0 6px">响应体</h4><pre class="code-block">${escapeHtml(pretty(l.responseBody))}</pre>
            </div>`;
        d.scrollIntoView({ behavior:'smooth' });
    }
    async function clearLogs() {
        if (!confirm('确定清空所有审计日志？')) return;
        try { await api('/logs', { method:'DELETE' }); toast('已清空'); loadLogs(); } catch(e) { toast(e.message); }
    }

    // ---------- 规则 ----------
    async function loadRules() {
        const list = await api('/rules');
        const body = document.querySelector('#page-rules .content-body') || createSectionBody('rules');
        body.innerHTML = '<table><thead><tr><th>名称</th><th>分类</th><th>严重度</th><th>策略</th><th>来源</th><th>状态</th><th>操作</th></tr></thead><tbody>' +
            list.map(r => `<tr>
                <td><b>${escapeHtml(r.name)}</b><div class="muted" style="font-size:11px">${escapeHtml(r.description||'')}</div></td>
                <td>${escapeHtml(r.category)}</td><td>${escapeHtml(r.severity)}</td>
                <td><span class="badge proto">${escapeHtml(r.strategy)}</span></td>
                <td>${r.builtin?'内置':'自定义'}</td>
                <td><span class="badge ${r.enabled?'on':'off'}">${r.enabled?'启用':'停用'}</span></td>
                <td>${r.builtin ? '<span class="muted">—</span>' : `<div class="row-actions"><button class="link" onclick="App.editRule('${r.id}')">编辑</button><button class="link danger" onclick="App.delRule('${r.id}')">删除</button></div>`}</td>
            </tr>`).join('') + '</tbody></table>';
        window._rules = list;
    }
    let ruleCache = {};
    function openRuleModal(id) {
        const r = id ? (window._rules||[]).find(x=>x.id===id) : { name:'', category:'敏感信息', pattern:'', severity:'medium', strategy:'audit', enabled:true, description:'' };
        ruleCache = r || {};
        showModal(id ? '编辑规则' : '新建规则', `<div class="form-grid">
            <div class="form-row"><label>名称</label><input id="r-name" value="${escapeHtml(r?.name||'')}"></div>
            <div class="form-row"><label>分类</label><input id="r-cat" value="${escapeHtml(r?.category||'')}"></div>
        </div>
        <div class="form-row"><label>正则表达式</label><input id="r-pattern" value="${escapeHtml(r?.pattern||'')}"></div>
        <div class="form-grid">
            <div class="form-row"><label>严重度</label><select id="r-sev">${['info','low','medium','high','critical'].map(s=>`<option ${r?.severity===s?'selected':''}>${s}</option>`).join('')}</select></div>
            <div class="form-row"><label>策略</label><select id="r-strat">${['audit','warn','redact','block'].map(s=>`<option ${r?.strategy===s?'selected':''}>${s}</option>`).join('')}</select></div>
        </div>
        <div class="form-row"><label>说明</label><input id="r-desc" value="${escapeHtml(r?.description||'')}"></div>
        <div class="form-row"><label><input type="checkbox" id="r-enabled" ${r?.enabled?'checked':''} style="width:auto;margin-right:6px">启用</label></div>`, async () => {
            const dto = { name: $('#r-name').value.trim(), category: $('#r-cat').value.trim(), pattern: $('#r-pattern').value,
                severity: $('#r-sev').value, strategy: $('#r-strat').value, description: $('#r-desc').value.trim(), enabled: $('#r-enabled').checked };
            if (!dto.name || !dto.pattern) { toast('名称和正则必填'); return false; }
            if (id) await api('/rules/' + id, { method:'PUT', body: JSON.stringify(dto) });
            else await api('/rules', { method:'POST', body: JSON.stringify(dto) });
            toast('规则已保存'); loadRules(); return true;
        });
    }
    function editRule(id) { openRuleModal(id); }
    async function delRule(id) { if (!confirm('删除该规则？')) return; await api('/rules/'+id, {method:'DELETE'}); toast('已删除'); loadRules(); }

    // ---------- 设置 ----------
    async function loadSettings() {
        const s = await api('/settings');
        $('#settings-body').innerHTML = `<div class="stat-grid" style="grid-template-columns:repeat(auto-fit,minmax(200px,1fr))">
            <div class="stat-card"><div class="label">最大重试次数</div><div class="value">${s.maxAttempts}</div></div>
            <div class="stat-card"><div class="label">流式故障切换</div><div class="value" style="font-size:20px">${s.streamFailover?'开启':'关闭'}</div></div>
            <div class="stat-card"><div class="label">安全审计</div><div class="value" style="font-size:20px">${s.auditEnabled?'开启':'关闭'}</div></div>
            <div class="stat-card"><div class="label">管理令牌</div><div class="value" style="font-size:20px">${s.adminTokenConfigured?'已配置':'待修改'}</div></div>
        </div>
        <p class="muted">以上参数通过服务端环境变量配置（UNIGATE_MAX_ATTEMPTS / UNIGATE_STREAM_FAILOVER / UNIGATE_AUDIT_ENABLED / UNIGATE_ADMIN_TOKEN）。</p>`;
    }

    // ---------- 接入指南 ----------
    function loadDocs() {
        $('#docs-body').innerHTML = `<p class="muted" style="margin-bottom:14px">三种协议统一入口，共用同一密钥与审计日志。Base URL：<code>http://localhost:8777</code></p>
            <h4>OpenAI Chat Completions</h4><pre class="code-block">POST /v1/chat/completions
Authorization: Bearer sk-ug-你的密钥
{"model":"gpt-4o-mini","messages":[{"role":"user","content":"你好"}]}</pre>
            <h4 style="margin-top:14px">Anthropic Messages</h4><pre class="code-block">POST /v1/messages
x-api-key: sk-ug-你的密钥
anthropic-version: 2023-06-01
{"model":"claude-sonnet-4","max_tokens":1024,"messages":[{"role":"user","content":"你好"}]}</pre>
            <h4 style="margin-top:14px">OpenAI Responses</h4><pre class="code-block">POST /v1/responses
Authorization: Bearer sk-ug-你的密钥
{"model":"gpt-4o-mini","input":"你好"}</pre>
            <p class="muted" style="margin-top:14px">Claude Code / Codex CLI / Gemini CLI / ChatBox 等工具只需把 Base URL 指向本网关并填入密钥即可。</p>`;
    }

    // ---------- 弹窗与工具 ----------
    let modalSaveFn = null;
    function showModal(title, bodyHtml, onSave) {
        $('#modal-title').textContent = title;
        $('#modal-body').innerHTML = bodyHtml;
        modalSaveFn = onSave;
        $('#modal').classList.remove('hidden');
    }
    function closeModal() { $('#modal').classList.add('hidden'); modalSaveFn = null; }
    $('#modal-save').addEventListener('click', async () => {
        if (!modalSaveFn) return;
        try { const ok = await modalSaveFn(); if (ok !== false) closeModal(); } catch(e) { toast(e.message); }
    });

    function pad2(n) { return String(n).padStart(2, '0'); }
    function fmtTime(t) {
        if (!t) return '-';
        // 后端 LocalDateTime 序列化为 ISO: 2026-12-18T17:29:18 或 ...18.123
        // 直接截取字段，避免 toLocaleString 受浏览器 locale 影响，也避免时区偏移。
        const m = String(t).match(/^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})/);
        if (m) return `${m[1]}-${m[2]}-${m[3]} ${m[4]}:${m[5]}:${m[6]}`;
        const d = new Date(t);
        if (isNaN(d)) return String(t);
        return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate()) +
               ' ' + pad2(d.getHours()) + ':' + pad2(d.getMinutes()) + ':' + pad2(d.getSeconds());
    }
    function pretty(s) { try { return JSON.stringify(JSON.parse(s), null, 2); } catch { return s || ''; } }
    function riskBadge(level) { return `<span class="badge risk-${level||'clean'}">${level||'clean'}</span>`; }
    function statusBadge(code) { const c = code||0; return `<span class="badge ${c<400?'on':'off'}">${c}</span>`; }

    // 启动时若已有 token 直接登录
    if (token) { api('/stats').then(() => showApp()).catch(() => logout()); }

    return { go, loadChannels, openChannelModal, editChannel, delChannel, openKeyModal, delKey,
             loadLogs, showLogDetail, clearLogs, openRuleModal, editRule, delRule, copy, closeModal, toast };
})();
