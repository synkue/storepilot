# StorePilot 店航 · 智能门店经营管理平台

StorePilot（店航）是一套面向连锁零售门店的多租户 SaaS 经营管理平台，覆盖「商品建档 → 采购入库 → 库存管理 → POS 收银 → 会员营销 → 经营报表 → AI 经营分析」的完整业务闭环，并配套面向店长/库管/收银员的 H5 移动工作台与面向平台运营方的租户管理后台。

项目由三部分组成：

- **后端 API**：Java 21 + Spring Boot 3.3.5 + MyBatis-Plus + PostgreSQL + Redis + Flyway，统一前缀 `/api/v1`。
- **PC 管理端**：Vue 3 + TypeScript + Vite + Element Plus + Pinia + ECharts，面向租户管理员/店长/收银员与平台管理员。
- **H5 移动端**：Vue 3 + TypeScript + Vite，面向门店一线员工的库存查询、扫码、盘点与移动审批。

> 本文档涉及的所有演示账号、截图与数据仅用于本地开发与验收演示，**不得用于生产环境**。首次登录后请立即修改密码。

---

## 1. 核心价值

| 角色 | 核心价值 |
| --- | --- |
| 连锁零售商户 | 一套系统管理多门店、多仓库；租户数据严格隔离，按门店授权分级管控 |
| 门店店长 | 实时看板、库存预警、盘点/调拨/报损审批、经营报表与毛利分析 |
| 收银员 | 快速 POS 收银（多商品、会员、优惠券、组合支付、挂单）、退款、交班 |
| 库管/采购 | 采购申请与审批、分批收货、盘点、调拨、报损报溢，库存流水全程可追溯 |
| 平台运营方 | 租户入驻、套餐订阅与续费、状态管理、平台审计 |

---

## 2. 功能清单

### 2.1 平台运营（仅平台管理员）

- 平台概览：租户数、门店数、员工数、订阅与营收概况。
- 租户管理：新建租户（自动开通租户管理员、默认门店/仓库、默认角色与会员等级）、启用/禁用、续费、编辑、查看用量（门店/员工数与套餐上限）。
- 套餐管理：基础版 / 专业版 / 旗舰版（门店数、员工数、功能列表、月付/年付价格）。
- 平台审计：跨租户的敏感操作审计日志。

### 2.2 认证与安全

- 账号密码登录（JWT，默认 12 小时有效），登录日志记录。
- 连续登录失败 5 次锁定账号 15 分钟（可配置 `LOGIN_MAX_FAIL`、`LOGIN_LOCK_MINUTES`）。
- 修改密码后旧令牌立即失效；管理员可重置员工密码、禁用/启用账号（禁用后其旧会话立即失效）。
- 基于权限点的 RBAC（`@RequirePermission`）与门店数据范围校验；平台管理员与租户用户完全隔离。
- 关键操作审计日志（`@Audit`）。

### 2.3 组织与权限

- 门店与仓库管理（新建/编辑/删除门店后，已登录用户的可访问门店范围即时刷新）。
- 员工管理：账号、角色、授权门店、重置密码、禁用/启用。
- 角色权限：内置租户管理员、店长、收银员、库管员、采购员 5 个角色模板，支持按权限点自定义。
- 租户设置：企业信息、订阅信息、门店/员工用量。

### 2.4 商品中心

- 商品分类（树形）、品牌、SPU/SKU 多规格、条码、单位、进价/零售价/会员价、图片上传。
- 租户内 SKU 编码与条码唯一性校验（跨租户允许重复）；条码格式校验。
- 商品上下架、按名称/条码/分类检索。

### 2.5 采购管理

- 供应商管理、采购订单（草稿 → 提交审批 → 审批通过/驳回 → 收货入库 → 完成）。
- 支持部分收货、超收校验、重复提交幂等保护（幂等键冲突返回 409）。
- 采购退货、采购入库单与采购报表。

### 2.6 库存中心

- 库存查询（按门店/仓库/商品）、库存流水（每次变动均有台账）。
- 库存预警规则与预警列表。
- 库存盘点：创建 → 录入实盘数 → 提交复核 → 审批通过自动生成盈亏调账（或驳回/取消）。
- 门店调拨：申请 → 审批 → 发货出库 → 收货入库（或驳回/取消）。
- 报损报溢：申请 → 审批 → 调整库存。
- 移动加权平均成本核算；并发扣减使用行锁 `SELECT ... FOR UPDATE`，禁止负库存。

### 2.7 销售与 POS

- POS 收银：扫码/搜索加购、会员识别与等级折扣、优惠券核销、促销、挂单/取单、整单/组合支付（现金找零）。
- 销售订单查询与详情、退款管理（整单/部分退款，可选是否退货入库并冲回成本）。
- 交班管理（开班/交班、现金差异核对）；结算时自动开班。

### 2.8 会员与营销

- 会员档案、会员等级（折扣与积分倍率）、积分调整与积分流水、储值调整与充值、余额流水。
- 优惠券（满减/折扣/兑换等）、发券、撤销、会员持券查询。
- 促销活动管理。
- 结算时优惠券单次核销（条件更新防并发重复核销），积分获得/兑换/调整全程有流水。

### 2.9 报表与经营看板

- 经营看板：今日销售额/实收、订单数、客单价、毛利、库存预警、待办审批、趋势图。
- 经营报表：销售报表（按日明细与趋势）、商品与分类分析、时段分析、门店对比、采购报表、会员报表、库存分析，支持 CSV 导出与日汇总重建。

