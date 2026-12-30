-- =====================================================================
-- V7: 销售收银 sale_* 与财务 fin_*
-- =====================================================================

CREATE TABLE sale_order (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  warehouse_id     BIGINT NOT NULL,
  order_no         VARCHAR(40) NOT NULL,
  cashier_id       BIGINT NOT NULL,
  cashier_name     VARCHAR(60) NOT NULL,
  shift_id         BIGINT,
  member_id        BIGINT,
  member_name      VARCHAR(60),
  member_phone     VARCHAR(20),
  status           VARCHAR(20) NOT NULL DEFAULT 'paid', -- paid | partially_refunded | refunded
  total_qty        NUMERIC(14,3) NOT NULL DEFAULT 0,
  total_amount     NUMERIC(14,2) NOT NULL DEFAULT 0, -- 商品原价合计
  discount_amount  NUMERIC(14,2) NOT NULL DEFAULT 0, -- 促销/会员/整单优惠
  coupon_amount    NUMERIC(14,2) NOT NULL DEFAULT 0, -- 优惠券抵扣
  points_amount    NUMERIC(14,2) NOT NULL DEFAULT 0, -- 积分抵扣金额
  payable_amount   NUMERIC(14,2) NOT NULL DEFAULT 0, -- 应收 = 原价 - 各类优惠
  received_amount  NUMERIC(14,2) NOT NULL DEFAULT 0, -- 实收（支付合计）
  change_amount    NUMERIC(14,2) NOT NULL DEFAULT 0, -- 找零
  refunded_amount  NUMERIC(14,2) NOT NULL DEFAULT 0, -- 已退款金额
  points_earned    INT NOT NULL DEFAULT 0,
  points_used      INT NOT NULL DEFAULT 0,
  pricing_detail   JSONB,
  biz_date         DATE NOT NULL,
  remark           VARCHAR(255),
  client_request_id VARCHAR(80),
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_sale_order_tenant_no UNIQUE (tenant_id, order_no),
  CONSTRAINT uk_sale_order_client_req UNIQUE (tenant_id, client_request_id)
);
CREATE INDEX idx_sale_order_tenant_store_time ON sale_order(tenant_id, store_id, created_at DESC);
CREATE INDEX idx_sale_order_tenant_bizdate ON sale_order(tenant_id, biz_date);
CREATE INDEX idx_sale_order_tenant_member ON sale_order(tenant_id, member_id, created_at DESC);
CREATE INDEX idx_sale_order_shift ON sale_order(tenant_id, shift_id);
CREATE TRIGGER trg_sale_order_updated BEFORE UPDATE ON sale_order FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE sale_order_item (
  id                 BIGSERIAL PRIMARY KEY,
  tenant_id          BIGINT NOT NULL,
  order_id           BIGINT NOT NULL REFERENCES sale_order(id) ON DELETE CASCADE,
  sku_id             BIGINT NOT NULL,
  sku_code           VARCHAR(60) NOT NULL,
  sku_name           VARCHAR(160) NOT NULL,
  unit               VARCHAR(20),
  barcode            VARCHAR(40),
  qty                NUMERIC(14,3) NOT NULL,
  list_price         NUMERIC(14,2) NOT NULL, -- 原单价（快照）
  list_amount        NUMERIC(14,2) NOT NULL, -- 原价金额
  sale_price         NUMERIC(14,4) NOT NULL, -- 最终成交单价（payable/qty）
  discount_amount    NUMERIC(14,2) NOT NULL DEFAULT 0, -- 单项+分摊的促销/会员/整单优惠
  coupon_amount      NUMERIC(14,2) NOT NULL DEFAULT 0, -- 分摊的优惠券
  payable_amount     NUMERIC(14,2) NOT NULL, -- 行应收（已扣所有优惠）
  unit_cost          NUMERIC(14,4) NOT NULL DEFAULT 0,
  cost_amount        NUMERIC(14,2) NOT NULL DEFAULT 0,
  refunded_qty       NUMERIC(14,3) NOT NULL DEFAULT 0,
  refunded_amount    NUMERIC(14,2) NOT NULL DEFAULT 0,
  promotion_snapshot JSONB,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_sale_order_item_order ON sale_order_item(tenant_id, order_id);
CREATE INDEX idx_sale_order_item_sku ON sale_order_item(tenant_id, sku_id);

CREATE TABLE sale_payment (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  order_id         BIGINT NOT NULL REFERENCES sale_order(id) ON DELETE CASCADE,
  method           VARCHAR(20) NOT NULL, -- cash | wechat | alipay | bank_card | balance
  method_name      VARCHAR(40) NOT NULL,
  amount           NUMERIC(14,2) NOT NULL, -- 计入订单的支付金额
  tendered_amount  NUMERIC(14,2) NOT NULL DEFAULT 0, -- 现金实收面额
  change_amount    NUMERIC(14,2) NOT NULL DEFAULT 0,
  status           VARCHAR(20) NOT NULL DEFAULT 'success', -- success | partially_refunded | refunded
  refunded_amount  NUMERIC(14,2) NOT NULL DEFAULT 0,
  channel_mode     VARCHAR(20) NOT NULL DEFAULT 'offline_record', -- 线下记账，未接入线上支付渠道
  transaction_no   VARCHAR(64),
  paid_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_sale_payment_order ON sale_payment(tenant_id, order_id);

CREATE TABLE sale_refund (
  id                BIGSERIAL PRIMARY KEY,
  tenant_id         BIGINT NOT NULL,
  store_id          BIGINT NOT NULL,
  order_id          BIGINT NOT NULL REFERENCES sale_order(id),
  refund_no         VARCHAR(40) NOT NULL,
  type              VARCHAR(10) NOT NULL, -- full | partial
  amount            NUMERIC(14,2) NOT NULL,
  cost_amount       NUMERIC(14,2) NOT NULL DEFAULT 0,
  reason            VARCHAR(255),
  restock           BOOLEAN NOT NULL DEFAULT TRUE,
  status            VARCHAR(20) NOT NULL DEFAULT 'completed',
  operator_id       BIGINT,
  operator_name     VARCHAR(60),
  client_request_id VARCHAR(80),
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_sale_refund_tenant_no UNIQUE (tenant_id, refund_no),
  CONSTRAINT uk_sale_refund_client_req UNIQUE (tenant_id, client_request_id)
);
CREATE INDEX idx_sale_refund_order ON sale_refund(tenant_id, order_id);
CREATE INDEX idx_sale_refund_tenant_time ON sale_refund(tenant_id, store_id, created_at DESC);

CREATE TABLE sale_refund_item (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  refund_id      BIGINT NOT NULL REFERENCES sale_refund(id) ON DELETE CASCADE,
  order_item_id  BIGINT NOT NULL,
  sku_id         BIGINT NOT NULL,
  sku_code       VARCHAR(60) NOT NULL,
  sku_name       VARCHAR(160) NOT NULL,
  qty            NUMERIC(14,3) NOT NULL,
  amount         NUMERIC(14,2) NOT NULL,
  cost_amount    NUMERIC(14,2) NOT NULL DEFAULT 0,
  restock        BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE INDEX idx_sale_refund_item_refund ON sale_refund_item(tenant_id, refund_id);

CREATE TABLE sale_refund_payment (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  refund_id   BIGINT NOT NULL REFERENCES sale_refund(id) ON DELETE CASCADE,
  payment_id  BIGINT NOT NULL,
  method      VARCHAR(20) NOT NULL,
  method_name VARCHAR(40) NOT NULL,
  amount      NUMERIC(14,2) NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_sale_refund_payment_refund ON sale_refund_payment(tenant_id, refund_id);

CREATE TABLE sale_hold (
  id            BIGSERIAL PRIMARY KEY,
  tenant_id     BIGINT NOT NULL,
  store_id      BIGINT NOT NULL,
  hold_no       VARCHAR(40) NOT NULL,
  cashier_id    BIGINT NOT NULL,
  cashier_name  VARCHAR(60) NOT NULL,
  member_id     BIGINT,
  member_name   VARCHAR(60),
  member_phone  VARCHAR(20),
  items         JSONB NOT NULL,
  remark        VARCHAR(255),
  status        VARCHAR(20) NOT NULL DEFAULT 'held', -- held | resumed | cancelled
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  resumed_at    TIMESTAMPTZ,
  CONSTRAINT uk_sale_hold_tenant_no UNIQUE (tenant_id, hold_no)
);
CREATE INDEX idx_sale_hold_tenant_store ON sale_hold(tenant_id, store_id, status);
CREATE TRIGGER trg_sale_hold_updated BEFORE UPDATE ON sale_hold FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE sale_shift (
  id              BIGSERIAL PRIMARY KEY,
  tenant_id       BIGINT NOT NULL,
  store_id        BIGINT NOT NULL,
  shift_no        VARCHAR(40) NOT NULL,
  cashier_id      BIGINT NOT NULL,
  cashier_name    VARCHAR(60) NOT NULL,
  status          VARCHAR(20) NOT NULL DEFAULT 'open', -- open | closed
  opening_cash    NUMERIC(14,2) NOT NULL DEFAULT 0,
  started_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  ended_at        TIMESTAMPTZ,
  order_count     INT NOT NULL DEFAULT 0,
  sales_amount    NUMERIC(14,2) NOT NULL DEFAULT 0,
  refund_amount   NUMERIC(14,2) NOT NULL DEFAULT 0,
  refund_count    INT NOT NULL DEFAULT 0,
  cash_sales      NUMERIC(14,2) NOT NULL DEFAULT 0,
  cash_refund     NUMERIC(14,2) NOT NULL DEFAULT 0,
  expected_cash   NUMERIC(14,2) NOT NULL DEFAULT 0,
  actual_cash     NUMERIC(14,2),
  cash_diff       NUMERIC(14,2),
  remark          VARCHAR(255),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_sale_shift_tenant_no UNIQUE (tenant_id, shift_no)
);
CREATE INDEX idx_sale_shift_tenant_store ON sale_shift(tenant_id, store_id, status);
CREATE TRIGGER trg_sale_shift_updated BEFORE UPDATE ON sale_shift FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

-- 财务：支付流水（只增不改）
CREATE TABLE fin_payment_record (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  store_id       BIGINT NOT NULL,
  biz_no         VARCHAR(50) NOT NULL,
  biz_type       VARCHAR(20) NOT NULL, -- sale | refund | recharge
  method         VARCHAR(20) NOT NULL,
  method_name    VARCHAR(40) NOT NULL,
  direction      VARCHAR(10) NOT NULL, -- in | out
  amount         NUMERIC(14,2) NOT NULL,
  operator_id    BIGINT,
  operator_name  VARCHAR(60),
  remark         VARCHAR(255),
  occurred_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_fin_payment_tenant_store_time ON fin_payment_record(tenant_id, store_id, occurred_at DESC);
CREATE INDEX idx_fin_payment_biz ON fin_payment_record(tenant_id, biz_no);

-- 财务：日结汇总（可由原始单据重建）
CREATE TABLE fin_daily_summary (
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
  cash_amount      NUMERIC(14,2) NOT NULL DEFAULT 0,
  digital_amount   NUMERIC(14,2) NOT NULL DEFAULT 0,
  member_count     INT NOT NULL DEFAULT 0,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_fin_daily_summary UNIQUE (tenant_id, store_id, biz_date)
);
CREATE TRIGGER trg_fin_daily_summary_updated BEFORE UPDATE ON fin_daily_summary FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();
