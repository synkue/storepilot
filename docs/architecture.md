# StorePilot 架构与模块设计说明

本文档说明 StorePilot 后端、前端与数据库的分层结构、关键业务规则与实现约束，配合根目录 [README.md](../README.md) 阅读。

## 1. 总体架构

```
浏览器（PC / H5）
   │  HTTP JSON（JWT Bearer）
   ▼
Nginx（生产，static + /api 与 /uploads 反向代理）或 Vite dev server（开发，代理到 3000）
   ▼
Spring Boot 3.3.5（/api/v1）
   ├─ SecurityFilterChain + JwtAuthFilter      认证、CORS、无状态会话
   ├─ PermissionAspect（@RequirePermission）    权限点校验
   ├─ AuditAspect（@Audit）                     操作审计落库
   ├─ Controller → Service → Mapper             MyBatis-Plus
   ├─ @Transactional                            业务事务与行锁
   └─ GlobalExceptionHandler                    统一错误响应
   ▼
PostgreSQL（Flyway V1..V11） + Redis（可选）
```

统一响应结构 `ApiResponse<T>`：`{ code, message, data, timestamp }`，成功 `code=0`；分页返回 `PageResult<T>`（`list/total/page/size`）。

异常映射（`BizException` → `GlobalExceptionHandler`）：

| 类型 | HTTP 状态 | 说明 |
| --- | --- | --- |
| `badRequest` | 400 | 参数/业务格式错误，如条码格式非法、现金不足 |
| `unauthorized` / 令牌失效 | 401 | 未登录或登录已失效，旧令牌被拒 |
| `forbidden` | 403 | 缺少权限点（`无权限执行该操作（需要权限：xxx）`）或越权门店（`无权访问该门店数据`） |
| `notFound` | 404 | 订单/商品/单据不存在，或跨租户不可见资源 |
| `conflict` | 409 | 幂等键复用、状态冲突、唯一性冲突等 |
| `business` | 422 | 业务规则不满足，如支付合计与应收不一致、超额退款、库存不足、优惠券失效 |
| 基础设施不足 | 503 | Redis 严格模式下缓存服务不可用（业务码 `50300`） |

## 2. 后端分层与模块

包根：`com.storepilot`。

| 包 | 职责 |
| --- | --- |
| `common.api` | `ApiResponse`、`PageQuery`、`PageResult` 统一出参与分页 |
| `common.security` | `SecurityConfig`（过滤链、CORS、白名单）、`JwtService`、`JwtAuthFilter`、`LoginUser`、`AuthContext`（线程内当前用户）、`AuthUserService`（用户状态/令牌版本与租户缓存）、`PermissionAspect`/`RequirePermission`、`RequirePlatformAdmin`、`StoreScopeService`（门店数据范围）、`Audit`/`AuditAspect`/`AuditRecorder` |
| `common.redis` | `RedisService`：封装缓存与计数，支持 `memory` 降级（进程内 ConcurrentHashMap 实现）与 `strict` 模式（直接抛 503） |
| `common.health` | `HealthController`：`/api/v1/health` 返回数据库连接、Flyway 版本、Redis 状态与降级模式 |
| `common.exception` | `BizException` 与 `GlobalExceptionHandler` |
| `common.util` | `OrderNoGenerator`（业务单号）、`CsvUtil`（导出）、`JsonUtil`、`NumUtil`（金额计算工具） |
| `modules.auth` | 登录、登出、修改密码、当前用户信息、菜单权限；登录失败计数与锁定、登录日志 |
| `modules.tenant` | 平台端：租户 CRUD/状态/续费、套餐、平台概览与审计；租户端：当前租户信息、订阅信息；`TenantService` 内置角色模板与默认会员等级初始化 |
| `modules.org` | 门店、仓库、员工（账号/角色/授权门店/重置密码/禁用）、角色与权限分配 |
| `modules.product` | 分类树、品牌、SPU/SKU、条码、图片、上下架、CSV 导出 |
| `modules.purchase` | 供应商、采购单及审批状态机、收货单（部分收货/超收校验/幂等）、采购退货 |
| `modules.inventory` | 库存查询与流水、预警规则、盘点、调拨、报损报溢；`InventoryService` 封装库存增减、移动加权平均与行锁 |
| `modules.sales` | POS 预估价与结算、挂单、销售订单、支付记录、退款、交班；`PricingService` 负责折扣/促销/优惠券定价，`SaleService` 负责结算与退款事务 |
| `modules.member` | 会员档案、等级、积分与储值流水、充值 |
| `modules.marketing` | 优惠券、发券/撤销、促销活动 |
| `modules.report` | 经营看板、各类报表查询、CSV 导出、`fin_daily_summary` 重建 |
| `modules.ai` | 补货建议、销量预测任务、自然语言问数及日志；规则模式与外部模型适配 |
| `modules.notification` | 站内消息、未读计数、模板渲染 |
| `modules.system` | 文件上传、登录日志、操作审计日志、租户设置 |
| `seed` | `SeedService`：演示数据初始化（`--storepilot.seed=true` 运行后退出） |

