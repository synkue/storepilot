-- =====================================================================
-- V6: 库存模块 inv_*  —— 库存台账、流水、预警规则、盘点、调拨、报损报溢
-- =====================================================================

CREATE TABLE inv_stock (
  id            BIGSERIAL PRIMARY KEY,
  tenant_id     BIGINT NOT NULL,
  store_id      BIGINT NOT NULL,
  warehouse_id  BIGINT NOT NULL,
  sku_id        BIGINT NOT NULL,
  qty           NUMERIC(14,3) NOT NULL DEFAULT 0,
  locked_qty    NUMERIC(14,3) NOT NULL DEFAULT 0,
  avg_cost      NUMERIC(14,4) NOT NULL DEFAULT 0,
  total_cost    NUMERIC(18,4) NOT NULL DEFAULT 0,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  -- 说明：默认禁止负库存由应用层在行锁内校验；租户显式开启 allowNegativeStock 时允许负库存并写审计
  CONSTRAINT uk_inv_stock UNIQUE (tenant_id, warehouse_id, sku_id)
);
CREATE INDEX idx_inv_stock_tenant_sku ON inv_stock(tenant_id, sku_id);
CREATE INDEX idx_inv_stock_tenant_store ON inv_stock(tenant_id, store_id);
CREATE TRIGGER trg_inv_stock_updated BEFORE UPDATE ON inv_stock FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