### 2.10 AI 智能经营中心

- 智能补货建议（生成、采纳转采购单、忽略）。
- 销量预测任务（异步生成与查看）。
- 自然语言问数（如“最近 30 天销售额最高的商品”），带可解释规则与问数日志。
- 未配置外部大模型时使用**规则分析模式**；配置 OpenAI 兼容接口后可增强自然语言解读，AI 仅提供分析建议，不会绕过业务规则直接改账。

### 2.11 消息通知

- 站内消息中心、未读计数、已读标记；库存预警、审批待办/结果、预测完成等模板消息。

### 2.12 H5 移动端

- 登录、经营看板、库存查询、扫码（无摄像头环境自动回退为手工输入条码）。
- 库存盘点：列表、创建、录入实盘数、提交复核、店长审批/驳回、取消。
- 移动审批：采购单、调拨、报损报溢等待办与审批。
- 我的：当前租户/门店、切换门店、修改密码、退出登录。

---

## 3. 页面截图

以下截图均在项目真实启动后，使用演示数据通过浏览器实际访问截取；手机号、密码等敏感信息已脱敏处理。全部截图位于 `docs/screenshots/`。

**全功能操作演示视频**（真实系统操作录屏）：

- 视频文件：[docs/demo/storepilot-demo.mp4](docs/demo/storepilot-demo.mp4)（约 6 分 54 秒，1440×900 / 25fps，H.264 + AAC）
- 普通话配音 + 内嵌中文字幕，另附外挂字幕：[docs/demo/storepilot-demo.srt](docs/demo/storepilot-demo.srt)
- 内容涵盖：PC 端登录与经营看板、商品管理、采购建单→审批→收货、库存与盘点/调拨/报损、POS 收银（会员折扣、现金找零、真实结算）、销售订单/退款/交班、会员与营销、经营报表与 CSV 导出、AI 智能问数、组织权限与审计、平台运营管理，以及 H5 移动端登录、库存查询与扫码、盘点创建→录入→提交复核→审批通过、移动审批与个人中心。

### 3.1 登录与经营总览

| 登录页 | 经营看板 |
| --- | --- |
| ![PC 登录页](docs/screenshots/admin-login.png) | ![经营看板](docs/screenshots/dashboard.png) |

### 3.2 平台运营

| 平台概览 | 租户管理 |
| --- | --- |
| ![平台概览](docs/screenshots/platform-dashboard.png) | ![租户管理](docs/screenshots/platform-tenants.png) |

### 3.3 商品中心

| 商品列表 | 新建/编辑商品 |
| --- | --- |
| ![商品列表](docs/screenshots/product-list.png) | ![新建商品](docs/screenshots/product-edit.png) |

### 3.4 POS 收银

![POS 收银](docs/screenshots/pos.png)

### 3.5 采购与库存

| 采购订单 | 库存查询 |
| --- | --- |
| ![采购订单](docs/screenshots/purchase-orders.png) | ![库存查询](docs/screenshots/stock.png) |

| 库存盘点 | 销售订单 |
| --- | --- |
| ![库存盘点](docs/screenshots/stocktakes.png) | ![销售订单](docs/screenshots/sales-orders.png) |

### 3.6 会员与营销

| 会员管理 | 优惠券 |
| --- | --- |
| ![会员管理](docs/screenshots/members.png) | ![优惠券](docs/screenshots/coupons.png) |

### 3.7 报表与 AI

| 经营报表 | AI 智能经营中心 |
| --- | --- |
| ![经营报表](docs/screenshots/reports.png) | ![AI 智能中心](docs/screenshots/ai-center.png) |

### 3.8 系统管理

| 门店与仓库 | 员工管理 |
| --- | --- |
| ![门店与仓库](docs/screenshots/stores.png) | ![员工管理](docs/screenshots/staff.png) |

### 3.9 H5 移动端

| H5 登录 | H5 看板 | H5 库存 | H5 扫码 |
| --- | --- | --- | --- |
| ![H5 登录](docs/screenshots/h5-login.png) | ![H5 看板](docs/screenshots/h5-dashboard.png) | ![H5 库存](docs/screenshots/h5-inventory.png) | ![H5 扫码](docs/screenshots/h5-scan.png) |

| H5 盘点列表 | H5 盘点详情 | H5 移动审批 | H5 我的 |
| --- | --- | --- | --- |
| ![H5 盘点列表](docs/screenshots/h5-stocktakes.png) | ![H5 盘点详情](docs/screenshots/h5-stocktake-detail.png) | ![H5 移动审批](docs/screenshots/h5-approvals.png) | ![H5 我的](docs/screenshots/h5-me.png) |

---

## 4. 技术架构

```
┌──────────────────────────┐     ┌──────────────────────────┐
│  PC 管理端 web/admin      │     │  H5 移动端 web/h5         │
│  Vue3 + TS + Element Plus │     │  Vue3 + TS + Vite         │
│  Pinia + ECharts + Vite   │     │  （无 UI 框架，自研组件）   │
└────────────┬─────────────┘     └────────────┬─────────────┘
             │ /api、/uploads（Nginx 或 Vite 代理）│
             └──────────────┬───────────────────┘
                            ▼
┌───────────────────────────────────────────────────────────┐
│  Spring Boot 3.3.5 后端（端口 3000，/api/v1）               │
│  Spring Security + JWT │ 租户/门店数据范围 │ RBAC 权限切面   │
│  MyBatis-Plus │ 业务 Service │ 审计切面 │ 全局异常处理        │
│  Springdoc OpenAPI（/swagger-ui.html）                     │
└──────────┬──────────────────────────────┬─────────────────┘
           ▼                              ▼
┌─────────────────────┐        ┌──────────────────────────┐
│ PostgreSQL          │        │ Redis（可选缓存/任务支持）  │
│ Flyway V1..V11 迁移  │        │ 不可用时降级 memory/strict │
│ V10 行级安全 RLS     │        └──────────────────────────┘
└─────────────────────┘
```

