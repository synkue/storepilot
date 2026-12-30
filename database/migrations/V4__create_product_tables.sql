-- =====================================================================
-- V4: 商品模块 prod_*  —— 分类、品牌、SPU、SKU、条码
-- =====================================================================

CREATE TABLE prod_category (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  name        VARCHAR(60) NOT NULL,
  parent_id   BIGINT,
  code        VARCHAR(40),
  sort        INT NOT NULL DEFAULT 0,
  status      VARCHAR(20) NOT NULL DEFAULT 'active',
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at  TIMESTAMPTZ
);
CREATE INDEX idx_prod_category_tenant ON prod_category(tenant_id, parent_id) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_prod_category_updated BEFORE UPDATE ON prod_category FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE prod_brand (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  name        VARCHAR(60) NOT NULL,
  logo_url    VARCHAR(500),
  status      VARCHAR(20) NOT NULL DEFAULT 'active',
  remark      VARCHAR(255),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at  TIMESTAMPTZ,
  CONSTRAINT uk_prod_brand_tenant_name UNIQUE (tenant_id, name)
);
CREATE TRIGGER trg_prod_brand_updated BEFORE UPDATE ON prod_brand FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE prod_spu (
  id            BIGSERIAL PRIMARY KEY,
  tenant_id     BIGINT NOT NULL,
  code          VARCHAR(60) NOT NULL,
  name          VARCHAR(120) NOT NULL,
  category_id   BIGINT NOT NULL REFERENCES prod_category(id),
  brand_id      BIGINT REFERENCES prod_brand(id),
  unit          VARCHAR(20) NOT NULL DEFAULT '件',
  aux_unit      VARCHAR(20),
  unit_ratio    NUMERIC(12,3),
  description   TEXT,
  images        JSONB NOT NULL DEFAULT '[]'::jsonb,
  tax_rate      NUMERIC(5,2) NOT NULL DEFAULT 0,
  is_weighed    BOOLEAN NOT NULL DEFAULT FALSE,
  status        VARCHAR(20) NOT NULL DEFAULT 'active', -- active | inactive
  tags          JSONB NOT NULL DEFAULT '[]'::jsonb,
  created_by    BIGINT,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at    TIMESTAMPTZ,
  CONSTRAINT uk_prod_spu_tenant_code UNIQUE (tenant_id, code)
);
CREATE INDEX idx_prod_spu_tenant_cat ON prod_spu(tenant_id, category_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_prod_spu_tenant_name ON prod_spu(tenant_id, name);
CREATE TRIGGER trg_prod_spu_updated BEFORE UPDATE ON prod_spu FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE prod_sku (
  id                   BIGSERIAL PRIMARY KEY,
  tenant_id            BIGINT NOT NULL,
  spu_id               BIGINT NOT NULL REFERENCES prod_spu(id),
  code                 VARCHAR(60) NOT NULL,
  name                 VARCHAR(160) NOT NULL,
  specs                JSONB NOT NULL DEFAULT '[]'::jsonb,
  primary_barcode      VARCHAR(40),
  sale_price           NUMERIC(14,2) NOT NULL DEFAULT 0,
  purchase_price       NUMERIC(14,2) NOT NULL DEFAULT 0,
  member_price         NUMERIC(14,2),
  unit                 VARCHAR(20) NOT NULL DEFAULT '件',
  is_weighed           BOOLEAN NOT NULL DEFAULT FALSE,
  default_supplier_id  BIGINT,
  status               VARCHAR(20) NOT NULL DEFAULT 'active',
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at           TIMESTAMPTZ,
  CONSTRAINT uk_prod_sku_tenant_code UNIQUE (tenant_id, code)
);
CREATE INDEX idx_prod_sku_spu ON prod_sku(tenant_id, spu_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_prod_sku_barcode ON prod_sku(tenant_id, primary_barcode);
CREATE TRIGGER trg_prod_sku_updated BEFORE UPDATE ON prod_sku FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE prod_barcode (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  sku_id      BIGINT NOT NULL REFERENCES prod_sku(id) ON DELETE CASCADE,
  barcode     VARCHAR(40) NOT NULL,
  type        VARCHAR(20) NOT NULL DEFAULT 'custom', -- international | custom
  is_primary  BOOLEAN NOT NULL DEFAULT FALSE,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_prod_barcode_tenant_barcode UNIQUE (tenant_id, barcode)
);
CREATE INDEX idx_prod_barcode_sku ON prod_barcode(tenant_id, sku_id);
