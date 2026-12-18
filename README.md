<div align="center">

# UniGate

**一个网关，接入所有大模型。**

OpenAI · Claude · DeepSeek · Gemini · 智谱 · Moonshot · 通义 · Ollama · 任意 OpenAI 兼容接口

[![Java 17](https://img.shields.io/badge/Java-17-orange?logo=openjdk)](https://www.oracle.com/java/)
[![Spring Boot 3.3](https://img.shields.io/badge/Spring%20Boot-3.3-brightgreen?logo=springboot)](https://spring.io/projects/spring-boot)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Docker](https://img.shields.io/badge/Docker-ready-2496ED?logo=docker&logoColor=white)](Dockerfile)

</div>

---

## UniGate 是什么

UniGate 是一个**本地可自托管的大模型 API 网关**。它把 OpenAI、Anthropic、DeepSeek、Gemini 等不同厂商的接口，统一成一套标准入口。

对下游工具来说，只需要记住 **一个地址、一套密钥、一种协议**：Claude Code、Codex CLI、Gemini CLI、ChatBox、Cursor、Open WebUI……任何支持自定义 Base URL 的客户端，都能通过这个网关调用任意上游模型，并自动获得完整的审计日志。

它聚焦于四件事，把它们做到扎实：**多协议接入 · 智能调度 · 协议转换 · 安全审计**。没有知识库、RAG、Wiki 等附属模块——网关就做好网关的事。

> 纯 Web 部署，一个 Jar 或一条 `docker compose up` 即可运行，**不需要安装任何桌面应用**。

![UniGate 仪表盘](docs/images/01-dashboard.png)

---

## 为什么需要 UniGate

如果你遇到过下面这些情况，UniGate 就是为你准备的：

- **多套密钥难管理**：团队同时使用 OpenAI、Claude、DeepSeek，每个工具都要配一遍不同厂商的 Key 和地址。
- **工具与模型绑死**：想在 Claude Code 里用 DeepSeek、在 Codex CLI 里用 Gemini，但客户端只认自己那一套协议。
- **上游不稳定**：某个供应商限流或宕机，业务直接中断，没有自动切换。
- **调用不可追溯**：不知道谁在什么时候调了什么模型、花了多少 Token、有没有把敏感数据发出去。
- **成本失控**：成员共用密钥，无法按人分配额度和统计用量。

UniGate 把这些痛点一次性收口：统一入口、协议互转、故障自动转移、全量审计、密钥配额——全部在一个 Web 管理台里可视化完成。

---

## 核心功能

| 功能 | 说明 |
|:---|:---|
| **多协议接入** | 下游同时支持 OpenAI Chat Completions、OpenAI Responses、Anthropic Messages 三种协议，覆盖主流 AI 编码工具与客户端 |
| **协议转换** | 三种下游协议与三种上游协议（OpenAI 兼容 / Anthropic / Gemini）双向自动转换，工具调用、System 提示、流式输出无损透传 |
| **智能调度** | 渠道优先级 + 权重负载均衡、单渠道多 Key 加权轮询、模型别名映射、失败自动切换，最多 3 次重试 |
| **安全审计** | 14 条内置风险规则（密钥泄露、敏感路径、Unicode 隐写、可疑工具调用、网络风险等），四种处置策略：审计 / 警告 / 脱敏 / 阻断 |
| **全量日志** | 每次调用完整记录请求体、响应体、Trace ID、Token 用量、延迟、风险等级，支持关键词检索与详情回溯 |
| **密钥配额** | 为不同应用/成员签发独立 `sk-ug-*` 密钥，设置额度上限，统计已用量 |
| **Web 管理台** | 原生 HTML + JS 单页应用：仪表盘、渠道、密钥、日志、安全规则、设置、接入指南，开箱即用 |

### 界面预览

**渠道管理** —— 配置上游供应商、负载均衡与故障切换，一个表单搞定协议、地址、模型、权重与密钥：

![渠道管理](docs/images/02-channels.png)

![新建渠道](docs/images/03-channel-form.png)

**API 密钥** —— 为下游应用签发独立凭证与配额：

![API 密钥](docs/images/04-apikeys.png)

![新建密钥](docs/images/05-apikey-form.png)

**审计日志** —— 每一次调用都留下完整痕迹，点开即可查看请求与响应详情：

![审计日志](docs/images/06-audit-logs.png)

**安全审计** —— 内置规则开箱即用，支持自定义正则规则与四种处置策略：

![安全审计](docs/images/07-security-rules.png)

**设置与接入指南** —— 关键参数一看即知，三种协议示例随手可得：

![设置中心](docs/images/08-settings.png)

![接入指南](docs/images/09-integration-guide.png)

---

## 技术亮点

### 统一中间协议模型

网关内部定义了一套与厂商无关的统一模型（`UnifiedRequest` / `UnifiedResponse` / `StreamChunk`）。所有下游协议先**解码**到这里，所有上游协议再从这里**编码**出去。

这意味着新增一种下游协议或上游供应商时，只需写一个编解码器，不用在 N×M 个协议组合之间做排列组合——扩展成本从 O(N×M) 降到 O(N+M)。

### 字节级安全的 SSE 流式桥接

流式输出是最容易出错的环节：中文等多字节字符可能被切断、`data:` 前缀在不同客户端表现不一致、`[DONE]` 结束帧处理各异。UniGate 的 SSE 桥接层针对这些问题做了专门处理，保证流式文本在各协议间完整、无损地转换。

### 优先级 + 权重双层调度

候选渠道先按优先级降序排列，同优先级内再按权重分配流量；失败渠道立即加入排除集，按剩余候选重试。这样既能做主备切换，也能做多活分流，一套机制覆盖两种场景。

### 流式故障转移

非流式请求可失败重试；流式请求在**连接建立阶段**失败时会切换到下一个渠道，一旦开始输出则不再切换，避免把两段不同模型的回答拼在一起。

### 安全审计前置

所有请求在进入调度前先过规则引擎。命中 `block` 策略的请求直接返回 403，压根不会转发到上游——敏感数据在离开本机之前就被拦住。`redact` 策略则自动改写消息内容后再转发。

### 零前端构建依赖

管理面板使用原生 HTML5 + CSS3 + JavaScript，不依赖 Node、不依赖任何前端框架或构建工具。后端一个 Jar 同时提供 API 和静态页面，部署极简，也避免了前端工具链的供应链风险。

---

## 它能支撑什么

| 场景 | UniGate 的作用 |
|:---|:---|
| 个人开发者 | 一个 Key 用遍所有模型，Claude Code / Codex CLI 想换就换 |
| 小团队协作 | 每人独立密钥与配额，统一账单视角，调用全程可追溯 |
| 模型迁移评估 | 用模型映射把 `gpt-4o` 悄悄指向 DeepSeek，无需改动任何客户端配置即可对比效果 |
| 上游容灾 | 主渠道限流或宕机时自动切到备用渠道，业务不中断 |
| 安全合规 | 阻止 API Key、私钥、JWT 等敏感信息随提示词外泄，保留完整审计证据 |
| 私有化部署 | 数据不出内网，支持 MySQL / H2，可对接任意内网或公有云模型接口 |

---

## 快速开始

### 方式一：Docker Compose（推荐，生产可用）

```bash
git clone https://github.com/Gaoxiansheng/unigate.git
cd unigate

# 务必修改默认令牌和密码
export UNIGATE_ADMIN_TOKEN="your-32-char-admin-token"
export DB_PASSWORD="your-db-password"

docker compose up -d --build
```

访问 `http://服务器IP:8777`，数据库结构由 Flyway 自动迁移。

### 方式二：本地运行（H2 内存库，零配置）

要求 Java 17 + Maven 3.8+：

```bash
mvn spring-boot:run
```

浏览器打开 <http://localhost:8777>，用管理令牌登录（dev 默认：`dev-admin-token-change-me-1234567890abcdef`）。首次启动会种入 14 条安全规则和 1 个演示密钥。H2 为内存库，重启后数据清空。

### 三步接入

1. **登录管理台** —— 右上角填入管理令牌。
2. **新建渠道** —— 填写上游协议、Base URL、模型列表和 API Key。
3. **新建密钥** —— 生成 `sk-ug-*` 密钥，发给下游应用使用。

然后让客户端指向网关即可。

---

## 接入示例

同一套网关地址 `http://localhost:8777`，三种协议随意选：

**OpenAI Chat Completions**

```bash
curl http://localhost:8777/v1/chat/completions \
  -H "Authorization: Bearer sk-ug-你的密钥" \
  -H "Content-Type: application/json" \
  -d '{"model":"gpt-4o-mini","messages":[{"role":"user","content":"你好"}]}'
```

**Anthropic Messages**（Claude Code）

```bash
curl http://localhost:8777/v1/messages \
  -H "x-api-key: sk-ug-你的密钥" \
  -H "anthropic-version: 2023-06-01" \
  -H "Content-Type: application/json" \
  -d '{"model":"claude-sonnet-4","max_tokens":1024,"messages":[{"role":"user","content":"你好"}]}'
```

**OpenAI Responses**（Codex CLI）

```bash
curl http://localhost:8777/v1/responses \
  -H "Authorization: Bearer sk-ug-你的密钥" \
  -H "Content-Type: application/json" \
  -d '{"model":"gpt-4o-mini","input":"你好"}'
```

流式请求只需在请求体中加 `"stream": true`，响应即为标准 SSE。

---

## 技术栈

| 层 | 技术 |
|:---|:---|
| 后端 | Java 17、Spring Boot 3.3（Spring MVC + WebClient）、Spring JDBC |
| 数据库 | MySQL 8（生产）/ H2（开发），Flyway 自动迁移 |
| 前端 | 原生 HTML5 + CSS3 + JavaScript，无构建工具、无第三方框架 |
| 部署 | 可执行 Jar、Docker 多阶段构建、Docker Compose |

---

## 配置参考

所有配置均可通过环境变量覆盖（见 `application.yml`）：

| 变量 | 默认值 | 说明 |
|:---|:---|:---|
| `SERVER_PORT` | `8777` | HTTP 端口 |
| `UNIGATE_ADMIN_TOKEN` | dev 占位值 | 管理面令牌，生产必须 ≥32 字符 |
| `UNIGATE_MAX_ATTEMPTS` | `3` | 单请求最大渠道尝试次数 |
| `UNIGATE_STREAM_FAILOVER` | `true` | 流式是否失败切换 |
| `UNIGATE_AUDIT_ENABLED` | `true` | 是否启用安全审计 |
| `UNIGATE_AUDIT_STRATEGY` | `audit` | 全局默认策略 |
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | — | prod profile 的 MySQL 连接 |

**公网部署建议**：UniGate 本身只提供 HTTP。生产环境请在前置 Nginx / Caddy 终止 HTTPS 后反代到 8777 端口，并对管理面 `/api/admin/*` 增加访问限制，不要将管理接口裸露在公网。

---

## API 一览

**数据面**（需 `sk-ug-*` 密钥，Bearer 或 x-api-key）

- `POST /v1/chat/completions` — OpenAI Chat Completions（含 stream）
- `POST /v1/messages` — Anthropic Messages（含 stream）
- `POST /v1/responses` — OpenAI Responses
- `GET /v1/models` — 聚合所有启用渠道的模型
- `GET /health` — 健康检查

**管理面**（需 `Authorization: Bearer <ADMIN_TOKEN>`）

- `POST /api/admin/login`
- `GET/POST/PUT/DELETE /api/admin/channels` — 渠道与 Key 管理
- `GET/POST/DELETE /api/admin/keys` — 数据面密钥
- `GET/DELETE /api/admin/logs` — 审计日志检索与清理
- `GET/POST/PUT/DELETE /api/admin/rules` — 安全规则
- `GET /api/admin/settings` / `GET /api/admin/stats` — 设置与统计

---

## 开发验证

`scripts/mock_upstream.py` 是一个零依赖的 Python 模拟上游，支持三种上游协议与 SSE 流式输出，可用于本地验证协议转换、负载均衡与故障切换链路：

```bash
python scripts/mock_upstream.py          # 监听 127.0.0.1:9999
# 然后在管理台新建渠道，Base URL 填 http://127.0.0.1:9999/v1
```

---

## License

[MIT](LICENSE) — 可自由使用、修改与商用。