后端按业务域划分为多个模块包：`auth`（认证）、`tenant`（平台/租户）、`org`（门店/仓库/员工/角色）、`product`、`purchase`、`inventory`、`sales`、`member`、`marketing`、`report`、`ai`、`notification`、`system`（审计/文件/日志），公共能力位于 `common`（安全、异常、Redis、健康检查、审计、工具）。更详细的模块职责、关键流程与数据模型说明见 [docs/architecture.md](docs/architecture.md)。

### 4.1 多租户隔离设计（四层防线）

1. **认证层**：JWT 携带用户 ID、租户 ID、权限集合与角色标识；平台管理员与租户用户使用不同登录入口与权限校验（`@RequirePlatformAdmin`）。
2. **应用层**：所有租户业务表携带 `tenant_id`，请求进入时由 `AuthContext` 绑定当前用户，Service 查询与写入均强制带租户条件；跨租户访问返回 403/404，导出接口同样受租户约束。
3. **门店范围层**：普通角色按 `sys_user_store` 授权门店与数据范围（`all` / `assigned` / `self`）校验，越权门店参数返回 403。
4. **数据库层（纵深防御）**：`V10__row_level_security.sql` 已为所有含 `tenant_id` 的业务表启用 PostgreSQL 行级安全策略（按 `current_setting('app.tenant_id')` 过滤）。需要说明的是：**表所有者（如默认的 `postgres`）会绕过 RLS**，当前应用连接默认使用该角色且未设置会话变量，因此运行时实际生效的是应用层租户校验 + 门店范围校验；若生产环境改用受限角色 `storepilot_app` 并在每个事务内执行 `SELECT set_config('app.tenant_id', :tenantId, true)`，RLS 即可作为独立的第二道防线生效（详见 `database/migrations/V10__row_level_security.sql` 注释）。

### 4.2 权限模型

- 权限点定义于 `sys_permission`（Flyway V11 种子），共 24 个权限点：`dashboard:view`、`product:view`、`product:manage`、`purchase:view`、`purchase:manage`、`purchase:approve`、`inventory:view`、`inventory:manage`、`inventory:approve`、`pos:use`、`sale:view`、`sale:refund`、`sale:shift`、`member:view`、`member:manage`、`marketing:view`、`marketing:manage`、`report:view`、`ai:use`、`staff:view`、`staff:manage`、`store:manage`、`audit:view`、`setting:manage`。
- 内置角色：

| 角色编码 | 角色名称 | 数据范围 | 主要权限 |
| --- | --- | --- | --- |
| `tenant_admin` | 租户管理员 | 全部门店 | 租户全部权限（`*`） |
| `store_manager` | 店长 | 授权门店 | 商品、采购（含审批）、库存（含审批）、POS、销售退款、交班、会员、营销、报表、AI、员工查看、审计查看 |
| `cashier` | 收银员 | 本人（默认门店） | 看板、商品查看、库存查看、POS、订单查看、退款、交班、会员管理 |
| `warehouse` | 库管员 | 授权门店 | 看板、商品查看、采购管理、库存管理/审批、报表查看 |
| `purchaser` | 采购员 | 全部门店 | 看板、商品管理、采购管理、库存查看、报表查看、AI |

前端菜单与按钮依据权限点渲染，后端通过 `@RequirePermission` 再次强制校验，前后端不一致时以服务端为准。

### 4.3 库存口径

- **成本核算**：移动加权平均。入库（采购收货、盘盈、调拨入库、退货入库）按加权平均更新库存成本；出库（销售、盘亏、报损、调拨出库）按当前平均成本结转。
- **并发控制**：库存扣减与成本更新在事务内通过 `SELECT ... FOR UPDATE` 锁定库存行，条件更新保证 `qty >= 0`；并发结算不会超卖、不会出现负库存（默认策略）。
- **幂等**：采购收货、退货、盘点、调拨等单据使用幂等键/单据状态机防重复提交；重复收货不会重复入库，复用已完成的幂等键返回 409。
- **台账**：任何库存数量变化都会生成一条库存流水（业务类型、单据号、变动数量、结存数量、成本、操作人、时间），保证可追溯。

### 4.4 销售、退款与营销口径

- **订单金额**：`payable_amount = 商品原价合计 - 优惠合计`；优惠包含会员折扣、促销与优惠券。
- **支付**：支持现金、微信、支付宝、银行卡及组合支付；支付合计必须等于应收，现金实收不得小于现金支付额并自动计算找零；`clientRequestId` 幂等键防止重复下单。
- **退款**：支持整单退款与部分退款，累计退款不得超过订单实收；可选是否退货入库（`restock=true` 时恢复库存并按退款商品成本冲回成本，`restock=false` 时仅退款不恢复库存）。退款记录包含退款金额、退款成本与状态。
- **优惠券**：核销采用条件更新（仅 `status='unused'` 可更新为已使用），同一张券并发核销仅一笔成功；已使用/已过期/未到期的券不可核销。
- **积分**：消费获得、兑换抵扣、人工调整均写入积分流水；储值充值与消费同样写入余额流水。

