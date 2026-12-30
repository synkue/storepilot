-- =====================================================================
-- V8: 会员 mbr_* 与营销 mkt_*
-- =====================================================================

CREATE TABLE mbr_level (
  id           BIGSERIAL PRIMARY KEY,
  tenant_id    BIGINT NOT NULL,
  name         VARCHAR(40) NOT NULL,
  min_points   INT NOT NULL DEFAULT 0,
  discount     NUMERIC(4,2) NOT NULL DEFAULT 1.00, -- 1.00=无折扣，0.95=95折
  points_rate  NUMERIC(6,2) NOT NULL DEFAULT 1.00, -- 每消费 1 元获得积分
  is_default   BOOLEAN NOT NULL DEFAULT FALSE,
  sort         INT NOT NULL DEFAULT 0,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_mbr_level_tenant_name UNIQUE (tenant_id, name)
);
CREATE TRIGGER trg_mbr_level_updated BEFORE UPDATE ON mbr_level FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE mbr_member (
  id                   BIGSERIAL PRIMARY KEY,
  tenant_id            BIGINT NOT NULL,
  member_no            VARCHAR(30) NOT NULL,
  name                 VARCHAR(60) NOT NULL,
  phone                VARCHAR(20) NOT NULL,
  gender               VARCHAR(10) NOT NULL DEFAULT 'unknown', -- male | female | unknown
  birthday             DATE,
  level_id             BIGINT NOT NULL REFERENCES mbr_level(id),
  points               INT NOT NULL DEFAULT 0,
  balance              NUMERIC(14,2) NOT NULL DEFAULT 0,
  total_consumed       NUMERIC(14,2) NOT NULL DEFAULT 0,
  order_count          INT NOT NULL DEFAULT 0,
  last_visit_at        TIMESTAMPTZ,
  tags                 JSONB NOT NULL DEFAULT '[]'::jsonb,
  remark               VARCHAR(255),
  status               VARCHAR(20) NOT NULL DEFAULT 'active', -- active | disabled
  registered_store_id  BIGINT,
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at           TIMESTAMPTZ,
  CONSTRAINT uk_mbr_member_tenant_phone UNIQUE (tenant_id, phone),
  CONSTRAINT uk_mbr_member_tenant_no UNIQUE (tenant_id, member_no)
);
CREATE INDEX idx_mbr_member_tenant_name ON mbr_member(tenant_id, name);
CREATE TRIGGER trg_mbr_member_updated BEFORE UPDATE ON mbr_member FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE mbr_points_log (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  member_id      BIGINT NOT NULL REFERENCES mbr_member(id),
  type           VARCHAR(20) NOT NULL, -- earn | redeem | adjust | expire | revoke
  points         INT NOT NULL, -- 带符号变动值
  before_points  INT NOT NULL,
  after_points   INT NOT NULL,
  order_id       BIGINT,
  refund_id      BIGINT,
  remark         VARCHAR(255),
  operator_id    BIGINT,
  operator_name  VARCHAR(60),
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_mbr_points_log_member ON mbr_points_log(tenant_id, member_id, created_at DESC);

CREATE TABLE mbr_balance_log (
  id              BIGSERIAL PRIMARY KEY,
  tenant_id       BIGINT NOT NULL,
  member_id       BIGINT NOT NULL REFERENCES mbr_member(id),
  type            VARCHAR(20) NOT NULL, -- recharge | consume | refund | adjust
  amount          NUMERIC(14,2) NOT NULL, -- 带符号变动值
  before_balance  NUMERIC(14,2) NOT NULL,
  after_balance   NUMERIC(14,2) NOT NULL,
  order_id        BIGINT,
  remark          VARCHAR(255),
  operator_id     BIGINT,
  operator_name   VARCHAR(60),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_mbr_balance_log_member ON mbr_balance_log(tenant_id, member_id, created_at DESC);

CREATE TABLE mkt_coupon (
  id                BIGSERIAL PRIMARY KEY,
  tenant_id         BIGINT NOT NULL,
  name              VARCHAR(80) NOT NULL,
  type              VARCHAR(20) NOT NULL, -- cash(满减券) | discount(折扣券)
  face_value        NUMERIC(10,2) NOT NULL, -- cash: 减免金额；discount: 折扣率(0.10~0.99)
  min_amount        NUMERIC(14,2) NOT NULL DEFAULT 0,
  total_qty         INT NOT NULL,
  issued_qty        INT NOT NULL DEFAULT 0,
  used_qty          INT NOT NULL DEFAULT 0,
  per_member_limit  INT NOT NULL DEFAULT 1,
  valid_from        TIMESTAMPTZ NOT NULL,
  valid_to          TIMESTAMPTZ NOT NULL,
  scope_type        VARCHAR(20) NOT NULL DEFAULT 'all', -- all | category | product
  scope_ids         JSONB NOT NULL DEFAULT '[]'::jsonb,
  status            VARCHAR(20) NOT NULL DEFAULT 'active', -- active | inactive
  description       VARCHAR(255),
  created_by        BIGINT,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at        TIMESTAMPTZ
);
CREATE INDEX idx_mkt_coupon_tenant ON mkt_coupon(tenant_id, status) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_mkt_coupon_updated BEFORE UPDATE ON mkt_coupon FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE mkt_coupon_grant (
  id            BIGSERIAL PRIMARY KEY,
  tenant_id     BIGINT NOT NULL,
  coupon_id     BIGINT NOT NULL REFERENCES mkt_coupon(id),
  member_id     BIGINT NOT NULL,
  member_name   VARCHAR(60),
  member_phone  VARCHAR(20),
  code          VARCHAR(30) NOT NULL,
  status        VARCHAR(20) NOT NULL DEFAULT 'unused', -- unused | used | revoked | expired
  received_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  expire_at     TIMESTAMPTZ NOT NULL,
  used_at       TIMESTAMPTZ,
  order_id      BIGINT,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_mkt_coupon_grant_code UNIQUE (tenant_id, code)
);
CREATE INDEX idx_mkt_grant_member ON mkt_coupon_grant(tenant_id, member_id, status);
CREATE INDEX idx_mkt_grant_coupon ON mkt_coupon_grant(tenant_id, coupon_id);
CREATE TRIGGER trg_mkt_coupon_grant_updated BEFORE UPDATE ON mkt_coupon_grant FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE mkt_promotion (
  id              BIGSERIAL PRIMARY KEY,
  tenant_id       BIGINT NOT NULL,
  name            VARCHAR(80) NOT NULL,
  type            VARCHAR(30) NOT NULL, -- full_reduce | order_discount | category_discount | product_discount
  threshold_amount NUMERIC(14,2) NOT NULL DEFAULT 0,
  discount_amount NUMERIC(14,2) NOT NULL DEFAULT 0,
  discount_rate   NUMERIC(4,2), -- 0.85=85折
  scope_type      VARCHAR(20) NOT NULL DEFAULT 'all',
  scope_ids       JSONB NOT NULL DEFAULT '[]'::jsonb,
  start_at        TIMESTAMPTZ NOT NULL,
  end_at          TIMESTAMPTZ NOT NULL,
  status          VARCHAR(20) NOT NULL DEFAULT 'active', -- active | inactive
  priority        INT NOT NULL DEFAULT 0,
  member_only     BOOLEAN NOT NULL DEFAULT FALSE,
  remark          VARCHAR(255),
  created_by      BIGINT,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at      TIMESTAMPTZ
);
CREATE INDEX idx_mkt_promotion_tenant ON mkt_promotion(tenant_id, status, start_at, end_at) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_mkt_promotion_updated BEFORE UPDATE ON mkt_promotion FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();
