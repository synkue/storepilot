-- =====================================================================
-- V9: 报表 rpt_*、AI  ai_*、消息通知 ntf_*
-- =====================================================================

CREATE TABLE rpt_sales_daily (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  biz_date         DATE NOT NULL,
  order_count      INT NOT NULL DEFAULT 0,
  refund_count     INT NOT NULL DEFAULT 0,
  total_qty        NUMERIC(14,3) NOT NULL DEFAULT 0,
  total_amount     NUMERIC(14,2) NOT NULL DEFAULT 0,
  discount_amount  NUMERIC(14,2) NOT NULL DEFAULT 0,
  coupon_amount    NUMERIC(14,2) NOT NULL DEFAULT 0,
  points_amount    NUMERIC(14,2) NOT NULL DEFAULT 0,
  payable_amount   NUMERIC(14,2) NOT NULL DEFAULT 0,
  received_amount  NUMERIC(14,2) NOT NULL DEFAULT 0,
  refund_amount    NUMERIC(14,2) NOT NULL DEFAULT 0,
  cost_amount      NUMERIC(14,2) NOT NULL DEFAULT 0,
  gross_profit     NUMERIC(14,2) NOT NULL DEFAULT 0,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_rpt_sales_daily UNIQUE (tenant_id, store_id, biz_date)
);
CREATE INDEX idx_rpt_sales_daily_tenant_date ON rpt_sales_daily(tenant_id, biz_date);
CREATE TRIGGER trg_rpt_sales_daily_updated BEFORE UPDATE ON rpt_sales_daily FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE rpt_inventory_snapshot (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  store_id       BIGINT NOT NULL,
  snapshot_date  DATE NOT NULL,
  sku_count      INT NOT NULL DEFAULT 0,
  total_qty      NUMERIC(16,3) NOT NULL DEFAULT 0,
  total_cost     NUMERIC(18,2) NOT NULL DEFAULT 0,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_rpt_inv_snapshot UNIQUE (tenant_id, store_id, snapshot_date)
);

CREATE TABLE ai_forecast_task (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  sku_id           BIGINT NOT NULL,
  horizon_days     INT NOT NULL, -- 7 | 14 | 30
  status           VARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | running | success | failed | insufficient_data
  algorithm        VARCHAR(40) NOT NULL DEFAULT 'seasonal_wma',
  data_days        INT NOT NULL DEFAULT 0,
  mae              NUMERIC(12,4),
  mape             NUMERIC(8,2),
  result           JSONB,
  params           JSONB,
  error            VARCHAR(500),
  retry_count      INT NOT NULL DEFAULT 0,
  created_by       BIGINT,
  created_by_name  VARCHAR(60),
  started_at       TIMESTAMPTZ,
  finished_at      TIMESTAMPTZ,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_ai_forecast_tenant ON ai_forecast_task(tenant_id, status, created_at DESC);
CREATE TRIGGER trg_ai_forecast_task_updated BEFORE UPDATE ON ai_forecast_task FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE ai_recommendation (
  id                BIGSERIAL PRIMARY KEY,
  tenant_id         BIGINT NOT NULL,
  store_id          BIGINT NOT NULL,
  sku_id            BIGINT NOT NULL,
  type              VARCHAR(20) NOT NULL, -- replenish | slow_moving
  title             VARCHAR(160) NOT NULL,
  suggest_qty       NUMERIC(14,3) NOT NULL DEFAULT 0,
  current_qty       NUMERIC(14,3) NOT NULL DEFAULT 0,
  avg_daily_sales   NUMERIC(14,3) NOT NULL DEFAULT 0,
  days_of_supply    NUMERIC(10,1),
  stock_amount      NUMERIC(16,2) NOT NULL DEFAULT 0,
  reason            TEXT NOT NULL,
  confidence        NUMERIC(5,2) NOT NULL DEFAULT 0,
  score             NUMERIC(12,2) NOT NULL DEFAULT 0,
  status            VARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | accepted | dismissed | superseded
  meta              JSONB,
  batch_no          VARCHAR(40),
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_ai_reco_tenant ON ai_recommendation(tenant_id, type, status, store_id);
CREATE TRIGGER trg_ai_recommendation_updated BEFORE UPDATE ON ai_recommendation FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE ai_query_log (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  user_id          BIGINT,
  user_name        VARCHAR(60),
  question         TEXT NOT NULL,
  intent           VARCHAR(40),
  params           JSONB,
  answer           TEXT,
  data_sources     JSONB,
  mode             VARCHAR(20) NOT NULL DEFAULT 'rule', -- rule | ai
  model            VARCHAR(60),
  prompt_tokens    INT NOT NULL DEFAULT 0,
  completion_tokens INT NOT NULL DEFAULT 0,
  cost             NUMERIC(12,6) NOT NULL DEFAULT 0,
  latency_ms       INT NOT NULL DEFAULT 0,
  status           VARCHAR(20) NOT NULL DEFAULT 'success', -- success | failed
  error            VARCHAR(300),
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_ai_query_log_tenant ON ai_query_log(tenant_id, created_at DESC);

CREATE TABLE ntf_template (
  id           BIGSERIAL PRIMARY KEY,
  tenant_id    BIGINT,
  code         VARCHAR(50) NOT NULL,
  name         VARCHAR(80) NOT NULL,
  channel      VARCHAR(20) NOT NULL DEFAULT 'in_app',
  title_tpl    VARCHAR(200) NOT NULL,
  content_tpl  TEXT NOT NULL,
  is_active    BOOLEAN NOT NULL DEFAULT TRUE,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_ntf_template_code UNIQUE (code)
);
CREATE TRIGGER trg_ntf_template_updated BEFORE UPDATE ON ntf_template FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE ntf_message (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  store_id    BIGINT,
  user_id     BIGINT NOT NULL,
  type        VARCHAR(30) NOT NULL,
  title       VARCHAR(160) NOT NULL,
  content     VARCHAR(500) NOT NULL,
  ref_type    VARCHAR(30),
  ref_id      BIGINT,
  is_read     BOOLEAN NOT NULL DEFAULT FALSE,
  read_at     TIMESTAMPTZ,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_ntf_message_user ON ntf_message(tenant_id, user_id, is_read, created_at DESC);