### 4.5 财务与报表口径

报表统计时区统一为 `Asia/Shanghai`，订单归属以 `biz_date`（业务日期）为准：

- **销售额（应收）** = 统计区间内订单 `payable_amount` 之和（按订单业务日期归属）。
- **退款金额** = 统计区间内退款单 `sale_refund.amount` 之和（按**退款发生时间**冲减当日，而非原订单日期）。
- **实收/净销售额** = 销售额 − 退款金额。
- **销售成本** = 订单成本合计（`sale_order_item.cost_amount`） − 退款冲回成本（`sale_refund.cost_amount`）。
- **销售毛利** = 销售额 − 退款金额 − 销售成本；**毛利率** = 毛利 ÷ (销售额 − 退款金额) × 100%。
- **看板今日销售额** = 今日订单应收 − 今日退款金额。
- 需要说明的是，现金/储值等按实际支付渠道记录在支付记录中，报表收入口径统一为「应收 − 退款」，与订单、支付、财务流水可对账。
- 日汇总表 `fin_daily_summary` 由 `POST /api/v1/reports/rebuild` 重建，报表查询支持实时计算与日汇总。

### 4.6 Redis 降级策略

- `REDIS_FALLBACK=memory`（默认）：Redis 不可用时，缓存与计数自动降级为进程内内存实现，登录与业务继续可用；`/api/v1/health` 返回 `redis.degraded=true`、`fallbackMode=memory`，整体状态 `DEGRADED`。
- `REDIS_FALLBACK=strict`：Redis 不可用时健康检查仍返回 200（`status=UP`，`redis.degraded=true`、`fallbackMode=strict`），但依赖缓存/锁的写操作（如登录）返回 `503`、业务码 `50300`，提示“缓存服务暂不可用”，**不产生数据错乱**。
- `/actuator/health` 仅暴露基础状态（已关闭 Redis 健康指示器，避免编排层误杀），详细降级信息以 `/api/v1/health` 为准。

---

## 5. 项目目录结构

```
storepilot/
├── backend/                          # Spring Boot 后端
│   ├── Dockerfile                    # 多阶段构建（Maven 构建 + JRE 运行，非 root）
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/storepilot/
│       │   │   ├── common/           # 安全、异常、Redis、审计、健康检查、工具
│       │   │   ├── modules/          # auth/tenant/org/product/purchase/inventory/
│       │   │   │                     # sales/member/marketing/report/ai/notification/system
│       │   │   └── seed/             # 演示数据初始化（SeedService）
│       │   └── resources/application.yml
│       └── test/java/com/storepilot/ # 自动化验收测试（12 场景 + Redis 严格模式）
├── database/
│   └── migrations/                   # Flyway 迁移（唯一建表来源，V1..V11）
├── web/
│   ├── admin/                        # PC 管理端（Vue3 + Element Plus）
│   │   ├── Dockerfile  nginx.conf
│   │   └── src/                      # api、components、layouts、router、stores、views
│   └── h5/                           # H5 移动端（Vue3）
│       ├── Dockerfile  nginx.conf
│       └── src/
├── scripts/                          # 本地开发与运维脚本
│   ├── _env.sh                       # 读取 .env.local / .env
│   ├── dev.sh                        # 一键启动后端 + admin + h5
│   ├── build.sh                      # 构建后端 jar 与两个前端
│   ├── test.sh                       # 运行后端验收测试（校验测试库 _test 后缀）
│   └── seed.sh                       # 初始化演示数据
├── docs/
│   ├── architecture.md               # 架构与模块设计说明
│   ├── demo/                         # 全功能演示视频与字幕
│   └── screenshots/                  # 真实页面截图（已脱敏）
├── prompts/
│   └── ORIGINAL_REQUIREMENTS.md      # 原始需求文档（原样保留）
├── docker-compose.yml                # PostgreSQL + Redis + 后端 + admin + h5（含 seed 任务）
├── .env.example                      # 环境变量模板（仅占位值）
├── .dockerignore
├── .gitignore
└── README.md
```

> 数据库迁移文件由 `backend/pom.xml` 在构建时从 `database/migrations` 复制进 `classpath:db/migration`，应用启动时由 Flyway 自动校验并执行，**无需手工建表**。

---

## 6. 技术栈及版本要求

| 分类 | 技术 | 版本要求 |
| --- | --- | --- |
| 后端语言 | Java | 21（JDK 21） |
| 后端框架 | Spring Boot / Spring Security / Springdoc OpenAPI | 3.3.5 / 随 Boot / 2.x |
| ORM | MyBatis-Plus | 3.5.6 |
| 数据库 | PostgreSQL | 16 及以上（本地在 17.2 上验证） |
| 迁移 | Flyway | 随 Spring Boot 管理（V1..V11） |
| 缓存 | Redis | 7 及以上（可选，支持降级） |
| 认证 | JJWT | 0.12.x |
| 构建 | Maven | 3.9+ |
| 前端框架 | Vue 3 / TypeScript / Vite | 3.5 / 5.6 / 5.4 |
| 状态与路由 | Pinia / Vue Router | 2.3 / 4.5 |
| UI 与图表 | Element Plus / ECharts（仅 PC 端） | 2.9 / 5.5 |
| 运行时 | Node.js / npm | 20 LTS 及以上 |
| 部署 | Docker / Docker Compose（可选） | Compose v2 |

