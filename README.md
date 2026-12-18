# UniGate

**通用大模型 API 网关** —— 多协议接入 · 安全审计 · 智能调度 · 协议转换

UniGate 把 OpenAI、Claude、DeepSeek、Gemini 等上游模型供应商统一成一个网关。Claude Code、Codex CLI、Gemini CLI、ChatBox 等工具只需指向一个地址、用一套密钥，即可获得一份完整的审计日志。纯 Web 部署，无需安装桌面应用。

> 本项目是一个独立、通用的工程，不包含任何第三方个人、账号或特定分发渠道信息。

---

## 核心能力

| 能力 | 说明 |
|:---|:---|
| **多协议接入** | 下游支持 OpenAI Chat Completions、OpenAI Responses、Anthropic Messages 三种协议 |
| **协议转换** | 三种下游协议与三种上游协议（OpenAI 兼容 / Anthropic / Gemini）双向自动转换，含工具调用与流式 SSE |
| **智能调度** | 渠道优先级 + 权重负载均衡、单渠道多 Key 加权轮询、模型映射、失败自动切换 |
| **安全审计** | 25+ 内置规则（密钥泄露、敏感路径、Unicode 隐写、可疑工具调用、网络风险），四种策略：审计 / 警告 / 脱敏 / 阻断 |
| **Web 管理台** | 原生 HTML + JS 单页应用：仪表盘、渠道管理、密钥管理、审计日志、安全规则、设置、接入指南 |

不含知识库 / RAG / Wiki / MCP 等附加模块，聚焦网关本身。

---

## 快速开始

### 方式一：本地开发（H2 内存库，零配置）

要求 Java 17 + Maven 3.8+。

```bash
mvn spring-boot:run
```

打开浏览器访问 <http://localhost:8777>，用管理令牌登录（dev 默认：`dev-admin-token-change-me-1234567890abcdef`）。

数据面接口：

```bash
curl http://localhost:8777/v1/chat/completions \
  -H "Authorization: Bearer sk-ug-dev-demo-key-000000000000" \
  -H "Content-Type: application/json" \
  -d '{"model":"gpt-4o-mini","messages":[{"role":"user","content":"你好"}]}'
```

首次启动会种入 14 条内置安全规则和 1 个开发演示密钥。H2 为内存库，重启后数据清空。

### 方式二：生产部署（Docker Compose + MySQL）

```bash
# 务必修改默认令牌和密码
export UNIGATE_ADMIN_TOKEN="your-32-char-admin-token"
export DB_PASSWORD="your-db-password"
docker compose up -d --build
```

访问 `http://服务器IP:8777`。数据库结构由 Flyway 自动迁移。

**公网部署建议**：UniGate 本身只做 HTTP，生产环境请在前置 Nginx / Caddy 终止 HTTPS 后再反代到 8777 端口，并且不要让管理面 `/api/admin/*` 暴露在公网而不加额外防护。

---

## 配置说明

所有配置都通过环境变量覆盖（见 `application.yml`）：

| 变量 | 默认值 | 说明 |
|:---|:---|:---|
| `SERVER_PORT` | `8777` | HTTP 端口 |
| `UNIGATE_ADMIN_TOKEN` | dev 占位值 | 管理面令牌，生产必须 ≥32 字符 |
| `UNIGATE_MAX_ATTEMPTS` | `3` | 单请求最大渠道尝试次数 |
| `UNIGATE_STREAM_FAILOVER` | `true` | 流式是否失败切换 |
| `UNIGATE_AUDIT_ENABLED` | `true` | 是否启用安全审计 |
| `UNIGATE_AUDIT_STRATEGY` | `audit` | 全局默认策略 |
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | — | prod profile 的 MySQL 连接 |

---

## 接口一览

### 数据面（需 `sk-ug-*` 密钥，Bearer 或 x-api-key）

- `POST /v1/chat/completions` — OpenAI Chat Completions（含 stream）
- `POST /v1/messages` — Anthropic Messages（含 stream）
- `POST /v1/responses` — OpenAI Responses
- `GET /v1/models` — 聚合所有启用渠道的模型
- `GET /health` — 健康检查

### 管理面（需 `Authorization: Bearer <ADMIN_TOKEN>`）

- `POST /api/admin/login`
- `GET/POST/PUT/DELETE /api/admin/channels` — 渠道与 Key 管理
- `GET/POST/PUT/DELETE /api/admin/keys` — 数据面密钥
- `GET/DELETE /api/admin/logs` — 审计日志检索与清理
- `GET/POST/PUT/DELETE /api/admin/rules` — 安全规则
- `GET/POST /api/admin/settings` — 设置
- `GET /api/admin/stats` — 统计

---

## 技术栈

- **后端**：Java 17、Spring Boot 3.3（WebMVC + WebClient）、Spring JDBC、Flyway
- **数据库**：MySQL 8（生产）/ H2（开发）
- **前端**：原生 HTML5 + CSS3 + JavaScript（无构建工具、无第三方框架）
- **部署**：可执行 Jar / Docker 多阶段构建 / docker-compose

---

## 测试辅助

`scripts/mock_upstream.py` 是一个零依赖的 Python 模拟上游，支持三种上游协议与 SSE 流式输出，可用于本地验证协议转换与调度链路：

```bash
python scripts/mock_upstream.py          # 监听 127.0.0.1:9999
# 然后在管理台新建渠道，Base URL 填 http://127.0.0.1:9999/v1
```