### 2.1 一次请求的处理链路

1. `JwtAuthFilter` 解析 Bearer 令牌 → 校验签名与过期 → 通过 `AuthUserService` 加载用户（含禁用状态、令牌版本、角色权限、门店范围）→ 写入 `AuthContext` 与 `SecurityContext`。
2. `PermissionAspect` 拦截 `@RequirePermission` 方法，校验 `LoginUser.permissions`（`*` 表示租户管理员全量权限）；`@RequirePlatformAdmin` 校验平台管理员身份。
3. Controller 接收 DTO（Bean Validation 校验入参），调用 Service。
4. Service 在 `@Transactional` 内完成租户条件查询、状态校验、库存/财务变更；需要时通过 `StoreScopeService` 校验请求中的 `storeId` 是否在当前用户授权门店内。
5. `AuditAspect` 在方法成功后记录关键操作（操作人、租户、模块、动作、目标、摘要、IP）。
6. 异常由 `GlobalExceptionHandler` 转为统一错误响应。

### 2.2 认证与会话失效

- 密码使用 BCrypt 存储；登录成功签发 JWT（默认 12 小时）。
- 登录失败次数与锁定时间持久化在 `sys_user`（锁定后返回明确提示）；`AuthService.login` **刻意不加事务注解**，确保失败计数与登录日志在抛出异常时不会被回滚，否则锁定逻辑会失效。登录接口另有基于 Redis 的 IP 维度频控计数（30 次 / 5 分钟）。
- 修改密码、管理员重置密码、禁用账号会更新用户令牌版本/启用状态并驱逐 `AuthUserService` 中的用户缓存，使旧令牌在下一次请求即被拒绝（401）。
- 新建/编辑/删除门店后会驱逐租户缓存，使在线用户的授权门店列表即时生效。

### 2.3 多租户隔离与门店范围

- **应用层（主防线）**：所有租户业务表带 `tenant_id`，Service 层的查询、更新、删除均附带 `tenant_id = 当前用户租户`；按 ID 查询其他租户资源返回 404/403；写操作校验目标记录归属。
- **平台管理员**：仅访问 `/api/v1/platform/**` 等平台接口，使用 `sys_user` 中平台标识与 `@RequirePlatformAdmin` 校验，不进入租户业务接口。
- **门店范围**：`sys_user_store` 维护员工与门店的授权关系；`StoreScopeService` 在库存、订单、看板、报表、盘点、调拨等接口校验 `storeId`；用户数据范围分 `all`（全部门店）、`assigned`（授权门店）、`self`（默认/本人门店）。列表接口在越权门店时返回空结果或 403，明细与写操作严格 403。
- **数据库层（可选加固）**：`V10` 为所有含 `tenant_id` 的表启用 RLS 策略，策略表达式为 `app.bypass_rls = 'on' OR tenant_id = current_setting('app.tenant_id')`；同时对 `aud_operation_log`、`inv_stock_log`、`fin_payment_record`、`mbr_points_log`、`mbr_balance_log` 撤销了 `storepilot_app` 的 DELETE 权限。注意：RLS 对表所有者（默认 `postgres`）不生效，且当前应用未设置 `app.tenant_id` 会话变量，因此该策略在默认配置下不会拦截查询，仅在改用受限角色 `storepilot_app` 并按事务设置会话变量后生效。

## 3. 数据模型概览

数据库结构完全由 `database/migrations/V1..V11` 定义，主要表分组如下：

