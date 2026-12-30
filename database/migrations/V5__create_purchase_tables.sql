-- =====================================================================
-- V5: 采购模块 pur_*  —— 供应商、采购订单、收货单、采购退货
-- =====================================================================

CREATE TABLE pur_supplier (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  code             VARCHAR(40) NOT NULL,
  name             VARCHAR(100) NOT NULL,
  contact_name     VARCHAR(60),
  phone            VARCHAR(30),
  email            VARCHAR(100),
  address          VARCHAR(255),
  bank_name        VARCHAR(100),
  bank_account     VARCHAR(60),
  tax_no           VARCHAR(40),
  settlement_type  VARCHAR(20) NOT NULL DEFAULT 'monthly', -- cash | weekly | monthly
  status           VARCHAR(20) NOT NULL DEFAULT 'active',
  remark           VARCHAR(255),
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at       TIMESTAMPTZ,
  CONSTRAINT uk_pur_supplier_tenant_code UNIQUE (tenant_id, code)
);
CREATE INDEX idx_pur_supplier_tenant_name ON pur_supplier(tenant_id, name);
CREATE TRIGGER trg_pur_supplier_updated BEFORE UPDATE ON pur_supplier FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE pur_order (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  warehouse_id     BIGINT NOT NULL,
  order_no         VARCHAR(40) NOT NULL,
  supplier_id      BIGINT NOT NULL REFERENCES pur_supplier(id),
  status           VARCHAR(20) NOT NULL DEFAULT 'draft', -- draft|pending|approved|rejected|receiving|completed|cancelled
  total_qty        NUMERIC(14,3) NOT NULL DEFAULT 0,
  total_amount     NUMERIC(14,2) NOT NULL DEFAULT 0,
  remark           VARCHAR(500),
  source           VARCHAR(20) NOT NULL DEFAULT 'manual', -- manual | ai_replenish
  created_by       BIGINT,
  created_by_name  VARCHAR(60),
  submitted_at     TIMESTAMPTZ,
  approved_by      BIGINT,
  approved_by_name VARCHAR(60),
  approved_at      TIMESTAMPTZ,
  reject_reason    VARCHAR(300),
  completed_at     TIMESTAMPTZ,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at       TIMESTAMPTZ,
  CONSTRAINT uk_pur_order_tenant_no UNIQUE (tenant_id, order_no)
);
CREATE INDEX idx_pur_order_tenant_store ON pur_order(tenant_id, store_id, status);
CREATE INDEX idx_pur_order_tenant_time ON pur_order(tenant_id, created_at DESC);
CREATE TRIGGER trg_pur_order_updated BEFORE UPDATE ON pur_order FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE pur_order_item (
  id            BIGSERIAL PRIMARY KEY,
  tenant_id     BIGINT NOT NULL,
  order_id      BIGINT NOT NULL REFERENCES pur_order(id) ON DELETE CASCADE,
  sku_id        BIGINT NOT NULL,
  sku_code      VARCHAR(60) NOT NULL,
  sku_name      VARCHAR(160) NOT NULL,
  unit          VARCHAR(20),
  qty           NUMERIC(14,3) NOT NULL,
  received_qty  NUMERIC(14,3) NOT NULL DEFAULT 0,
  unit_cost     NUMERIC(14,4) NOT NULL,
  amount        NUMERIC(16,2) NOT NULL,
  remark        VARCHAR(255),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_pur_order_item_order ON pur_order_item(tenant_id, order_id);

CREATE TABLE pur_receipt (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  warehouse_id     BIGINT NOT NULL,
  order_id         BIGINT NOT NULL REFERENCES pur_order(id),
  receipt_no       VARCHAR(40) NOT NULL,
  received_by      BIGINT,
  received_by_name VARCHAR(60),
  received_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  total_qty        NUMERIC(14,3) NOT NULL DEFAULT 0,
  total_amount     NUMERIC(16,2) NOT NULL DEFAULT 0,
  remark           VARCHAR(300),
  idempotency_key  VARCHAR(100) NOT NULL,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_pur_receipt_tenant_no UNIQUE (tenant_id, receipt_no),
  CONSTRAINT uk_pur_receipt_idem UNIQUE (tenant_id, idempotency_key)
);
CREATE INDEX idx_pur_receipt_order ON pur_receipt(tenant_id, order_id);
CREATE INDEX idx_pur_receipt_tenant_time ON pur_receipt(tenant_id, received_at DESC);

CREATE TABLE pur_receipt_item (
  id             BIGSERIAL PRIMARY KEY,
  tenant_id      BIGINT NOT NULL,
  receipt_id     BIGINT NOT NULL REFERENCES pur_receipt(id) ON DELETE CASCADE,
  order_item_id  BIGINT NOT NULL,
  sku_id         BIGINT NOT NULL,
  sku_code       VARCHAR(60) NOT NULL,
  sku_name       VARCHAR(160) NOT NULL,
  qty            NUMERIC(14,3) NOT NULL,
  unit_cost      NUMERIC(14,4) NOT NULL,
  amount         NUMERIC(16,2) NOT NULL
);
CREATE INDEX idx_pur_receipt_item_receipt ON pur_receipt_item(tenant_id, receipt_id);

CREATE TABLE pur_return (
  id               BIGSERIAL PRIMARY KEY,
  tenant_id        BIGINT NOT NULL,
  store_id         BIGINT NOT NULL,
  warehouse_id     BIGINT NOT NULL,
  supplier_id      BIGINT NOT NULL REFERENCES pur_supplier(id),
  order_id         BIGINT REFERENCES pur_order(id),
  return_no        VARCHAR(40) NOT NULL,
  status           VARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | completed | rejected | cancelled
  total_qty        NUMERIC(14,3) NOT NULL DEFAULT 0,
  total_amount     NUMERIC(16,2) NOT NULL DEFAULT 0,
  reason           VARCHAR(300),
  created_by       BIGINT,
  created_by_name  VARCHAR(60),
  approved_by      BIGINT,
  approved_by_name VARCHAR(60),
  approved_at      TIMESTAMPTZ,
  reject_reason    VARCHAR(300),
  completed_at     TIMESTAMPTZ,
  created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_pur_return_tenant_no UNIQUE (tenant_id, return_no)
);
CREATE INDEX idx_pur_return_tenant ON pur_return(tenant_id, store_id, status);
CREATE TRIGGER trg_pur_return_updated BEFORE UPDATE ON pur_return FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE pur_return_item (
  id           BIGSERIAL PRIMARY KEY,
  tenant_id    BIGINT NOT NULL,
  return_id    BIGINT NOT NULL REFERENCES pur_return(id) ON DELETE CASCADE,
  sku_id       BIGINT NOT NULL,
  sku_code     VARCHAR(60) NOT NULL,
  sku_name     VARCHAR(160) NOT NULL,
  qty          NUMERIC(14,3) NOT NULL,
  unit_cost    NUMERIC(14,4) NOT NULL,
  amount       NUMERIC(16,2) NOT NULL
);
CREATE INDEX idx_pur_return_item_return ON pur_return_item(tenant_id, return_id);