> 需求文档中的原始技术选型为 React + NestJS；本项目经评估采用 **Vue 3 + Spring Boot**：一方面 Java 21 + Spring Boot 在事务、行锁、审计与 RBAC 方面生态成熟，便于保证库存与财务口径的严谨性；另一方面 Vue 3 与 Element Plus 更适合快速构建中后台与移动 H5。所有业务规则与验收标准均按需求文档实现。

---

## 7. 本地开发指南

### 7.1 前置准备

1. 安装 **JDK 21**、**Maven 3.9+**、**Node.js 20+**、**PostgreSQL 16+**；可选安装 **Redis 7+**（未启动 Redis 时后端可按降级策略运行）。
2. 准备两个独立数据库（不要复用已有业务库）：

```sql
CREATE DATABASE storepilot_dev;
CREATE DATABASE storepilot_test;   -- 自动化测试专用，测试启动时会清空重建，库名必须以 _test 结尾
```

3. 复制环境变量模板并填写真实值（`.env.local` 已被 `.gitignore` 忽略，**禁止提交**）：

```bash
cp .env.example .env.local
```

`.env.example` 中需要重点修改的变量：

| 变量 | 说明 |
| --- | --- |
| `DATABASE_URL` | 开发库连接串，格式 `postgresql://用户:密码@主机:5432/storepilot_dev`（`?schema=public` 可省略） |
| `TEST_DATABASE_URL` | 测试库连接串，**必须指向 `storepilot_test`** |
| `DB_USERNAME` / `DB_PASSWORD` | 数据库账号与密码（部分脚本与 Docker Compose 使用） |
| `REDIS_URL` / `REDIS_FALLBACK` | Redis 连接串与降级策略（`memory` 或 `strict`） |
| `JWT_SECRET` | 至少 32 位随机字符串 |
| `SEED_DEMO_PASSWORD` | 演示租户各账号的初始密码（仅本地开发使用） |
| `SEED_ADMIN_PASSWORD` | 平台管理员 `admin` 的初始密码（仅本地开发使用） |
| `CORS_ORIGINS` | 允许跨域的前端来源，默认包含 `5173/5174` 的 localhost 与 127.0.0.1 |
| `AI_*` | 外部大模型配置（兼容 OpenAI Chat Completions 协议），留空则启用规则分析模式 |

> 后端启动时会自动读取仓库根目录的 `.env.local`（或 `.env`），读取方式为 Spring 配置导入（`optional:file:../.env.local`）。因此请从 `backend/` 目录运行后端，或使用 `scripts/` 下的脚本。

### 7.2 数据库迁移

无需手工执行 SQL：

- 应用或 seed 任务启动时，Flyway 会自动校验并按 `V1..V11` 顺序执行迁移。
- 也可以通过 `./scripts/seed.sh` 首次启动时自动完成迁移并写入演示数据。

### 7.3 启动命令

方式一：脚本一键启动（推荐，会自动导出 `.env.local` 中的环境变量）：

```bash
# 首次使用确保脚本可执行
chmod +x scripts/*.sh

# 构建后端 + 启动后端(3000)、PC 管理端(5173)、H5(5174)
./scripts/dev.sh

# 或跳过构建直接启动
./scripts/dev.sh --no-build
```

方式二：手动分别启动：

```bash
# 1) 构建并启动后端（在 backend 目录下运行，以加载 ../.env.local）
cd backend
mvn -DskipTests package
java -jar target/storepilot-api.jar

# 2) 启动 PC 管理端（新终端）
cd web/admin
npm ci          # 或 npm install
npm run dev -- --host 127.0.0.1 --port 5173 --strictPort

# 3) 启动 H5 移动端（新终端）
cd web/h5
npm install     # 或复用 web/admin/node_modules
npm run dev -- --host 127.0.0.1 --port 5174 --strictPort
```

### 7.4 初始化演示数据（Seed）

首次启动后端后，执行一次 seed 任务（会退出应用，仅写入数据；重复执行时已存在的租户会自动跳过）：

```bash
./scripts/seed.sh
```

seed 内容：平台管理员 `admin`；两个演示租户 `demo_a`（悦享便利店，2 家门店）与 `demo_b`（鲜果时光，2 家门店），各自包含管理员、店长、收银员、库管员、采购员账号，以及默认角色与权限、会员等级、商品分类/品牌/供应商/商品 SKU、会员、期初库存、近 30 天经营流水（采购单、销售订单、支付、库存流水）、优惠券与促销活动、会员充值记录等。

**演示账号**（密码来自 `.env.local` 中的 `SEED_DEMO_PASSWORD` / `SEED_ADMIN_PASSWORD`，此处不写死密码）：

| 账号 | 角色 | 所属租户 | 说明 |
| --- | --- | --- | --- |
| `admin` | 平台管理员 | 平台 | 密码为 `SEED_ADMIN_PASSWORD` |
| `demo_a_admin` | 租户管理员 | demo_a | 密码为 `SEED_DEMO_PASSWORD` |
| `demo_a_manager` | 店长 | demo_a | 授权两家门店 |
| `demo_a_cashier1` / `demo_a_cashier2` | 收银员 | demo_a | 分别授权总店 / 万达店 |
| `demo_a_keeper` | 库管员 | demo_a | 库存、盘点、调拨、审批 |
| `demo_a_buyer` | 采购员 | demo_a | 采购与供应商 |
| `demo_b_admin` 及对应岗位账号 | 同上 | demo_b | 用于验证租户隔离 |

