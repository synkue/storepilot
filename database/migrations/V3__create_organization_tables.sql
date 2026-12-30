-- =====================================================================
-- V3: 组织门店模块 org_*  —— 部门、门店、仓库
-- =====================================================================

CREATE TABLE org_department (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  name        VARCHAR(60) NOT NULL,
  parent_id   BIGINT,
  sort        INT NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at  TIMESTAMPTZ
);
CREATE INDEX idx_org_department_tenant ON org_department(tenant_id) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_org_department_updated BEFORE UPDATE ON org_department FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE org_store (
  id              BIGSERIAL PRIMARY KEY,
  tenant_id       BIGINT NOT NULL,
  code            VARCHAR(40) NOT NULL,
  name            VARCHAR(100) NOT NULL,
  address         VARCHAR(255),
  phone           VARCHAR(20),
  manager_name    VARCHAR(60),
  business_hours  VARCHAR(80),
  status          VARCHAR(20) NOT NULL DEFAULT 'active', -- active | disabled
  is_main         BOOLEAN NOT NULL DEFAULT FALSE,
  opened_at       DATE,
  remark          VARCHAR(255),
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at      TIMESTAMPTZ,
  CONSTRAINT uk_org_store_tenant_code UNIQUE (tenant_id, code)
);
CREATE INDEX idx_org_store_tenant ON org_store(tenant_id) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_org_store_updated BEFORE UPDATE ON org_store FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();

CREATE TABLE org_warehouse (
  id          BIGSERIAL PRIMARY KEY,
  tenant_id   BIGINT NOT NULL,
  store_id    BIGINT NOT NULL REFERENCES org_store(id),
  code        VARCHAR(40) NOT NULL,
  name        VARCHAR(100) NOT NULL,
  type        VARCHAR(20) NOT NULL DEFAULT 'store', -- store | central
  status      VARCHAR(20) NOT NULL DEFAULT 'active',
  remark      VARCHAR(255),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at  TIMESTAMPTZ,
  CONSTRAINT uk_org_warehouse_tenant_code UNIQUE (tenant_id, code)
);
CREATE INDEX idx_org_warehouse_store ON org_warehouse(tenant_id, store_id) WHERE deleted_at IS NULL;
CREATE TRIGGER trg_org_warehouse_updated BEFORE UPDATE ON org_warehouse FOR EACH ROW EXECUTE FUNCTION sp_touch_updated_at();
