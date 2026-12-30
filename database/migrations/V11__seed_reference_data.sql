-- =====================================================================
-- V11: 平台参考数据（权限点、套餐、通知模板）
-- =====================================================================

INSERT INTO sys_permission (code, name, module, type, sort) VALUES
  ('dashboard:view', '查看经营看板', 'dashboard', 'menu', 10),
  ('product:view', '查看商品', 'product', 'menu', 20),
  ('product:manage', '管理商品与分类', 'product', 'button', 21),
  ('purchase:view', '查看采购与供应商', 'purchase', 'menu', 30),
  ('purchase:manage', '创建/编辑采购单与供应商', 'purchase', 'button', 31),
  ('purchase:approve', '审批采购单与采购退货', 'purchase', 'button', 32),
  ('inventory:view', '查看库存', 'inventory', 'menu', 40),
  ('inventory:manage', '库存调整/盘点/调拨操作', 'inventory', 'button', 41),
  ('inventory:approve', '审批盘点/调拨/报损报溢', 'inventory', 'button', 42),
  ('pos:use', '使用 POS 收银', 'pos', 'menu', 50),
  ('sale:view', '查看销售订单与退款', 'sale', 'menu', 60),
  ('sale:refund', '执行退款', 'sale', 'button', 61),
  ('sale:shift', '交班与日结', 'sale', 'button', 62),
  ('member:view', '查看会员', 'member', 'menu', 70),
  ('member:manage', '管理会员/等级/积分/储值', 'member', 'button', 71),
  ('marketing:view', '查看营销', 'marketing', 'menu', 80),
  ('marketing:manage', '管理优惠券与促销', 'marketing', 'button', 81),
  ('report:view', '查看经营报表', 'report', 'menu', 90),
  ('ai:use', '使用 AI 智能经营中心', 'ai', 'menu', 100),
  ('staff:view', '查看员工与角色', 'staff', 'menu', 110),
  ('staff:manage', '管理员工与角色', 'staff', 'button', 111),
  ('store:manage', '管理门店与仓库', 'store', 'menu', 120),
  ('audit:view', '查看操作审计日志', 'audit', 'menu', 130),
  ('setting:manage', '租户设置与订阅信息', 'setting', 'menu', 140)
ON CONFLICT (code) DO NOTHING;

INSERT INTO tnt_plan (code, name, description, price_monthly, price_yearly, trial_days, max_stores, max_users, features, sort) VALUES
  ('basic', '基础版', '适合单店或起步阶段的小型零售门店', 199.00, 1990.00, 14, 1, 5,
   '["商品管理","采购与库存","POS 收银","会员基础","基础报表"]'::jsonb, 1),
  ('pro', '专业版', '适合多门店连锁经营，支持调拨、营销与 AI 经营分析', 499.00, 4990.00, 14, 5, 30,
   '["基础版全部功能","多门店与调拨","会员营销与优惠券","经营报表","AI 智能经营中心"]'::jsonb, 2),
  ('enterprise', '旗舰版', '适合区域连锁品牌，更高门店与员工上限及专属服务', 1299.00, 12990.00, 30, 50, 500,
   '["专业版全部功能","50 家门店","500 员工","开放 API","专属客户成功服务"]'::jsonb, 3)
ON CONFLICT (code) DO NOTHING;

INSERT INTO ntf_template (tenant_id, code, name, channel, title_tpl, content_tpl) VALUES
  (NULL, 'stock_warning', '库存预警', 'in_app', '库存预警：{skuName}', '门店「{storeName}」商品 {skuName} 当前库存 {qty}，低于预警值 {minQty}，请及时补货。'),
  (NULL, 'approval_pending', '待审批提醒', 'in_app', '新的待审批单据：{bizType}', '{operatorName} 提交了{bizType} {bizNo}，请及时处理。'),
  (NULL, 'approval_result', '审批结果', 'in_app', '{bizType} {bizNo} 已{result}', '您提交的{bizType} {bizNo} 已{result}，审批人：{reviewer}。'),
  (NULL, 'forecast_done', '销量预测完成', 'in_app', '销量预测任务已完成', 'SKU 预测（{skuName} / {storeName}，未来 {horizon} 天）已完成，请前往 AI 智能经营中心查看。'),
  (NULL, 'forecast_failed', '销量预测失败', 'in_app', '销量预测任务失败', 'SKU 预测（{skuName} / {storeName}）执行失败：{error}')
ON CONFLICT (code) DO NOTHING;
