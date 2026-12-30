-- =====================================================================
-- V2: 租户模块 tnt_*  —— 套餐、租户、订阅
-- =====================================================================

CREATE TABLE tnt_plan (
  id             BIGSERIAL PRIMARY KEY,
  code           VARCHAR(40)  NOT NULL,
  name           VARCHAR(60)  NOT NULL,
  description    VARCHAR(300),
  price_monthly  NUMERIC(12,2) NOT NULL DEFAULT 0,
  price_yearly   NUMERIC(12,2) NOT NULL DEFAULT 0,
  trial_days     INT          NOT NULL DEFAULT 14,
  max_stores     INT          NOT NULL DEFAULT 1,
  max_users      INT          NOT NULL DEFAULT 5,
  features       JSONB        NOT NULL DEFAULT '[]'::jsonb,
  is_active      BOOLEAN      NOT NULL DEFAULT TRUE,
  sort           INT          NOT NULL DEFAULT 0,
  created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_tnt_plan_code UNIQUE (code)
);
CREATE TRIGGER trg_tnt_plan_updated BEFORE UPDATE ON tnt_plan FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE tnt_tenant (
  id              BIGSERIAL PRIMARY KEY,
  code            VARCHAR(40)  NOT NULL,
  name            VARCHAR(100) NOT NULL,
  industry        VARCHAR(40),
  contact_name    VARCHAR(60),
  contact_phone   VARCHAR(20),
  contact_email   VARCHAR(100),
  status          VARCHAR(20)  NOT NULL DEFAULT 'trial', -- trial | active | suspended | expired
  plan_id         BIGINT REFERENCES tnt_plan(id),
  plan_expires_at TIMESTAMPTZ,
  trial_ends_at   TIMESTAMPTZ,
  remark          VARCHAR(500),
  created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
  deleted_at      TIMESTAMPTZ,
  CONSTRAINT uk_tnt_tenant_code UNIQUE (code)
);
CREATE INDEX idx_tnt_tenant_status ON tnt_tenant(status) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_tnt_tenant_updated BEFORE UPDATE ON tnt_tenant FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE tnt_subscription (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL REFERENCES tnt_tenant(id),
  plan_id          BIGINT NOT NULL REFERENCES tnt_plan(id),
  status           VARCHAR(20) NOT NULL DEFAULT 'active', -- active | expired | cancelled
  start_at         TIMESTAMPTZ NOT NULL,
  end_at           TIMESTAMPTZ NOT NULL,
  amount           NUMERIC(12,2) NOT NULL DEFAULT 0,
  payment_status   VARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | offline_paid | waived
  payment_channel  VARCHAR(30),
  remark           VARCHAR(300),
  created_by       BIGINT,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_tnt_subscription_tenant ON tnt_subscription(tenant_id, created_at DESC);
CREATE TRIGGER trg_tnt_subscription_updated BEFORE UPDATE ON tnt_subscription FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();
