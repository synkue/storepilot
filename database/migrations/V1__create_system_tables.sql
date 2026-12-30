-- =====================================================================
-- V1: 系统管理模块  sys_*  与审计  aud_*
-- 命名规范：系统模块统一 sys_ 前缀，审计 aud_ 前缀
-- =====================================================================

CREATE OR REPLACE FUNCTION sp_touch_updated_at() RETURNS TRIGGER AS $$
BEGIN
  NEW.updated_at = now();
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- 权限点（全局字典表）
CREATE TABLE sys_permission (
  id          BIGSERIAL PRIMARY KEY,
  code        VARCHAR(80)  NOT NULL,
  name        VARCHAR(80)  NOT NULL,
  module      VARCHAR(40)  NOT NULL,
  type        VARCHAR(20)  NOT NULL DEFAULT 'menu',
  sort        INT          NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_sys_permission_code UNIQUE (code)
);
COMMENT ON TABLE sys_permission IS '全局权限点字典';

-- 角色（租户级）
CREATE TABLE sys_role (
  id           BIGSERIAL PRIMARY KEY,
  tenant_id    BIGINT       NOT NULL,
  code         VARCHAR(40)  NOT NULL,
  name         VARCHAR(60)  NOT NULL,
  description  VARCHAR(200),
  data_scope   VARCHAR(20)  NOT NULL DEFAULT 'all', -- all=全部门店 assigned=授权门店 self=仅本人
  is_system    BOOLEAN      NOT NULL DEFAULT FALSE,
  created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  deleted_at   TIMESTAMPTZ,
  CONSTRAINT uk_sys_role_tenant_code UNIQUE (tenant_id, code)
);
CREATE INDEX idx_sys_role_tenant ON sys_role(tenant_id) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_sys_role_updated BEFORE UPDATE ON sys_role FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE sys_role_permission (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  role_id        BIGINT NOT NULL REFERENCES sys_role(id) ON DELETE CASCADE,
  permission_id  BIGINT NOT NULL REFERENCES sys_permission(id) ON DELETE CASCADE,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_sys_role_permission UNIQUE (role_id, permission_id)
);
CREATE INDEX idx_sys_role_perm_tenant ON sys_role_permission(tenant_id, role_id);

-- 用户（平台运营人员 tenant_id 为空）
CREATE TABLE sys_user (
  id                    BIGSERIAL PRIMARY KEY,
  tenant_id             BIGINT,
  username              VARCHAR(60)  NOT NULL,
  password_hash         VARCHAR(100) NOT NULL,
  name                  VARCHAR(60)  NOT NULL,
  phone                 VARCHAR(20),
  email                 VARCHAR(100),
  avatar                VARCHAR(255),
  status                VARCHAR(20)  NOT NULL DEFAULT 'active', -- active | disabled
  is_platform_admin     BOOLEAN      NOT NULL DEFAULT FALSE,
  must_change_password  BOOLEAN      NOT NULL DEFAULT FALSE,
  token_version         INT          NOT NULL DEFAULT 0,
  failed_login_count    INT          NOT NULL DEFAULT 0,
  locked_until          TIMESTAMPTZ,
  last_login_at         TIMESTAMPTZ,
  last_login_ip         VARCHAR(64),
  remark                VARCHAR(255),
  created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
  deleted_at            TIMESTAMPTZ,
  CONSTRAINT uk_sys_user_username UNIQUE (username),
  CONSTRAINT uk_sys_user_tenant_phone UNIQUE (tenant_id, phone)
);
CREATE INDEX idx_sys_user_tenant ON sys_user(tenant_id) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_sys_user_updated BEFORE UPDATE ON sys_user FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE sys_user_role (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  user_id     BIGINT NOT NULL REFERENCES sys_user(id) ON DELETE CASCADE,
  role_id     BIGINT NOT NULL REFERENCES sys_role(id) ON DELETE CASCADE,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_sys_user_role UNIQUE (user_id, role_id)
);
CREATE INDEX idx_sys_user_role_tenant ON sys_user_role(tenant_id, user_id);

CREATE TABLE sys_user_store (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  user_id     BIGINT NOT NULL REFERENCES sys_user(id) ON DELETE CASCADE,
  store_id    BIGINT NOT NULL,
  is_default  BOOLEAN NOT NULL DEFAULT FALSE,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_sys_user_store UNIQUE (user_id, store_id)
);
CREATE INDEX idx_sys_user_store_tenant ON sys_user_store(tenant_id, user_id);

CREATE TABLE sys_login_log (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT,
  user_id     BIGINT,
  username    VARCHAR(60) NOT NULL,
  success     BOOLEAN NOT NULL,
  message     VARCHAR(200),
  ip          VARCHAR(64),
  user_agent  VARCHAR(300),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_login_log_tenant_time ON sys_login_log(tenant_id, created_at DESC);

CREATE TABLE sys_config (
  id            BIGSERIAL PRIMARY KEY,
  tenant_id     BIGINT NOT NULL,
  config_key    VARCHAR(80) NOT NULL,
  config_value  TEXT,
  remark        VARCHAR(200),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_sys_config_tenant_key UNIQUE (tenant_id, config_key)
);
CREATE TRIGGER trg_sys_config_updated BEFORE UPDATE ON sys_config FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE sys_file (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT,
  original_name  VARCHAR(255) NOT NULL,
  stored_name    VARCHAR(255) NOT NULL,
  url            VARCHAR(500) NOT NULL,
  mime_type      VARCHAR(100),
  size_bytes     BIGINT,
  biz_type       VARCHAR(40),
  uploaded_by    BIGINT,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_file_tenant ON sys_file(tenant_id, created_at DESC);

-- 审计日志（不物理删除）
CREATE TABLE aud_operation_log (
  id           BIGSERIAL PRIMARY KEY,
  tenant_id    BIGINT,
  store_id     BIGINT,
  user_id      BIGINT,
  username     VARCHAR(60),
  module       VARCHAR(40),
  action       VARCHAR(80),
  summary      VARCHAR(500),
  method       VARCHAR(10),
  path         VARCHAR(255),
  target_type  VARCHAR(40),
  target_id    VARCHAR(64),
  detail       TEXT,
  ip           VARCHAR(64),
  success      BOOLEAN NOT NULL DEFAULT TRUE,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_aud_log_tenant_time ON aud_operation_log(tenant_id, created_at DESC);
CREATE INDEX idx_aud_log_user ON aud_operation_log(user_id, created_at DESC);