| 迁移 | 领域 | 主要表 |
| --- | --- | --- |
| V1 | 系统与认证 | `sys_user`、`sys_role`、`sys_permission`、`sys_role_permission`、`sys_user_role`、`sys_user_store`、`sys_config`、`sys_file`、`sys_login_log` |
| V2 | 平台与租户 | `tnt_tenant`、`tnt_plan`、`tnt_subscription` |
| V3 | 组织 | `org_store`、`org_warehouse`、`org_department` |
| V4 | 商品 | `prod_category`、`prod_brand`、`prod_spu`、`prod_sku`、`prod_barcode` |
| V5 | 采购 | `pur_supplier`、`pur_order`/`pur_order_item`、`pur_receipt`/`pur_receipt_item`、`pur_return`/`pur_return_item` |
| V6 | 库存 | `inv_stock`、`inv_stock_log`、`inv_stock_rule`、`inv_stocktake`/`inv_stocktake_item`、`inv_transfer`/`inv_transfer_item`、`inv_adjustment`/`inv_adjustment_item` |
| V7 | 销售与财务 | `sale_order`/`sale_order_item`、`sale_payment`、`sale_refund`/`sale_refund_item`/`sale_refund_payment`、`sale_hold`、`sale_shift`、`fin_payment_record`、`fin_daily_summary` |
| V8 | 会员与营销 | `mbr_member`、`mbr_level`、`mbr_points_log`、`mbr_balance_log`、`mkt_coupon`、`mkt_coupon_grant`、`mkt_promotion` |
| V9 | 报表、AI、通知与审计 | `rpt_inventory_snapshot`、`rpt_sales_daily`、`ai_recommendation`、`ai_forecast_task`、`ai_query_log`、`ntf_template`、`ntf_message`、`aud_operation_log` |
| V10 | 行级安全 | RLS 策略、`storepilot_app` 角色与权限 |
| V11 | 参考数据 | 24 个权限点、3 个套餐（basic/pro/enterprise）、通知模板 |

通用约定：主键自增 `bigint`；租户表含 `tenant_id`；逻辑删除使用 `deleted_at`（MyBatis-Plus 全局配置）；金额 `numeric(12,2)`，成本/数量保留高精度；时间字段使用 `timestamp`，统计时区 `Asia/Shanghai`。

## 4. 关键业务流程

### 4.1 采购收货（幂等与部分收货）

1. 采购单状态：`draft → pending → approved → partial/completed`（或 `rejected/cancelled`）。
2. 仅 `approved`/`partial` 状态允许收货；每次收货生成 `pur_receipt` 及明细。
3. 收货请求携带幂等键（存于收货单）。同一幂等键重复提交直接返回已有结果；**相同幂等键但关联不同请求内容**返回 409。已完成的采购单再次收货被拒绝。
4. 收货数量不得超过「订购数量 − 已收数量」（超收校验）；支持本次只收一部分，全部收完自动置为 `completed`，否则 `partial`。
5. 每条收货明细在事务内更新 `inv_stock`（数量与移动加权平均成本）并写入 `inv_stock_log`，库存流水可追溯到收货单号。

### 4.2 POS 结算（防超卖与账实一致）

1. 价格预览（`POST /pos/price-preview`）：根据会员等级折扣、促销、优惠券计算原价、优惠、应收，不改变数据。
2. 结算（`POST /pos/checkout`）：
   - 校验 `clientRequestId` 幂等键，重复请求返回原订单；
   - 校验班次，未开班则自动开班；
   - 事务内按商品顺序 `SELECT ... FOR UPDATE` 锁定 `inv_stock` 行，校验可用库存（禁止负库存），按当前移动加权平均成本结转账面成本；
   - 支付记录合计必须等于应收金额，否则 422；现金支付要求实收 ≥ 支付额并计算找零，否则 400；
   - 优惠券通过 `status='unused'` 条件更新核销，并发下仅一笔成功；
   - 写入订单、订单明细、支付记录、`fin_payment_record`、库存流水、积分流水与储值流水；任何一步失败整体回滚。
3. 并发保护：库存行锁 + 条件更新保证 N 个并发结算中最多售出库存数量，其余返回库存不足，订单/明细/流水数量严格一致。

### 4.3 退款