> **安全提示**：以上演示账号与初始密码仅用于本地开发与验收演示，首次登录后请立即修改密码。生产环境请删除演示租户并使用强随机密码。

### 7.5 访问地址

本地开发模式（`./scripts/dev.sh` 或手动启动）：

| 端 | 地址 |
| --- | --- |
| PC 管理端 | http://localhost:5173 （平台管理员登录后自动进入 `/platform`，租户用户进入 `/dashboard`） |
| H5 移动端 | http://localhost:5174 |
| 后端 API | http://localhost:3000/api/v1 |
| 接口文档（Swagger UI） | http://localhost:3000/swagger-ui.html （OpenAPI JSON：`/v3/api-docs`） |
| 详细健康检查 | http://localhost:3000/api/v1/health |
| 轻量健康检查 | http://localhost:3000/actuator/health |

> 登录页的“演示账号快捷填充”按钮仅在开发模式下且设置了 `VITE_DEMO_PASSWORD` 时出现（`scripts/dev.sh` 会自动从 `SEED_DEMO_PASSWORD` 注入到开发服务器进程），不会进入生产构建产物；手动启动前端时默认不显示该按钮，直接输入用户名和密码登录即可。

---

## 8. 自动化测试

测试基座位于 `backend/src/test/java/com/storepilot/`：

- `AcceptanceTest`：12 个验收场景（按 `@Order` 顺序执行）。
- `RedisStrictTest`：验证 `REDIS_FALLBACK=strict` 时 Redis 不可用的行为。
- `support/TestSupport`：在 Spring 启动前清空并重建测试库（**库名不以 `_test` 结尾会直接拒绝执行**，避免误清空开发库）；数据源取自 `TEST_DATABASE_URL` 或 `.env.local`。
- `support/FailingRedisConfig`：注入一个始终抛 `RedisConnectionFailureException` 的 `StringRedisTemplate`，真实模拟 Redis 不可用。

运行方式：

```bash
# 推荐：脚本会校验 TEST_DATABASE_URL 指向的库以 _test 结尾
./scripts/test.sh

# 或进入 backend 目录直接运行（需已导出环境变量）
cd backend
mvn test
```

12 个验收场景与需求对照：

| # | 测试方法 | 验收内容 | 对应需求 |
| --- | --- | --- | --- |
| 1 | `s01_authPermissionAndSession` | 登录成功/失败、无权限 403、账号禁用后登录被拒与旧令牌失效、管理员重置密码、修改密码后旧令牌失效、连续 5 次失败锁定 | 场景 1 |
| 2 | `s02_tenantIsolation` | 租户 A 用户无法读取、修改、导出租户 B 的商品/订单/会员/报表数据（403/404），列表查询不泄露 | 场景 2 |
| 3 | `s03_storeAndWarehouseScope` | 收银员/店长仅能操作授权门店与仓库；越权门店的库存、看板、订单等返回 403 | 场景 3 |
| 4 | `s04_skuAndBarcodeUniqueness` | 同租户 SKU 与条码重复被拒，跨租户允许相同 SKU/条码，条码格式非法返回 400 | 场景 4 |
| 5 | `s05_purchaseReceiveLedgerAndIdempotency` | 采购单草稿→提交→审批→部分收货→完成，库存与流水正确；重复提交不重复入库；复用幂等键返回 409；超收与完成后继续收货被拒 | 场景 5 |
| 6 | `s06_concurrentCheckoutNoOversell` | 库存 10 件，15 个线程并发结算：10 笔成功、5 笔库存不足失败，库存为 0；订单明细与库存流水恰好各 11 条（期初 1 条 + 10 条销售） | 场景 6 |
| 7 | `s07_paymentOrderInventoryConsistency` | 组合支付（现金+线上）找零正确；订单、支付记录、财务流水、库存成本一致；`clientRequestId` 幂等；支付合计不等于应收返回 422；现金不足返回 400；库存不足整单回滚 | 场景 7 |
| 8 | `s08_refundAndRestockRollback` | 整单/部分退款，`restock=true` 恢复库存并冲回成本，`restock=false` 仅退款不恢复库存；退款幂等；超额退款返回 422 | 场景 8 |
| 9 | `s09_couponSingleRedeemAndPointsLedger` | 优惠券核销后积分获得/兑换/调整均有完整流水；已用券不可再次使用；同一张券并发核销仅一笔成功（另一笔返回 409/422） | 场景 9 |
| 10 | `s10_reportMetrics` | 新建独立门店验证口径：销售额、成本、毛利、毛利率；退款后按退款发生日冲减；今日销售额、报表行、日汇总与重建结果一致 | 场景 10 |
| 11 | `s11_stocktakeSubmitApproveWorkflow` | H5 创建盘点→录入实盘数→提交复核→店长审批通过生成盈亏调账→驳回→取消；越权岗位（如收银员审批）返回 403 | 场景 11 |
| 12 | `s12_redisUnavailableFallback` | Redis 不可用且 `fallback=memory` 时：健康检查返回 degraded，登录与业务读写正常；`RedisStrictTest` 验证 `strict` 模式下健康检查 UP 但登录返回 503/50300 且数据不脏写 | 场景 12 |

**最近一次本地执行结果**：`Tests run: 13, Failures: 0, Errors: 0, Skipped: 0`（`AcceptanceTest` 12 个 + `RedisStrictTest` 1 个），`BUILD SUCCESS`。

