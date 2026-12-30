-- =====================================================================
-- V10: 行级安全（RLS）纵深防御
-- ---------------------------------------------------------------------
-- 策略：所有包含 tenant_id 的业务表启用 RLS，应用角色 storepilot_app
-- 仅能看到 tenant_id = current_setting('app.tenant_id') 的行；
-- 平台/迁移任务可显式 set_config('app.bypass_rls','on',true) 跳过（需审计）。
-- 注意：表 owner（如 postgres）默认绕过 RLS；生产环境建议使用 storepilot_app
-- 作为应用连接角色，并在每个事务开始时执行
--   SELECT set_config('app.tenant_id', :tenantId, true);
-- 应用层仍然对每个查询做租户校验，RLS 仅作为第二道防线。
-- =====================================================================

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'storepilot_app') THEN
    CREATE ROLE storepilot_app NOLOGIN;
  END IF;
END $$;

DO $$
DECLARE
  t RECORD;
BEGIN
  FOR t IN
    SELECT c.table_name
    FROM information_schema.columns c
    JOIN information_schema.tables tb
      ON tb.table_schema = c.table_schema AND tb.table_name = c.table_name
    WHERE c.table_schema = 'public'
      AND c.column_name = 'tenant_id'
      AND tb.table_type = 'BASE TABLE'
  LOOP
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', t.table_name);
    EXECUTE format('DROP POLICY IF EXISTS tenant_isolation ON public.%I', t.table_name);
    EXECUTE format($f$
      CREATE POLICY tenant_isolation ON public.%I
      USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::bigint
      )
      WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::bigint
      )
    $f$, t.table_name);
  END LOOP;
END $$;

GRANT USAGE ON SCHEMA public TO storepilot_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO storepilot_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO storepilot_app;
-- 审计日志与库存流水不允许应用角色物理删除
REVOKE DELETE ON aud_operation_log, inv_stock_log, fin_payment_record, mbr_points_log, mbr_balance_log FROM storepilot_app;