1. 支持按订单整单或部分明细退款，累计退款金额不能超过订单实收（超额 422）。
2. 退款可指定 `restock=true/false`：`true` 恢复库存并生成入库流水，按退款明细成本冲回销售成本；`false` 仅退款不恢复库存。
3. 退款单记录退款金额、退款成本、退款支付方式与状态；请求同样带幂等键防重复退款。
4. 报表按 `sale_refund.created_at` 将退款金额与退款成本冲减到退款发生日。

### 4.4 盘点 / 调拨 / 报损报溢

- 状态机：盘点 `counting → pending_review → approved/rejected/cancelled`；调拨 `pending → approved → shipped → received`（或 `rejected/cancelled`）；报损报溢 `pending → approved → rejected/cancelled`。
- 提交动作与审批动作分离：创建/录入需要 `inventory:manage`，审批需要 `inventory:approve`（或租户管理员），越权岗位（如收银员）返回 403。
- 盘点审批通过后按「实盘 − 账面」生成盈亏调整并写入库存流水；调拨发货扣减调出仓、收货增加调入仓，均由 `InventoryService` 统一处理成本与流水。
- H5 端复用同一组接口，`StocktakeController` 的权限与门店范围校验与 PC 端完全一致。

### 4.5 报表计算

- 日聚合：`buildDaily(storeId, from, to)` 按 `sale_order.biz_date` 聚合区间内订单的 `payable_amount` 与订单明细 `cost_amount`；再按 `sale_refund.created_at` 位于区间的退款汇总 `amount` 与 `cost_amount` 做冲减。
- 指标：`grossProfit = payable − refund − (orderCost − refundCost)`；`grossMargin = grossProfit × 100 / (payable − refund)`（分母为 0 时返回 0）；`avgOrderValue = payable / orderCount`；看板 `todaySales = 今日 payable − 今日 refund`。
- `fin_daily_summary` 可由 `POST /api/v1/reports/rebuild` 重建，字段包含 `order_count`、`payable_amount`、`refund_amount`、`gross_profit` 等；验收测试 s10 验证了实时计算、日汇总表、看板与重建结果一致。
- 导出（`GET /api/v1/reports/export` 等）走同一套租户与门店范围过滤，CSV 由 `CsvUtil` 输出。

### 4.6 AI 智能经营中心

- **补货建议**：基于近 N 天销量、日均销量、当前库存与预警值计算建议采购量，可采纳并生成采购草稿，或忽略。
- **销量预测**：创建异步任务（`ai_forecast_task`），按商品历史销量做趋势/均值预测，任务完成后发送站内消息；未配置外部模型时全部使用规则与统计方法。
- **自然语言问数**：将常见经营问题映射为受租户/门店约束的查询（销售额、销量排行、库存预警等），返回结构化结果与解释，并写入 `ai_query_log`；若配置了 `AI_*` 环境变量，可调用 OpenAI 兼容接口增强理解，但所有数据查询仍经过受控查询层，不接受模型直接生成 SQL 执行。

### 4.7 Redis 降级

`RedisService` 根据 `storepilot.redis.fallback` 切换行为：

| 模式 | Redis 正常 | Redis 不可用 |
| --- | --- | --- |
| `memory`（默认） | 使用 Redis | 自动切换进程内内存实现；健康检查 `redis.degraded=true`、整体 `DEGRADED`；业务可用 |
| `strict` | 使用 Redis | 健康检查仍返回 200/`UP`（`redis.degraded=true`、`fallbackMode=strict`），但依赖 Redis 的能力（如登录 IP 频控）直接抛 503（业务码 `50300`），不降级、不脏写 |

`/actuator/health` 关闭了 Redis 健康指示器（`management.health.redis.enabled=false`），保证容器编排层不会因缓存短暂波动重启后端；业务级状态统一看 `/api/v1/health`。测试中通过 `FailingRedisConfig` 注入始终失败的 `StringRedisTemplate` 覆盖两种模式。

## 5. 前端结构

### 5.1 PC 管理端（`web/admin`）