> 测试数据说明：测试运行期间会在 `storepilot_test` 中创建测试租户/门店/商品/订单等数据，下次运行前会再次清空重建；请勿把 `TEST_DATABASE_URL` 指向开发库或生产库。测试需要可用的 PostgreSQL；测试通过 `FailingRedisConfig` 模拟 Redis 故障，不依赖本机 Redis 是否启动。

---

## 9. 构建与部署

### 9.1 本地构建

```bash
./scripts/build.sh              # 构建后端 jar + web/admin dist + web/h5 dist
RUN_TESTS=1 ./scripts/build.sh  # 先跑验收测试再打包
# 离线环境可附加 MVN_FLAGS=-o
```

产物：`backend/target/storepilot-api.jar`、`web/admin/dist`、`web/h5/dist`。

### 9.2 Docker Compose 部署

仓库提供 `docker-compose.yml`、`backend/Dockerfile`、`web/admin/Dockerfile`（Nginx）、`web/h5/Dockerfile`（Nginx）：

```bash
# 1) 准备 .env（Compose 读取根目录 .env，不会使用 .env.local）
cp .env.example .env
# 编辑 .env，务必填写 DB_PASSWORD、REDIS_PASSWORD、JWT_SECRET（均不能为空）
# 说明：DB_USERNAME 默认 storepilot；DB_NAME 默认 storepilot；容器内数据库连接串由 Compose 自动拼装

# 2) 构建并启动 postgres、redis、backend、admin、h5
docker compose up -d --build

# 3) 初始化演示数据（一次性任务，不随 up 启动）
docker compose run --rm seed
```

Compose 启动后的访问地址：

| 端 | 地址 |
| --- | --- |
| PC 管理端（Nginx → backend） | http://localhost:8080 （可用 `ADMIN_PORT` 修改） |
| H5 移动端（Nginx → backend） | http://localhost:8081 （可用 `H5_PORT` 修改） |
| 后端 API（直连） | http://localhost:3000 （可用 `BACKEND_PORT` 修改） |

说明：

- 两个前端容器内的 Nginx 会将 `/api/` 与 `/uploads/` 反向代理到 `backend:3000`，并对 Vue Router 做 SPA 回退。
- `CORS_ORIGINS` 默认已包含 `8080/8081` 的 localhost 与 127.0.0.1。
- 后端容器以非 root 用户运行，上传文件挂载至 `uploads` 数据卷；API 文档默认在运行中的后端容器内提供（`http://localhost:3000/swagger-ui.html`）。
- **实测说明**：本交付环境的开发机未安装 Docker CLI，`docker-compose.yml` 与三个 Dockerfile 已按上述方式编写但**未在本机实际执行构建**；本地验证使用的是直接运行 jar + Vite 开发服务器的方式（见第 7 节）。首次在具备 Docker 的机器上使用时，请观察 `docker compose up -d --build` 的构建日志，若 npm 网络受限可先配置镜像源重试。

---

## 10. 当前实现状态与路线图

### 10.1 已实现

- 多租户 SaaS 底座：租户/套餐/订阅、平台管理、应用层租户校验 + 门店数据范围隔离（数据库 RLS 策略已就绪，可作为可选加固）。
- 认证与 RBAC：JWT、密码策略、失败锁定、账号禁用/重置密码、旧令牌失效、审计日志、登录日志。
- 组织：门店、仓库、员工、角色权限、门店授权。
- 商品：分类、品牌、SPU/SKU、条码、图片上传、SKU/条码唯一性。
- 采购：供应商、采购单审批流、分批收货、采购退货、幂等与超收校验。
- 库存：移动加权平均、行锁防超卖、库存流水、预警规则、盘点/调拨/报损报溢审批流。
- 销售：POS 收银、组合支付与找零、挂单、会员折扣、优惠券/促销、退款（整单/部分、退货入库）、交班。
- 会员与营销：会员档案、等级、积分/储值流水、优惠券发放与核销、促销活动。
- 报表：看板、销售/商品/分类/时段/门店/采购/会员/库存报表、CSV 导出、日汇总重建。
- AI 智能经营中心：补货建议、销量预测任务、自然语言问数（规则模式 + 可选外部模型增强）。
- 通知：站内消息中心与业务模板消息。
- H5 移动端：看板、库存查询、扫码、盘点全流程、移动审批、切换门店与修改密码。
- 工程化：Flyway 迁移、seed 脚本、12 场景自动化验收测试 + Redis 降级/严格模式测试、Docker Compose 配置、真实页面截图与本 README。

### 10.2 暂未实现（当前边界）

- **未接入真实支付渠道**：微信/支付宝/银行卡为线下记账（`offline_record`），仅记录支付方式与金额用于对账，不发起真实扣款；现金找零为本地计算。
- **AI 外部模型**：默认在未配置 `AI_API_KEY`/`AI_MODEL` 时使用规则分析模式；配置 OpenAI 兼容接口后可用于自然语言解读，但预测与补货仍以可解释的统计规则为基础。
- **对象存储**：商品图片等上传文件保存在本地目录（`UPLOAD_DIR`），未接入云对象存储；Docker 部署时使用本地数据卷。
- **消息推送**：站内消息为轮询/页面刷新获取，未接入短信、邮件、App 推送通道。
- **多语言与多币种**：仅支持简体中文与人民币。
- **硬件外设**：未对接真实扫码枪/小票打印机驱动，扫码在 H5 端支持浏览器能力并在无摄像头环境回退手工输入。
- **生产级运维**：日志采集、监控告警、备份恢复、限流网关等需按实际部署环境补充。