-- 库存流水（只增不改不删）
CREATE TABLE inv_stock_log (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  store_id       BIGINT NOT NULL,
  warehouse_id   BIGINT NOT NULL,
  sku_id         BIGINT NOT NULL,
  biz_type       VARCHAR(30) NOT NULL,
  order_no       VARCHAR(60) NOT NULL,
  qty_before     NUMERIC(14,3) NOT NULL,
  change_qty     NUMERIC(14,3) NOT NULL,
  qty_after      NUMERIC(14,3) NOT NULL,
  unit_cost      NUMERIC(14,4) NOT NULL DEFAULT 0,
  amount         NUMERIC(16,4) NOT NULL DEFAULT 0,
  operator_id    BIGINT,
  operator_name  VARCHAR(60),
  remark         VARCHAR(255),
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_inv_log_tenant_sku_time ON inv_stock_log(tenant_id, sku_id, created_at DESC);
CREATE INDEX idx_inv_log_order ON inv_stock_log(tenant_id, order_no);
CREATE INDEX idx_inv_log_store_time ON inv_stock_log(tenant_id, store_id, created_at DESC);

CREATE TABLE inv_stock_rule (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  store_id    BIGINT NOT NULL,
  sku_id      BIGINT NOT NULL,
  min_qty     NUMERIC(14,3) NOT NULL DEFAULT 0,
  max_qty     NUMERIC(14,3),
  is_active   BOOLEAN NOT NULL DEFAULT TRUE,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_inv_stock_rule UNIQUE (tenant_id, store_id, sku_id)
);
CREATE TRIGGER trg_inv_stock_rule_updated BEFORE UPDATE ON inv_stock_rule FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE inv_stocktake (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  warehouse_id     BIGINT NOT NULL,
  stocktake_no     VARCHAR(40) NOT NULL,
  name             VARCHAR(100) NOT NULL,
  status           VARCHAR(20) NOT NULL DEFAULT 'counting', -- counting | pending_review | approved | rejected | cancelled
  remark           VARCHAR(300),
  created_by       BIGINT,
  created_by_name  VARCHAR(60),
  reviewed_by      BIGINT,
  reviewed_by_name VARCHAR(60),
  reviewed_at      TIMESTAMPTZ,
  review_remark    VARCHAR(300),
  completed_at     TIMESTAMPTZ,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_inv_stocktake_tenant_no UNIQUE (tenant_id, stocktake_no)
);
CREATE INDEX idx_inv_stocktake_tenant ON inv_stocktake(tenant_id, store_id, status);
CREATE TRIGGER trg_inv_stocktake_updated BEFORE UPDATE ON inv_stocktake FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE inv_stocktake_item (
  id           BIGSERIAL PRIMARY KEY,
  tenant_id    BIGINT NOT NULL,
  stocktake_id BIGINT NOT NULL REFERENCES inv_stocktake(id) ON DELETE CASCADE,
  sku_id       BIGINT NOT NULL,
  sku_code     VARCHAR(60) NOT NULL,
  sku_name     VARCHAR(160) NOT NULL,
  unit         VARCHAR(20),
  system_qty   NUMERIC(14,3) NOT NULL DEFAULT 0,
  actual_qty   NUMERIC(14,3),
  diff_qty     NUMERIC(14,3) NOT NULL DEFAULT 0,
  avg_cost     NUMERIC(14,4) NOT NULL DEFAULT 0,
  diff_amount  NUMERIC(16,2) NOT NULL DEFAULT 0,
  remark       VARCHAR(255),
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_inv_stocktake_item_st ON inv_stocktake_item(tenant_id, stocktake_id);

CREATE TABLE inv_transfer (
  id                 BIGSERIAL PRIMARY KEY,
  tenant_id          BIGINT NOT NULL,
  transfer_no        VARCHAR(40) NOT NULL,
  from_store_id      BIGINT NOT NULL,
  from_warehouse_id  BIGINT NOT NULL,
  to_store_id        BIGINT NOT NULL,
  to_warehouse_id    BIGINT NOT NULL,
  status             VARCHAR(20) NOT NULL DEFAULT 'pending', -- pending|approved|in_transit|completed|rejected|cancelled
  total_qty          NUMERIC(14,3) NOT NULL DEFAULT 0,
  total_amount       NUMERIC(16,2) NOT NULL DEFAULT 0,
  remark             VARCHAR(300),
  created_by         BIGINT,
  created_by_name    VARCHAR(60),
  approved_by        BIGINT,
  approved_by_name   VARCHAR(60),
  approved_at        TIMESTAMPTZ,
  reject_reason      VARCHAR(300),
  shipped_at         TIMESTAMPTZ,
  completed_at       TIMESTAMPTZ,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_inv_transfer_tenant_no UNIQUE (tenant_id, transfer_no)
);
CREATE INDEX idx_inv_transfer_tenant ON inv_transfer(tenant_id, from_store_id, status);
CREATE TRIGGER trg_inv_transfer_updated BEFORE UPDATE ON inv_transfer FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE inv_transfer_item (
  id           BIGSERIAL PRIMARY KEY,
  tenant_id    BIGINT NOT NULL,
  transfer_id  BIGINT NOT NULL REFERENCES inv_transfer(id) ON DELETE CASCADE,
  sku_id       BIGINT NOT NULL,
  sku_code     VARCHAR(60) NOT NULL,
  sku_name     VARCHAR(160) NOT NULL,
  unit         VARCHAR(20),
  qty          NUMERIC(14,3) NOT NULL,
  avg_cost     NUMERIC(14,4) NOT NULL DEFAULT 0,
  amount       NUMERIC(16,2) NOT NULL DEFAULT 0,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_inv_transfer_item_tr ON inv_transfer_item(tenant_id, transfer_id);

CREATE TABLE inv_adjustment (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  warehouse_id     BIGINT NOT NULL,
  adj_no           VARCHAR(40) NOT NULL,
  type             VARCHAR(10) NOT NULL, -- loss | profit
  status           VARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | approved | rejected | cancelled
  total_qty        NUMERIC(14,3) NOT NULL DEFAULT 0,
  total_amount     NUMERIC(16,2) NOT NULL DEFAULT 0,
  reason           VARCHAR(300),
  created_by       BIGINT,
  created_by_name  VARCHAR(60),
  approved_by      BIGINT,
  approved_by_name VARCHAR(60),
  approved_at      TIMESTAMPTZ,
  reject_reason    VARCHAR(300),
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_inv_adjustment_tenant_no UNIQUE (tenant_id, adj_no)
);
CREATE INDEX idx_inv_adjustment_tenant ON inv_adjustment(tenant_id, store_id, status);
CREATE TRIGGER trg_inv_adjustment_updated BEFORE UPDATE ON inv_adjustment FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE inv_adjustment_item (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  adjustment_id  BIGINT NOT NULL REFERENCES inv_adjustment(id) ON DELETE CASCADE,
  sku_id         BIGINT NOT NULL,
  sku_code       VARCHAR(60) NOT NULL,
  sku_name       VARCHAR(160) NOT NULL,
  qty            NUMERIC(14,3) NOT NULL,
  avg_cost       NUMERIC(14,4) NOT NULL DEFAULT 0,
  amount         NUMERIC(16,2) NOT NULL DEFAULT 0,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_inv_adjustment_item_adj ON inv_adjustment_item(tenant_id, adjustment_id);