- `src/api/`：按业务域封装的 axios 请求，统一注入 `Authorization`，401 时清理登录态并跳转登录页。
- `src/stores/`：Pinia（认证与用户信息、权限、当前门店等）。
- `src/router/index.ts`：路由表带 `meta.perm`、`meta.platform`、`meta.group`；全局前置守卫处理登录态、权限不足跳 `/403`、平台管理员与租户用户的首页分流（平台管理员进入 `/platform`）。
- `src/layouts/`：侧边菜单按权限点过滤；顶部提供租户/门店切换、消息未读、个人信息与修改密码。
- `src/views/`：`Dashboard`、`pos/`、`product/`、`inventory/`、`purchase/`、`sales/`、`member/`、`marketing/`、`report/`、`ai/`、`system/`、`platform/`。
- UI：Element Plus + ECharts；表格/表单封装减少重复代码；金额统一以元展示、精确运算由后端完成。

### 5.2 H5 移动端（`web/h5`）

- 轻量无 UI 框架，按移动端 390px 设计，底部 5 个 Tab：看板、库存、盘点、审批、我的。
- `src/api/` 与 admin 类似，令牌存储独立（同源不同端口，localStorage 隔离）。
- 扫码：优先调用浏览器能力，无摄像头或无权限时自动回退为手工输入条码。
- 盘点详情页支持录入实盘数并提交复核；审批页按当前用户权限展示可操作单据。

### 5.3 演示账号快捷登录与安全

两个登录页仅在 `import.meta.env.DEV && VITE_DEMO_PASSWORD` 同时满足时渲染“演示账号”按钮，密码由开发脚本从 `SEED_DEMO_PASSWORD` 注入到 dev server 进程，不写入源码、不进入 `npm run build` 产物。

## 6. 测试策略

- 测试使用真实 PostgreSQL（`storepilot_test`）与真实 Flyway 迁移，不 mock 数据库；`TestSupport` 在 Spring 上下文启动前重置 `public` schema，并强制校验库名以 `_test` 结尾。
- 通过 `@SpringBootTest(RANDOM_PORT)` + JDK `HttpClient` 走完整 HTTP 链路（过滤器、权限切面、事务、异常映射），贴近真实调用。
- `AcceptanceTest` 的 12 个场景按 `@Order` 顺序执行，复用同一 Spring 上下文，各场景尽量创建独立商品/门店，避免相互污染；每个场景结束前断言关键余额与流水条数。
- `RedisStrictTest` 复用 `FailingRedisConfig`，验证 `strict` 模式与 `memory` 模式的差异。
- 测试库数据在下次运行前会被重新清空；seed 在测试上下文内调用 `SeedService.seedAll()` 生成租户与账号（若租户表为空）。

## 7. 部署拓扑（Docker Compose）

```
postgres:16-alpine ──┐
redis:7-alpine ──────┼──► backend（Spring Boot 3000，非 root，/app/uploads 卷）
                     │        ▲
                     │        │ /api、/uploads（Nginx 反向代理）
                     └──► admin（Nginx 80 → 宿主 8080）
                          h5    （Nginx 80 → 宿主 8081）
seed（profile: seed，一次性任务，执行后退出）
```

- 后端镜像采用多阶段构建：`maven:3.9-eclipse-temurin-21` 编译（需要构建上下文包含 `database/migrations`），`eclipse-temurin:21-jre` 运行。
- 前端镜像先 `npm ci`/`npm install` 构建静态资源，再由 `nginx:1.27-alpine` 提供服务；`nginx.conf` 配置 SPA 回退与代理。
- Compose 中 `DB_PASSWORD`、`REDIS_PASSWORD`、`JWT_SECRET` 使用必填校验（`:?`），未设置时拒绝启动。
- 本交付环境未安装 Docker CLI，因此 Compose 与镜像构建未在本机实测；本地验证采用 jar + Vite dev server 的方式。

## 8. 已知边界与扩展点

- 真实支付渠道、对象存储、短信/邮件推送、多币种、小票打印硬件均未接入，接口层预留了扩展位置（支付记录已区分支付方式与渠道、文件统一走 `FileController`、通知模板独立表）。
- RLS 如需在生产启用，应创建受限数据库账号（`storepilot_app` 成员）作为应用连接用户，并在事务切面中为每个租户事务设置 `app.tenant_id` 与必要时显式 `app.bypass_rls`，同时补充集成测试。
- 报表当前以实时聚合为主，日汇总表可按需重建；数据量增大后可改为定时任务增量刷新并使用 `rpt_sales_daily`、`rpt_inventory_snapshot`。
