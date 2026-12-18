-- UniGate 初始表结构（兼容 H2 MySQL 模式与 MySQL 8）

CREATE TABLE channels (
    id            VARCHAR(36) PRIMARY KEY,
    name          VARCHAR(128) NOT NULL,
    protocol      VARCHAR(32)  NOT NULL DEFAULT 'openai',
    base_url      VARCHAR(512) NOT NULL,
    models        TEXT,
    priority      INT          NOT NULL DEFAULT 0,
    weight        INT          NOT NULL DEFAULT 1,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    model_mapping TEXT,
    extra_headers TEXT,
    description   VARCHAR(512),
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE channel_keys (
    id          VARCHAR(36) PRIMARY KEY,
    channel_id  VARCHAR(36) NOT NULL,
    api_key     VARCHAR(1024) NOT NULL,
    weight      INT NOT NULL DEFAULT 1,
    enabled     BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_channel_keys_channel FOREIGN KEY (channel_id) REFERENCES channels(id) ON DELETE CASCADE
);
CREATE INDEX idx_channel_keys_channel ON channel_keys(channel_id);

CREATE TABLE api_keys (
    id          VARCHAR(36) PRIMARY KEY,
    name        VARCHAR(128) NOT NULL,
    token       VARCHAR(128) NOT NULL UNIQUE,
    quota       BIGINT NOT NULL DEFAULT -1,
    used        BIGINT NOT NULL DEFAULT 0,
    enabled     BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_api_keys_token ON api_keys(token);

CREATE TABLE request_logs (
    id            VARCHAR(36) PRIMARY KEY,
    trace_id      VARCHAR(64),
    api_key_id    VARCHAR(36),
    channel_id    VARCHAR(36),
    protocol      VARCHAR(32),
    model         VARCHAR(128),
    status        INT,
    latency_ms    BIGINT,
    prompt_tokens INT DEFAULT 0,
    completion_tokens INT DEFAULT 0,
    risk_level    VARCHAR(16),
    risk_detail   TEXT,
    request_body  TEXT,
    response_body TEXT,
    error         TEXT,
    created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_logs_created ON request_logs(created_at);
CREATE INDEX idx_logs_key ON request_logs(api_key_id);
CREATE INDEX idx_logs_channel ON request_logs(channel_id);

CREATE TABLE audit_rules (
    id          VARCHAR(36) PRIMARY KEY,
    name        VARCHAR(128) NOT NULL,
    category    VARCHAR(64),
    pattern     TEXT NOT NULL,
    severity    VARCHAR(16) NOT NULL DEFAULT 'medium',
    strategy    VARCHAR(16) NOT NULL DEFAULT 'audit',
    enabled     BOOLEAN NOT NULL DEFAULT TRUE,
    builtin     BOOLEAN NOT NULL DEFAULT FALSE,
    description VARCHAR(512),
    created_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE app_settings (
    setting_key   VARCHAR(128) PRIMARY KEY,
    setting_value TEXT,
    updated_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