### 10.3 后续路线图

1. 接入微信/支付宝真实支付与对账，补充支付回调幂等与对账单下载。
2. 商品图片迁移至对象存储（S3 兼容），支持 CDN 加速。
3. 会员营销增强：储值充值赠送、生日营销、优惠券叠加规则配置、促销引擎可视化编排。
4. 报表增强：自定义报表、导出 Excel、门店/商品多维利润分析、库存周转与滞销分析。
5. AI 能力：接入外部大模型增强问数与经营诊断，引入时间序列预测模型，并保留规则模式作为兜底。
6. 平台运营：租户套餐在线升级/降级、发票与账单、平台公告。
7. 运维：补全 Prometheus 指标与告警、结构化日志、数据库备份策略、CI 流水线。

---

## 11. 常见问题与故障排查

### Q1. 后端启动报数据库连接失败或 Flyway 校验失败？

- 确认 PostgreSQL 已启动，`.env.local` 中的 `DATABASE_URL` 用户名/密码/库名正确；后端需从 `backend/` 目录启动才能自动加载 `../.env.local`。
- 不要手工修改已执行的迁移文件；若开发库结构混乱，可重建一个空的 `storepilot_dev` 再启动，Flyway 会自动按 V1..V11 重建。
- 若出现 Flyway checksum 不一致，说明数据库中的迁移历史与当前 `database/migrations` 文件不一致，开发环境可重建空库；生产环境禁止直接清库。

### Q2. 端口被占用？

- 后端默认 `3000`，PC 管理端 `5173`，H5 `5174`。可通过 `.env.local` 的 `APP_PORT` 修改后端端口（同时需调整 `web/admin/vite.config.ts` 与 `web/h5/vite.config.ts` 的代理目标），或释放占用端口的进程。

### Q3. 登录后提示 Redis 相关降级或 503？

- `REDIS_FALLBACK=memory`（默认）时 Redis 不可用不影响登录与业务，`/api/v1/health` 会显示 `redis.degraded=true`，属于预期降级。
- 若 `.env.local` 设置了 `REDIS_FALLBACK=strict`，Redis 不可用时登录会返回 503（业务码 50300，“缓存服务暂不可用”）。启动 Redis 或改回 `memory` 即可恢复。
- `/actuator/health` 返回 `UP` 属正常：该端点已关闭 Redis 健康指示器，以避免容器编排因 Redis 波动重启后端；降级状态请查看 `/api/v1/health`。

### Q4. 登录页没有演示账号快捷按钮？

- 快捷按钮仅在开发模式且前端进程存在 `VITE_DEMO_PASSWORD` 环境变量时显示（`./scripts/dev.sh` 会自动从 `SEED_DEMO_PASSWORD` 注入），生产构建不包含该按钮与任何演示密码。
- 手动启动 `npm run dev` 时未设置该变量即不显示；直接使用演示账号与密码登录即可。

### Q5. 运行测试时被拒绝执行？

- `./scripts/test.sh` 与 `TestSupport` 都会校验测试库名必须以 `_test` 结尾，避免误清空开发库。请确认 `TEST_DATABASE_URL` 指向 `storepilot_test` 这类专用库。
- 测试需要可用的 PostgreSQL；测试库每次运行会先清空 `public` schema 再执行 V1..V11 迁移，运行耗时约 1–2 分钟属正常。

### Q6. 种子脚本提示租户已存在或没有写入数据？

- `./scripts/seed.sh` 会跳过已存在的租户（按编码 `demo_a`/`demo_b`），避免重复写入；如需重置演示数据，请重建空的开发库后重新执行 seed。

### Q7. 修改密码或禁用员工后旧页面仍可操作？

- 修改密码或禁用账号时服务端会立即刷新用户状态/令牌版本，旧令牌随后续请求返回 401 并被前端跳转到登录页；已打开页面在下次接口调用时即失效，无需手动清理缓存。前端本地保存的令牌在退出登录或收到 401 时清除。

### Q8. Docker Compose 启动后前端页面 502 或接口跨域？

- 确认 `backend` 容器健康（`docker compose ps` 与 `docker compose logs backend`），并确认 `.env` 中 `CORS_ORIGINS` 包含实际访问前端的地址与端口。
- 若修改了 `ADMIN_PORT`/`H5_PORT`，请同步更新 `CORS_ORIGINS`，然后重新 `docker compose up -d`。
- 本机未安装 Docker 时，请使用第 7 节的本地方式运行。

### Q9. 页面截图中的手机号为什么是 `138****0000`？

- 截图为避免泄露演示数据中的手机号等个人信息，在截图前已对页面文本中的手机号做了掩码处理（演示数据本身均为虚构数据，仅用于本地演示）。

---

## 12. 相关文档

- [架构与模块设计说明](docs/architecture.md)
- [原始需求文档](prompts/ORIGINAL_REQUIREMENTS.md)（原样保留）
- [全功能演示视频](docs/demo/storepilot-demo.mp4) 与 [外挂字幕](docs/demo/storepilot-demo.srt)
- 页面截图目录：[docs/screenshots/](docs/screenshots/)
- 数据库迁移：[database/migrations/](database/migrations/)
- 接口文档：启动后端后访问 http://localhost:3000/swagger-ui.html
