package com.storepilot.seed;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.common.util.NumUtil;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.ai.dto.AiDtos.*;
import com.storepilot.modules.ai.service.AiAnalysisService;
import com.storepilot.modules.ai.service.ForecastService;
import com.storepilot.modules.finance.entity.FinPaymentRecord;
import com.storepilot.modules.finance.mapper.FinPaymentRecordMapper;
import com.storepilot.modules.inventory.entity.InvStockRule;
import com.storepilot.modules.inventory.mapper.InvStockRuleMapper;
import com.storepilot.modules.inventory.service.StockService;
import com.storepilot.modules.inventory.service.StockService.StockChangeResult;
import com.storepilot.modules.marketing.dto.MarketingDtos.CouponReq;
import com.storepilot.modules.marketing.dto.MarketingDtos.CouponVO;
import com.storepilot.modules.marketing.dto.MarketingDtos.GrantReq;
import com.storepilot.modules.marketing.dto.MarketingDtos.PromotionReq;
import com.storepilot.modules.marketing.service.MarketingService;
import com.storepilot.modules.member.dto.MemberDtos.RechargeReq;
import com.storepilot.modules.member.entity.MbrLevel;
import com.storepilot.modules.member.entity.MbrMember;
import com.storepilot.modules.member.entity.MbrPointsLog;
import com.storepilot.modules.member.mapper.MbrLevelMapper;
import com.storepilot.modules.member.mapper.MbrMemberMapper;
import com.storepilot.modules.member.mapper.MbrPointsLogMapper;
import com.storepilot.modules.member.service.MemberService;
import com.storepilot.modules.org.dto.OrgDtos.StoreReq;
import com.storepilot.modules.org.dto.OrgDtos.StoreVO;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
import com.storepilot.modules.org.service.OrgService;
import com.storepilot.modules.product.entity.ProdBrand;
import com.storepilot.modules.product.entity.ProdCategory;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.entity.ProdSpu;
import com.storepilot.modules.product.mapper.ProdBrandMapper;
import com.storepilot.modules.product.mapper.ProdCategoryMapper;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.product.mapper.ProdSpuMapper;
import com.storepilot.modules.purchase.dto.PurchaseDtos.OrderItemReq;
import com.storepilot.modules.purchase.dto.PurchaseDtos.OrderReq;
import com.storepilot.modules.purchase.dto.PurchaseDtos.ReceiveItemReq;
import com.storepilot.modules.purchase.dto.PurchaseDtos.ReceiveReq;
import com.storepilot.modules.purchase.entity.PurSupplier;
import com.storepilot.modules.purchase.mapper.PurSupplierMapper;
import com.storepilot.modules.purchase.service.PurchaseService;
import com.storepilot.modules.report.service.DailySummaryService;
import com.storepilot.modules.sales.entity.SaleOrder;
import com.storepilot.modules.sales.entity.SaleOrderItem;
import com.storepilot.modules.sales.entity.SalePayment;
import com.storepilot.modules.sales.mapper.SaleOrderItemMapper;
import com.storepilot.modules.sales.mapper.SaleOrderMapper;
import com.storepilot.modules.sales.mapper.SalePaymentMapper;
import com.storepilot.modules.system.dto.StaffDtos.RoleVO;
import com.storepilot.modules.system.dto.StaffDtos.UserCreateReq;
import com.storepilot.modules.system.entity.SysUser;
import com.storepilot.modules.system.mapper.SysUserMapper;
import com.storepilot.modules.system.service.StaffService;
import com.storepilot.modules.tenant.dto.TenantDtos.CreateTenantResult;
import com.storepilot.modules.tenant.dto.TenantDtos.TenantCreateReq;
import com.storepilot.modules.tenant.entity.TntPlan;
import com.storepilot.modules.tenant.entity.TntTenant;
import com.storepilot.modules.tenant.mapper.TntPlanMapper;
import com.storepilot.modules.tenant.mapper.TntTenantMapper;
import com.storepilot.modules.tenant.service.TenantConfigService;
import com.storepilot.modules.tenant.service.TenantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 演示数据初始化（仅当 --storepilot.seed=true 时执行，可重复运行：已存在的租户会跳过）。
 * 通过真实业务服务写入期初库存、历史销售、会员与积分、优惠券、促销、采购单、AI 建议与预测任务，
 * 使看板、报表、库存与 AI 中心在首次启动后即有可演示的数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SeedService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final TenantService tenantService;
    private final TenantConfigService configService;
    private final StaffService staffService;
    private final OrgService orgService;
    private final MemberService memberService;
    private final MarketingService marketingService;
    private final PurchaseService purchaseService;
    private final StockService stockService;
    private final DailySummaryService dailySummaryService;
    private final AiAnalysisService aiAnalysisService;
    private final ForecastService forecastService;
    private final TntPlanMapper planMapper;
    private final TntTenantMapper tenantMapper;
    private final SysUserMapper userMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final PurSupplierMapper supplierMapper;
    private final ProdCategoryMapper categoryMapper;
    private final ProdBrandMapper brandMapper;
    private final ProdSpuMapper spuMapper;
    private final ProdSkuMapper skuMapper;
    private final MbrLevelMapper levelMapper;
    private final MbrMemberMapper memberMapper;
    private final MbrPointsLogMapper pointsLogMapper;
    private final InvStockRuleMapper stockRuleMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final SalePaymentMapper salePaymentMapper;
    private final FinPaymentRecordMapper finPaymentRecordMapper;
    private final PasswordEncoder passwordEncoder;
    private final NamedParameterJdbcTemplate jdbc;

    @Value("${SEED_DEMO_PASSWORD:Store@2026}")
    private String demoPassword;
    @Value("${SEED_ADMIN_PASSWORD:Admin@2026}")
    private String adminPassword;

    // ==================== 演示商品目录 ====================

    // 名称|分类|品牌|规格|单位|成本|售价|会员价|供应商序号|热度(0=滞销)|是否计重
    private static final String CATS_A = "饮料,休闲零食,乳制品,日用百货,粮油速食";
    private static final String BRANDS_A = "农夫山泉,可口可乐,统一,康师傅,乐事,奥利奥,蒙牛,伊利,清风,蓝月亮,三只松鼠,双汇,金龙鱼,海天,旺旺,好丽友,洽洽,卫龙,德芙,光明,养乐多,妙可蓝多,洁柔,舒肤佳,高露洁,怡宝,王老吉,脉动";
    private static final String SUPPLIERS_A = "华联食品批发商行|张经理|13811110001|上海市浦东新区张江路 100 号|monthly\n"
            + "鲜生活冷链配送|刘经理|13811110002|上海市闵行区冷链物流园 8 号|weekly\n"
            + "恒通日用品贸易|陈经理|13811110003|上海市松江区日用品批发市场 12 号|monthly";
    private static final String PRODUCTS_A = """
            农夫山泉饮用天然水|饮料|农夫山泉|550ml|瓶|1.00|2.00|1.80|0|10|0
            怡宝纯净水|饮料|怡宝|555ml|瓶|1.10|2.00|1.80|0|8|0
            可口可乐|饮料|可口可乐|330ml|罐|2.00|3.50|3.20|0|10|0
            雪碧|饮料|可口可乐|330ml|罐|2.00|3.50|3.20|0|9|0
            王老吉凉茶|饮料|王老吉|310ml|罐|3.00|5.00|4.50|0|6|0
            统一阿萨姆奶茶|饮料|统一|500ml|瓶|3.20|5.50|5.00|0|8|0
            东方树叶乌龙茶|饮料|农夫山泉|500ml|瓶|4.00|6.00|5.50|0|6|0
            脉动维生素饮料|饮料|脉动|600ml|瓶|3.50|5.50|5.00|0|5|0
            乐事薯片原味|休闲零食|乐事|70g|袋|3.80|6.50|6.00|0|9|0
            奥利奥夹心饼干|休闲零食|奥利奥|116g|盒|4.50|7.50|7.00|0|7|0
            旺旺雪饼|休闲零食|旺旺|84g|袋|3.50|6.00|5.50|0|6|0
            好丽友派|休闲零食|好丽友|6枚|盒|6.50|11.00|10.00|0|5|0
            洽洽香瓜子|休闲零食|洽洽|108g|袋|5.00|8.50|8.00|0|6|0
            卫龙辣条|休闲零食|卫龙|106g|袋|2.80|5.00|4.50|0|9|0
            三只松鼠每日坚果|休闲零食|三只松鼠|175g|盒|12.00|19.90|18.90|0|0|0
            德芙丝滑巧克力|休闲零食|德芙|43g|条|5.50|9.90|9.20|0|5|0
            蒙牛纯牛奶|乳制品|蒙牛|250ml|盒|2.30|3.80|3.50|1|9|0
            伊利安慕希酸奶|乳制品|伊利|205g|盒|4.50|7.00|6.50|1|8|0
            光明鲜牛奶|乳制品|光明|950ml|盒|9.50|14.80|13.80|1|5|0
            养乐多活性乳酸菌|乳制品|养乐多|100ml*5|排|8.50|12.90|12.00|1|6|0
            妙可蓝多奶酪棒|乳制品|妙可蓝多|500g|袋|29.00|45.00|42.00|1|0|0
            清风原木抽纸|日用百货|清风|120抽*3层|包|3.00|5.50|5.00|2|7|0
            洁柔卷纸|日用百货|洁柔|10卷|提|12.00|19.90|18.50|2|5|0
            舒肤佳香皂|日用百货|舒肤佳|115g|块|4.50|7.50|7.00|2|4|0
            高露洁牙膏|日用百货|高露洁|120g|支|6.00|10.50|9.80|2|4|0
            蓝月亮洗衣液|日用百货|蓝月亮|500g|袋|9.00|15.90|14.90|2|3|0
            康师傅红烧牛肉面|粮油速食|康师傅|桶装|桶|3.50|5.50|5.00|0|8|0
            统一老坛酸菜面|粮油速食|统一|桶装|桶|3.50|5.50|5.00|0|6|0
            双汇王中王火腿肠|粮油速食|双汇|60g|根|1.80|3.00|2.80|0|7|0
            金龙鱼大豆油|粮油速食|金龙鱼|1.8L|桶|22.00|32.00|30.50|2|2|0
            五常大米|粮油速食|金龙鱼|5kg|袋|32.00|49.90|47.90|2|1|0
            海天味极鲜酱油|粮油速食|海天|500ml|瓶|6.50|10.90|10.00|2|3|0
            """;

    private static final String CATS_B = "时令水果,进口水果,蔬菜蛋品,乳品烘焙,零食饮品";
    private static final String BRANDS_B = "鲜果时光,佳农,都乐,德青源,光明,桃李,农夫山泉,三只松鼠";
    private static final String SUPPLIERS_B = "绿源果蔬合作社|赵经理|13822220001|浙江省嘉兴市水果批发市场 A 区 6 号|weekly\n"
            + "鲜果进出口贸易|孙经理|13822220002|上海市外高桥保税区 3 号仓库|monthly\n"
            + "优品烘焙饮品|周经理|13822220003|上海市青浦区食品产业园 9 号|weekly";
    private static final String PRODUCTS_B = """
            红富士苹果|时令水果|鲜果时光|500g|斤|3.20|5.80|5.50|0|10|1
            海南香蕉|时令水果|鲜果时光|500g|斤|2.50|4.50|4.20|0|10|1
            赣南脐橙|时令水果|鲜果时光|500g|斤|3.80|6.80|6.50|0|8|1
            麒麟西瓜|时令水果|鲜果时光|500g|斤|1.80|3.20|3.00|0|7|1
            阳光玫瑰葡萄|时令水果|鲜果时光|500g|盒|12.00|19.80|18.80|0|6|0
            丹东草莓|时令水果|鲜果时光|250g|盒|9.00|15.80|14.80|0|6|0
            泰国金枕榴莲|进口水果|佳农|500g|斤|28.00|45.00|42.00|1|2|1
            智利车厘子|进口水果|都乐|500g|盒|32.00|52.00|49.00|1|3|0
            佳沛奇异果|进口水果|佳农|3个装|盒|12.00|19.90|18.90|1|4|0
            云南蓝莓|进口水果|都乐|125g|盒|9.50|15.90|14.90|1|5|0
            墨西哥牛油果|进口水果|都乐|2个装|盒|11.00|18.00|16.90|1|3|0
            本地西红柿|蔬菜蛋品|鲜果时光|500g|斤|2.20|3.80|3.60|0|8|1
            水果黄瓜|蔬菜蛋品|鲜果时光|500g|斤|2.80|4.80|4.50|0|6|1
            德青源鲜鸡蛋|蔬菜蛋品|德青源|10枚|盒|8.50|13.90|12.90|0|7|0
            光明优倍鲜奶|乳品烘焙|光明|950ml|盒|10.50|16.90|15.90|2|6|0
            桃李醇熟吐司|乳品烘焙|桃李|400g|袋|6.50|10.80|9.90|2|6|0
            农夫山泉NFC橙汁|零食饮品|农夫山泉|300ml|瓶|5.50|9.50|8.90|2|5|0
            三只松鼠碧根果|零食饮品|三只松鼠|100g|袋|9.00|15.90|14.90|2|0|0
            佳农椰子水|零食饮品|佳农|1L|瓶|7.50|12.90|11.90|2|4|0
            进口西柚|进口水果|都乐|500g|斤|5.00|9.50|8.90|1|0|1
            """;

    private static final String[] MEMBER_NAMES_A = {"张伟", "王芳", "李娜", "刘洋", "陈静", "杨帆", "赵磊", "黄敏", "周杰", "吴婷",
            "徐强", "孙丽", "马超", "朱琳", "胡涛", "郭燕", "何伟", "高洁", "林峰", "罗静", "郑凯", "梁雪", "谢明", "宋佳",
            "唐磊", "许晴", "邓超", "冯婷", "曹阳", "彭丹"};
    private static final String[] MEMBER_NAMES_B = {"苏晴", "卢明", "蒋欣", "蔡磊", "贾静", "丁浩", "魏敏", "薛涛", "叶琳", "阎冰",
            "余乐", "潘晨", "杜鹃", "戴雪", "夏雨", "钟灵"};

    // ==================== 主流程 ====================

    public void seedAll() {
        ensurePlatformAdmin();
        TntPlan proPlan = planMapper.selectOne(new LambdaQueryWrapper<TntPlan>().eq(TntPlan::getCode, "pro").last("LIMIT 1"));
        if (proPlan == null) throw new IllegalStateException("缺少 pro 套餐数据，请确认数据库迁移 V11 已执行");

        seedTenant("demo_a", "悦享便利店", "零售便利", proPlan.getId(), "demo_a_", "林晓明", "悦享便利店（总店）", "悦享便利店（万达店）",
                "13800010000", "admin@demo-a.storepilot.local", CATS_A, BRANDS_A, SUPPLIERS_A, PRODUCTS_A, MEMBER_NAMES_A,
                35, 20260101L, new HashSet<>(Arrays.asList(0, 2, 8)), 1, "1380000");
        seedTenant("demo_b", "鲜果时光", "生鲜水果", proPlan.getId(), "demo_b_", "苏婉清", "鲜果时光（中山路店）", "鲜果时光（滨江店）",
                "13800020000", "admin@demo-b.storepilot.local", CATS_B, BRANDS_B, SUPPLIERS_B, PRODUCTS_B, MEMBER_NAMES_B,
                28, 20260202L, new HashSet<>(Arrays.asList(0, 1, 2)), 2, "1380000");
        log.info("演示数据初始化完成。平台管理员：admin；演示租户管理员：demo_a_admin / demo_b_admin，密码来自 SEED_DEMO_PASSWORD。");
    }

    private void ensurePlatformAdmin() {
        SysUser exist = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "admin").last("LIMIT 1"));
        if (exist != null) return;
        SysUser u = new SysUser();
        u.setUsername("admin");
        u.setPasswordHash(passwordEncoder.encode(adminPassword));
        u.setName("平台管理员");
        u.setStatus("active");
        u.setIsPlatformAdmin(true);
        u.setMustChangePassword(false);
        u.setTokenVersion(0);
        u.setFailedLoginCount(0);
        userMapper.insert(u);
        log.info("已创建平台管理员账号 admin");
    }

    private record ProductDef(String name, String cat, String brand, String spec, String unit, BigDecimal cost, BigDecimal price,
                              BigDecimal memberPrice, int supplierIdx, int pop, boolean weighed) {}

    private static class PlannedLine {
        ProdSku sku;
        BigDecimal qty;
        BigDecimal price;
        BigDecimal payable;
    }

    private static class PlannedOrder {
        int storeIdx;
        LocalDate date;
        LocalDateTime time;
        MbrMember member;
        List<PlannedLine> lines = new ArrayList<>();
        String method;
        BigDecimal tendered;
        BigDecimal change;
        String orderNo;
    }

    private void seedTenant(String code, String name, String industry, Long planId, String userPrefix, String adminName,
                            String store1Name, String store2Name, String contactPhone, String contactEmail,
                            String catsCsv, String brandsCsv, String suppliersData, String productsData, String[] memberNames,
                            int historyDays, long seedValue, Set<Integer> lowCandidates, int tenantDigit, String phonePrefix) {
        if (tenantMapper.selectCount(new LambdaQueryWrapper<TntTenant>().eq(TntTenant::getCode, code)) > 0) {
            log.info("租户 {} 已存在，跳过演示数据初始化", code);
            return;
        }
        String adminUsername = userPrefix + "admin";
        TenantCreateReq req = new TenantCreateReq(code, name, industry, adminName, contactPhone, contactEmail, planId,
                adminUsername, adminName, demoPassword, store1Name, 12, true, "offline_bank_transfer", "演示租户（自动初始化）");
        CreateTenantResult created = tenantService.createTenant(req, 0L);
        Long tid = created.tenant().id();
        Long store1Id = created.storeId();
        SysUser adminUser = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, adminUsername).last("LIMIT 1"));
        Long adminId = adminUser.getId();
        List<Long> storeIds = new ArrayList<>(List.of(store1Id));
        LoginUser adminLogin = LoginUser.builder().userId(adminId).tenantId(tid).username(adminUsername).name(adminName)
                .platformAdmin(false).permissions(new LinkedHashSet<>(List.of("*"))).dataScope("all")
                .storeIds(storeIds).defaultStoreId(store1Id).build();

        AuthContext.runAs(adminLogin, () -> {
            log.info("[{}] 开始初始化演示数据...", code);
            // 1. 第二家门店
            StoreVO s2 = orgService.createStore(new StoreReq("S002", store2Name, "演示分店地址（自动生成）", "13800000002", "副店长",
                    "08:30-22:00", "active", false, LocalDate.now().minusMonths(5), "演示分店"));
            storeIds.add(s2.id());
            List<OrgStore> realStores = new ArrayList<>();
            Map<Long, OrgWarehouse> whByStore = new HashMap<>();
            for (Long sid : storeIds) {
                OrgStore st = jdbcStore(sid);
                realStores.add(st);
                OrgWarehouse wh = warehouseMapper.selectOne(new LambdaQueryWrapper<OrgWarehouse>()
                        .eq(OrgWarehouse::getTenantId, tid).eq(OrgWarehouse::getStoreId, sid).eq(OrgWarehouse::getType, "store")
                        .eq(OrgWarehouse::getStatus, "active").orderByAsc(OrgWarehouse::getId).last("LIMIT 1"));
                whByStore.put(sid, wh);
            }

            // 2. 演示员工
            Map<String, Long> roles = staffService.listRoles().stream().collect(Collectors.toMap(RoleVO::code, RoleVO::id));
            Map<String, Long> userId = new HashMap<>();
            Map<String, String> userName = new HashMap<>();
            createStaff(tid, userPrefix + "manager", "王店长", "13800010001", roles.get("store_manager"), storeIds, store1Id, userId, userName);
            createStaff(tid, userPrefix + "cashier1", "收银员小李", "13800010002", roles.get("cashier"), List.of(store1Id), store1Id, userId, userName);
            createStaff(tid, userPrefix + "cashier2", "收银员小张", "13800010003", roles.get("cashier"), List.of(s2.id()), s2.id(), userId, userName);
            createStaff(tid, userPrefix + "keeper", "库管小陈", "13800010004", roles.get("warehouse"), storeIds, store1Id, userId, userName);
            createStaff(tid, userPrefix + "buyer", "采购小赵", "13800010005", roles.get("purchaser"), storeIds, store1Id, userId, userName);

            // 3. 供应商
            List<PurSupplier> suppliers = new ArrayList<>();
            List<ProdCategory> cats = new ArrayList<>();
            List<ProdBrand> brands = new ArrayList<>();
            int sIdx = 0;
            for (String line : suppliersData.split("\n")) {
                String[] f = line.trim().split("\\|");
                if (f.length < 5) continue;
                PurSupplier sup = new PurSupplier();
                sup.setTenantId(tid);
                sup.setCode(String.format("SUP%03d", ++sIdx));
                sup.setName(f[0]);
                sup.setContactName(f[1]);
                sup.setPhone(f[2]);
                sup.setAddress(f[3]);
                sup.setSettlementType(f[4]);
                sup.setStatus("active");
                supplierMapper.insert(sup);
                suppliers.add(sup);
            }
            for (int i = 0; i < catsCsv.split(",").length; i++) {
                ProdCategory c = new ProdCategory();
                c.setTenantId(tid);
                c.setName(catsCsv.split(",")[i]);
                c.setCode(String.format("C%02d", i + 1));
                c.setParentId(0L);
                c.setSort(i + 1);
                c.setStatus("active");
                categoryMapper.insert(c);
                cats.add(c);
            }
            for (int i = 0; i < brandsCsv.split(",").length; i++) {
                ProdBrand b = new ProdBrand();
                b.setTenantId(tid);
                b.setName(brandsCsv.split(",")[i]);
                b.setStatus("active");
                b.setRemark("演示品牌");
                brandMapper.insert(b);
                brands.add(b);
            }
            Map<String, Long> catIdByName = cats.stream().collect(Collectors.toMap(ProdCategory::getName, ProdCategory::getId));
            Map<String, Long> brandIdByName = brands.stream().collect(Collectors.toMap(ProdBrand::getName, ProdBrand::getId));

            // 4. 商品 SPU / SKU
            List<ProductDef> defs = new ArrayList<>();
            for (String line : productsData.split("\n")) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                String[] f = t.split("\\|");
                defs.add(new ProductDef(f[0], f[1], f[2], f[3], f[4], new BigDecimal(f[5]), new BigDecimal(f[6]), new BigDecimal(f[7]),
                        Integer.parseInt(f[8]), Integer.parseInt(f[9]), "1".equals(f[10])));
            }
            List<ProdSku> skus = new ArrayList<>();
            Map<Long, Integer> popBySku = new HashMap<>();
            Map<Long, Integer> idxBySku = new HashMap<>();
            for (int i = 0; i < defs.size(); i++) {
                ProductDef d = defs.get(i);
                ProdSpu spu = new ProdSpu();
                spu.setTenantId(tid);
                spu.setCode(String.format("SP%03d", i + 1));
                spu.setName(d.name());
                spu.setCategoryId(catIdByName.get(d.cat()));
                spu.setBrandId(brandIdByName.get(d.brand()));
                spu.setUnit(d.unit());
                spu.setStatus("active");
                spu.setCreatedBy(adminId);
                spuMapper.insert(spu);

                ProdSku sku = new ProdSku();
                sku.setTenantId(tid);
                sku.setSpuId(spu.getId());
                sku.setCode(String.format("SK%03d", i + 1));
                sku.setName(d.name());
                sku.setSpecs(JsonUtil.toJson(List.of(Map.of("name", "规格", "value", d.spec()))));
                sku.setPrimaryBarcode(String.format("69%d%010d", tenantDigit, i + 1));
                sku.setSalePrice(d.price());
                sku.setPurchasePrice(d.cost());
                sku.setMemberPrice(d.memberPrice());
                sku.setUnit(d.unit());
                sku.setIsWeighed(d.weighed());
                sku.setDefaultSupplierId(suppliers.get(Math.min(d.supplierIdx(), suppliers.size() - 1)).getId());
                sku.setStatus("active");
                skuMapper.insert(sku);
                skus.add(sku);
                popBySku.put(sku.getId(), d.pop());
                idxBySku.put(sku.getId(), i);
            }

            // 5. 会员与等级
            List<MbrLevel> levels = levelMapper.selectList(new LambdaQueryWrapper<MbrLevel>()
                    .eq(MbrLevel::getTenantId, tid).orderByAsc(MbrLevel::getSort));
            Map<Long, MbrLevel> levelById = levels.stream().collect(Collectors.toMap(MbrLevel::getId, l -> l));
            Random rnd = new Random(seedValue);
            List<MbrMember> members = new ArrayList<>();
            for (int i = 0; i < memberNames.length; i++) {
                MbrMember m = new MbrMember();
                m.setTenantId(tid);
                m.setMemberNo(String.format("M%s%05d", code.endsWith("a") ? "A" : "B", i + 1));
                m.setName(memberNames[i]);
                m.setPhone(String.format("%s%04d", phonePrefix, (tenantDigit == 1 ? 1000 : 2000) + i + 1));
                m.setGender(i % 2 == 0 ? "female" : "male");
                m.setBirthday(LocalDate.of(1980 + rnd.nextInt(22), 1 + rnd.nextInt(12), 1 + rnd.nextInt(27)));
                int roll = rnd.nextInt(100);
                int lvIdx = roll < 12 ? 2 : (roll < 42 ? 1 : 0);
                MbrLevel lv = levels.get(Math.min(lvIdx, levels.size() - 1));
                m.setLevelId(lv.getId());
                m.setPoints(0);
                m.setBalance(NumUtil.money(ZERO));
                m.setTotalConsumed(NumUtil.money(ZERO));
                m.setOrderCount(0);
                m.setTags("[\"演示会员\"]");
                m.setStatus("active");
                m.setRegisteredStoreId(storeIds.get(rnd.nextInt(storeIds.size())));
                m.setCreatedAt(LocalDateTime.now().minusDays(20 + rnd.nextInt(160)));
                m.setUpdatedAt(m.getCreatedAt());
                memberMapper.insert(m);
                members.add(m);
            }

            // 6. 销售计划（内存中先生成，确保库存期末值可控）
            LocalDate today = LocalDate.now();
            LocalDate startDate = today.minusDays(historyDays - 1L);
            List<ProdSku> sellable = skus.stream().filter(s -> popBySku.get(s.getId()) > 0).toList();
            List<PlannedOrder> plans = new ArrayList<>();
            Map<String, BigDecimal> sold = new HashMap<>();
            for (int storeIdx = 0; storeIdx < 2; storeIdx++) {
                for (LocalDate d = startDate; !d.isAfter(today); d = d.plusDays(1)) {
                    int base = storeIdx == 0 ? 8 : 5;
                    int cnt = base + rnd.nextInt(4);
                    DayOfWeek dow = d.getDayOfWeek();
                    if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) cnt += 2;
                    if (d.equals(today)) cnt = Math.max(2, cnt / 2);
                    for (int k = 0; k < cnt; k++) {
                        PlannedOrder po = new PlannedOrder();
                        po.storeIdx = storeIdx;
                        po.date = d;
                        po.time = randomOrderTime(rnd, d, today);
                        po.member = rnd.nextInt(100) < 45 ? members.get(rnd.nextInt(members.size())) : null;
                        int lineCount = 1 + rnd.nextInt(3) + (rnd.nextInt(10) < 2 ? 1 : 0);
                        List<ProdSku> pool = new ArrayList<>(sellable);
                        for (int l = 0; l < lineCount && !pool.isEmpty(); l++) {
                            int pick = weightedPick(rnd, pool, popBySku);
                            ProdSku sku = pool.remove(pick);
                            int pop = popBySku.get(sku.getId());
                            BigDecimal qty = Boolean.TRUE.equals(sku.getIsWeighed())
                                    ? BigDecimal.valueOf(rnd.nextInt(4) + 1).multiply(new BigDecimal("0.5")).setScale(3, RoundingMode.HALF_UP)
                                    : BigDecimal.valueOf(1 + rnd.nextInt(pop >= 8 ? 4 : 3)).setScale(3, RoundingMode.HALF_UP);
                            BigDecimal price = po.member != null && sku.getMemberPrice() != null && sku.getMemberPrice().signum() > 0
                                    ? sku.getMemberPrice() : NumUtil.nz(sku.getSalePrice());
                            BigDecimal payable = NumUtil.money(price.multiply(qty));
                            if (payable.compareTo(ZERO) <= 0) continue;
                            PlannedLine pl = new PlannedLine();
                            pl.sku = sku;
                            pl.qty = qty;
                            pl.price = price;
                            pl.payable = payable;
                            po.lines.add(pl);
                            sold.merge(storeIdx + ":" + sku.getId(), qty, BigDecimal::add);
                        }
                        if (po.lines.isEmpty()) continue;
                        int payRoll = rnd.nextInt(100);
                        po.method = payRoll < 42 ? "cash" : (payRoll < 76 ? "wechat" : (payRoll < 90 ? "alipay" : "bank_card"));
                        if ("cash".equals(po.method)) {
                            BigDecimal total = po.lines.stream().map(x -> x.payable).reduce(ZERO, BigDecimal::add);
                            po.tendered = roundUpCash(total);
                            po.change = NumUtil.money(po.tendered.subtract(total));
                        }
                        plans.add(po);
                    }
                }
            }
            plans.sort(Comparator.comparing((PlannedOrder o) -> o.date).thenComparing(o -> o.time));

            // 7. 期初库存（期末目标 + 历史销量），使用移动加权平均成本
            for (int storeIdx = 0; storeIdx < 2; storeIdx++) {
                OrgStore st = realStores.get(storeIdx);
                OrgWarehouse wh = whByStore.get(st.getId());
                for (ProdSku sku : skus) {
                    int idx = idxBySku.get(sku.getId());
                    int pop = popBySku.get(sku.getId());
                    BigDecimal s = sold.getOrDefault(storeIdx + ":" + sku.getId(), ZERO);
                    BigDecimal ending;
                    if (pop == 0) {
                        ending = BigDecimal.valueOf(15 + rnd.nextInt(16));
                    } else if (lowCandidates.contains(idx)) {
                        ending = BigDecimal.valueOf(2 + rnd.nextInt(3));
                    } else {
                        BigDecimal avg = s.divide(BigDecimal.valueOf(historyDays), 2, RoundingMode.HALF_UP);
                        ending = avg.multiply(BigDecimal.valueOf(9 + rnd.nextInt(8))).setScale(0, RoundingMode.CEILING);
                        if (ending.compareTo(new BigDecimal("12")) < 0) ending = new BigDecimal("12");
                    }
                    BigDecimal opening = s.add(ending);
                    if (opening.compareTo(ZERO) > 0) {
                        stockService.applyChange(tid, wh, sku, opening, "opening", "OPEN-" + st.getCode(), sku.getPurchasePrice(),
                                adminId, adminName, "期初建账（演示数据）");
                    }
                }
            }

            // 8. 写入历史销售订单（真实扣减库存并结转成本）
            Long cashier1Id = userId.get(userPrefix + "cashier1");
            String cashier1Name = userName.get(userPrefix + "cashier1");
            Long cashier2Id = userId.get(userPrefix + "cashier2");
            String cashier2Name = userName.get(userPrefix + "cashier2");
            Map<Long, int[]> memberOrders = new HashMap<>(); // 0=orders,1=points
            Map<Long, BigDecimal> memberConsumed = new HashMap<>();
            Map<Long, LocalDateTime> memberLastVisit = new HashMap<>();
            int orderSeq = 0;
            for (PlannedOrder po : plans) {
                OrgStore st = realStores.get(po.storeIdx);
                OrgWarehouse wh = whByStore.get(st.getId());
                Long cashierId = po.storeIdx == 0 ? cashier1Id : cashier2Id;
                String cashierName = po.storeIdx == 0 ? cashier1Name : cashier2Name;
                String orderNo = OrderNoGenerator.next("SO");
                BigDecimal totalQty = ZERO, totalAmount = ZERO;
                List<SaleOrderItem> items = new ArrayList<>();
                for (PlannedLine pl : po.lines) {
                    StockChangeResult cr = stockService.applyChange(tid, wh, pl.sku, pl.qty.negate(), "sale_out", orderNo, null,
                            cashierId, cashierName, "历史销售（演示数据）");
                    totalQty = totalQty.add(pl.qty);
                    totalAmount = totalAmount.add(pl.payable);
                    SaleOrderItem it = new SaleOrderItem();
                    it.setTenantId(tid);
                    it.setSkuId(pl.sku.getId());
                    it.setSkuCode(pl.sku.getCode());
                    it.setSkuName(pl.sku.getName());
                    it.setUnit(pl.sku.getUnit());
                    it.setBarcode(pl.sku.getPrimaryBarcode());
                    it.setQty(pl.qty);
                    it.setListPrice(pl.price);
                    it.setListAmount(pl.payable);
                    it.setSalePrice(pl.payable.divide(pl.qty, 4, RoundingMode.HALF_UP));
                    it.setDiscountAmount(NumUtil.money(ZERO));
                    it.setCouponAmount(NumUtil.money(ZERO));
                    it.setPayableAmount(pl.payable);
                    it.setUnitCost(NumUtil.cost(cr.unitCost()));
                    it.setCostAmount(NumUtil.money(cr.costAmount()));
                    it.setRefundedQty(NumUtil.qty(ZERO));
                    it.setRefundedAmount(NumUtil.money(ZERO));
                    it.setCreatedAt(po.time);
                    items.add(it);
                }
                totalAmount = NumUtil.money(totalAmount);
                int pointsEarned = 0;
                if (po.member != null) {
                    MbrLevel lv = levelById.get(po.member.getLevelId());
                    if (lv != null && lv.getPointsRate() != null) {
                        pointsEarned = totalAmount.multiply(lv.getPointsRate()).setScale(0, RoundingMode.DOWN).intValue();
                    }
                }
                SaleOrder order = new SaleOrder();
                order.setTenantId(tid);
                order.setStoreId(st.getId());
                order.setWarehouseId(wh.getId());
                order.setOrderNo(orderNo);
                order.setCashierId(cashierId);
                order.setCashierName(cashierName);
                if (po.member != null) {
                    order.setMemberId(po.member.getId());
                    order.setMemberName(po.member.getName());
                    order.setMemberPhone(po.member.getPhone());
                }
                order.setStatus("paid");
                order.setTotalQty(NumUtil.qty(totalQty));
                order.setTotalAmount(totalAmount);
                order.setDiscountAmount(NumUtil.money(ZERO));
                order.setCouponAmount(NumUtil.money(ZERO));
                order.setPointsAmount(NumUtil.money(ZERO));
                order.setPayableAmount(totalAmount);
                order.setReceivedAmount(totalAmount);
                order.setChangeAmount("cash".equals(po.method) ? po.change : NumUtil.money(ZERO));
                order.setRefundedAmount(NumUtil.money(ZERO));
                order.setPointsEarned(pointsEarned);
                order.setPointsUsed(0);
                order.setPricingDetail(JsonUtil.toJson(Map.of("demo", true, "note", "演示历史订单")));
                order.setBizDate(po.date);
                order.setCreatedAt(po.time);
                order.setUpdatedAt(po.time);
                saleOrderMapper.insert(order);
                for (SaleOrderItem it : items) {
                    it.setOrderId(order.getId());
                    saleOrderItemMapper.insert(it);
                }
                SalePayment pay = new SalePayment();
                pay.setTenantId(tid);
                pay.setOrderId(order.getId());
                pay.setMethod(po.method);
                pay.setMethodName(methodName(po.method));
                pay.setAmount(totalAmount);
                pay.setTenderedAmount("cash".equals(po.method) ? po.tendered : totalAmount);
                pay.setChangeAmount("cash".equals(po.method) ? po.change : NumUtil.money(ZERO));
                pay.setStatus("success");
                pay.setRefundedAmount(NumUtil.money(ZERO));
                pay.setChannelMode("offline_record");
                pay.setPaidAt(po.time);
                pay.setCreatedAt(po.time);
                salePaymentMapper.insert(pay);

                FinPaymentRecord rec = new FinPaymentRecord();
                rec.setTenantId(tid);
                rec.setStoreId(st.getId());
                rec.setBizNo(orderNo);
                rec.setBizType("sale");
                rec.setMethod(po.method);
                rec.setMethodName(methodName(po.method));
                rec.setDirection("in");
                rec.setAmount(totalAmount);
                rec.setOperatorId(cashierId);
                rec.setOperatorName(cashierName);
                rec.setRemark("历史销售（演示数据）");
                rec.setOccurredAt(po.time);
                rec.setCreatedAt(po.time);
                finPaymentRecordMapper.insert(rec);

                if (po.member != null) {
                    int[] agg = memberOrders.computeIfAbsent(po.member.getId(), x -> new int[2]);
                    agg[0]++;
                    agg[1] += pointsEarned;
                    memberConsumed.merge(po.member.getId(), totalAmount, BigDecimal::add);
                    LocalDateTime prev = memberLastVisit.get(po.member.getId());
                    if (prev == null || po.time.isAfter(prev)) memberLastVisit.put(po.member.getId(), po.time);
                }
                if (++orderSeq % 100 == 0) log.info("[{}] 已生成历史销售订单 {} 笔", code, orderSeq);
            }

            // 9. 回写会员累计消费与积分
            for (MbrMember m : members) {
                int[] agg = memberOrders.get(m.getId());
                if (agg == null) continue;
                int pts = agg[1];
                m.setOrderCount(agg[0]);
                m.setPoints(pts);
                m.setTotalConsumed(NumUtil.money(memberConsumed.getOrDefault(m.getId(), ZERO)));
                m.setLastVisitAt(memberLastVisit.get(m.getId()));
                memberMapper.updateById(m);
                if (pts > 0) {
                    MbrPointsLog logRow = new MbrPointsLog();
                    logRow.setTenantId(tid);
                    logRow.setMemberId(m.getId());
                    logRow.setType("earn");
                    logRow.setPoints(pts);
                    logRow.setBeforePoints(0);
                    logRow.setAfterPoints(pts);
                    logRow.setRemark("历史消费积分汇总（演示数据）");
                    logRow.setOperatorId(adminId);
                    logRow.setOperatorName(adminName);
                    pointsLogMapper.insert(logRow);
                }
            }

            // 10. 库存预警规则（部分热销商品期末库存将低于预警值）
            for (int storeIdx = 0; storeIdx < 2; storeIdx++) {
                OrgStore st = realStores.get(storeIdx);
                for (ProdSku sku : skus) {
                    int idx = idxBySku.get(sku.getId());
                    int pop = popBySku.get(sku.getId());
                    BigDecimal s = sold.getOrDefault(storeIdx + ":" + sku.getId(), ZERO);
                    BigDecimal avg = s.divide(BigDecimal.valueOf(historyDays), 2, RoundingMode.HALF_UP);
                    BigDecimal minQty;
                    if (pop == 0) {
                        minQty = new BigDecimal("5");
                    } else {
                        minQty = avg.multiply(new BigDecimal("4")).setScale(0, RoundingMode.HALF_UP);
                        if (minQty.compareTo(new BigDecimal("4")) < 0) minQty = new BigDecimal("4");
                        if (lowCandidates.contains(idx) && minQty.compareTo(new BigDecimal("6")) < 0) minQty = new BigDecimal("6");
                    }
                    InvStockRule rule = new InvStockRule();
                    rule.setTenantId(tid);
                    rule.setStoreId(st.getId());
                    rule.setSkuId(sku.getId());
                    rule.setMinQty(minQty);
                    rule.setIsActive(true);
                    stockRuleMapper.insert(rule);
                }
            }

            // 11. 优惠券与促销活动
            LocalDateTime now = LocalDateTime.now();
            List<Long> drinkSnackCats = Arrays.asList(catIdByName.get(catsCsv.split(",")[0]), catIdByName.get(catsCsv.split(",")[1]));
            CouponVO cashCoupon = marketingService.saveCoupon(null, new CouponReq("满50减8全场券", "cash", new BigDecimal("8.00"),
                    new BigDecimal("50.00"), 300, 2, now.minusDays(7), now.plusDays(45), "all", List.of(), "active",
                    "全场通用，满 50 元立减 8 元（演示优惠券）"));
            CouponVO discountCoupon = marketingService.saveCoupon(null, new CouponReq("饮品零食9折券", "discount", new BigDecimal("0.90"),
                    new BigDecimal("20.00"), 200, 1, now.minusDays(7), now.plusDays(30), "category", drinkSnackCats, "active",
                    "饮品/零食类满 20 元享 9 折（演示优惠券）"));
            for (int i = 0; i < Math.min(10, members.size()); i++) {
                try {
                    marketingService.grant(cashCoupon.id(), new GrantReq(members.get(i).getId(), 1));
                } catch (Exception e) {
                    log.warn("[{}] 发放演示优惠券失败: {}", code, e.getMessage());
                }
            }
            for (int i = 0; i < Math.min(6, members.size()); i++) {
                try {
                    marketingService.grant(discountCoupon.id(), new GrantReq(members.get(i).getId(), 1));
                } catch (Exception e) {
                    log.warn("[{}] 发放演示优惠券失败: {}", code, e.getMessage());
                }
            }
            marketingService.savePromotion(null, new PromotionReq("周末满100减10", "full_reduce", new BigDecimal("100.00"),
                    new BigDecimal("10.00"), null, "all", List.of(), now.minusDays(1), now.plusDays(60), "active", 1, false,
                    "全场满 100 元减 10 元（演示活动）"));
            marketingService.savePromotion(null, new PromotionReq("饮品零食9折", "category_discount", ZERO, ZERO,
                    new BigDecimal("0.90"), "category", drinkSnackCats, now.minusDays(3), now.plusDays(60), "active", 2, false,
                    "饮品与零食类商品 9 折（演示活动）"));

            // 12. 会员储值充值（演示余额支付）
            int[] rechargeIdx = {0, 3, 5, 8, 12};
            String[] rechargeAmounts = {"500.00", "200.00", "300.00", "100.00", "1000.00"};
            for (int i = 0; i < rechargeIdx.length && rechargeIdx[i] < members.size(); i++) {
                try {
                    memberService.recharge(members.get(rechargeIdx[i]).getId(), new RechargeReq(new BigDecimal(rechargeAmounts[i]),
                            "cash", "演示储值充值"));
                } catch (Exception e) {
                    log.warn("[{}] 演示充值失败: {}", code, e.getMessage());
                }
            }

            // 13. 采购单据（含一张已入库完成的采购单与待审批采购单）
            OrgWarehouse wh1 = whByStore.get(store1Id);
            OrgWarehouse wh2 = whByStore.get(s2.id());
            try {
                var po = purchaseService.createOrder(new OrderReq(wh1.getId(), suppliers.get(0).getId(), "演示：已完成入库的采购单",
                        List.of(new OrderItemReq(skus.get(4).getId(), new BigDecimal("24"), skus.get(4).getPurchasePrice(), null),
                                new OrderItemReq(skus.get(6).getId(), new BigDecimal("24"), skus.get(6).getPurchasePrice(), null))));
                var submitted = purchaseService.submitOrder(po.header().id());
                purchaseService.approveOrder(po.header().id());
                List<ReceiveItemReq> recvItems = submitted.items().stream()
                        .map(it -> new ReceiveItemReq(it.id(), it.qty())).toList();
                purchaseService.receiveOrder(po.header().id(), new ReceiveReq(recvItems, "演示：整单验收", "seed-" + code + "-" + po.header().id()));
            } catch (Exception e) {
                log.warn("[{}] 演示采购入库单创建失败: {}", code, e.getMessage());
            }
            try {
                var po2 = purchaseService.createOrder(new OrderReq(wh1.getId(), suppliers.get(Math.min(1, suppliers.size() - 1)).getId(),
                        "演示：待审批采购单", List.of(new OrderItemReq(skus.get(16).getId(), new BigDecimal("40"), skus.get(16).getPurchasePrice(), null),
                                new OrderItemReq(skus.get(17).getId(), new BigDecimal("30"), skus.get(17).getPurchasePrice(), null))));
                purchaseService.submitOrder(po2.header().id());
            } catch (Exception e) {
                log.warn("[{}] 演示待审批采购单创建失败: {}", code, e.getMessage());
            }
            try {
                var po3 = purchaseService.createOrder(new OrderReq(wh2.getId(), suppliers.get(suppliers.size() - 1).getId(),
                        "演示：分店待审批采购单", List.of(new OrderItemReq(skus.get(22 % skus.size()).getId(), new BigDecimal("20"), skus.get(22 % skus.size()).getPurchasePrice(), null),
                                new OrderItemReq(skus.get(29 % skus.size()).getId(), new BigDecimal("10"), skus.get(29 % skus.size()).getPurchasePrice(), null))));
                purchaseService.submitOrder(po3.header().id());
            } catch (Exception e) {
                log.warn("[{}] 演示分店采购单创建失败: {}", code, e.getMessage());
            }

            // 14. 日结汇总重建
            for (Long sid : storeIds) {
                for (LocalDate d = startDate; !d.isAfter(today); d = d.plusDays(1)) {
                    dailySummaryService.rebuild(tid, sid, d);
                }
            }

            // 15. AI 建议与预测任务
            try {
                configService.setBatch(tid, Map.of(TenantConfigService.AI_SEASON_FACTOR, tenantDigit == 1 ? "1.05" : "1.00"));
                aiAnalysisService.generate(store1Id);
                aiAnalysisService.generate(s2.id());
                PageQuery pq = new PageQuery();
                pq.setPage(1);
                pq.setPageSize(5);
                PageResult<RecoVO> pending = aiAnalysisService.list(store1Id, "replenish", "pending", null, pq);
                if (!pending.items().isEmpty()) {
                    aiAnalysisService.accept(new AcceptReq(pending.items().get(0).id(), null, null, null, null, null));
                }
            } catch (Exception e) {
                log.warn("[{}] 生成演示 AI 建议失败: {}", code, e.getMessage());
            }
            try {
                List<ProdSku> fast = skus.stream().filter(s -> popBySku.get(s.getId()) > 0).toList();
                List<ProdSku> slow = skus.stream().filter(s -> popBySku.get(s.getId()) == 0).toList();
                ForecastTaskVO t1 = forecastService.createTask(new ForecastReq(store1Id, fast.get(0).getId(), 7));
                forecastService.process(t1.id());
                ForecastTaskVO t2 = forecastService.createTask(new ForecastReq(s2.id(), fast.get(Math.min(2, fast.size() - 1)).getId(), 14));
                forecastService.process(t2.id());
                if (!slow.isEmpty()) {
                    ForecastTaskVO t3 = forecastService.createTask(new ForecastReq(store1Id, slow.get(0).getId(), 7));
                    forecastService.process(t3.id());
                }
            } catch (Exception e) {
                log.warn("[{}] 生成演示预测任务失败: {}", code, e.getMessage());
            }

            // 16. 演示账号不强制首次改密，便于直接登录演示
            jdbc.update("UPDATE sys_user SET must_change_password = FALSE WHERE tenant_id = :tid",
                    new MapSqlParameterSource("tid", tid));
            log.info("[{}] 演示数据初始化完成：商品 {} 个，会员 {} 位，历史订单 {} 笔，共 {} 天", code, skus.size(), members.size(), plans.size(), historyDays);
        });
    }

    private OrgStore jdbcStore(Long id) {
        OrgStore st = new OrgStore();
        st.setId(id);
        return st;
    }

    private void createStaff(Long tid, String username, String name, String phone, Long roleId, List<Long> storeIds, Long defaultStoreId,
                             Map<String, Long> userIdMap, Map<String, String> userNameMap) {
        try {
            staffService.createUser(new UserCreateReq(username, name, phone, null, demoPassword, List.of(roleId), storeIds,
                    defaultStoreId, "演示账号"));
            SysUser u = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username).last("LIMIT 1"));
            userIdMap.put(username, u.getId());
            userNameMap.put(username, name);
        } catch (Exception e) {
            log.warn("[{}] 创建演示账号 {} 失败: {}", tid, username, e.getMessage());
        }
    }

    private LocalDateTime randomOrderTime(Random rnd, LocalDate date, LocalDate today) {
        LocalDateTime now = LocalDateTime.now();
        if (date.equals(today)) {
            LocalDateTime t = now.minusMinutes(rnd.nextInt(150) + 1L);
            if (t.toLocalDate().isBefore(today)) t = now.minusMinutes(rnd.nextInt(30) + 1L);
            if (t.isAfter(now)) t = now;
            return t;
        }
        int hour = 8 + rnd.nextInt(14);
        return LocalDateTime.of(date, LocalTime.of(hour, rnd.nextInt(60), rnd.nextInt(60)));
    }

    private int weightedPick(Random rnd, List<ProdSku> pool, Map<Long, Integer> popBySku) {
        int total = 0;
        for (ProdSku s : pool) total += Math.max(1, popBySku.getOrDefault(s.getId(), 1));
        int r = rnd.nextInt(total);
        for (int i = 0; i < pool.size(); i++) {
            r -= Math.max(1, popBySku.getOrDefault(pool.get(i).getId(), 1));
            if (r < 0) return i;
        }
        return pool.size() - 1;
    }

    private BigDecimal roundUpCash(BigDecimal amount) {
        BigDecimal step = amount.compareTo(new BigDecimal("100")) > 0 ? new BigDecimal("100")
                : (amount.compareTo(new BigDecimal("50")) > 0 ? new BigDecimal("50") : new BigDecimal("10"));
        BigDecimal[] qr = amount.divideAndRemainder(step);
        BigDecimal up = qr[0].multiply(step);
        if (qr[1].signum() > 0) up = up.add(step);
        else up = up.add(step);
        return up.setScale(2, RoundingMode.HALF_UP);
    }

    private String methodName(String method) {
        return switch (method) {
            case "cash" -> "现金";
            case "wechat" -> "微信支付";
            case "alipay" -> "支付宝";
            case "bank_card" -> "银行卡";
            case "balance" -> "会员储值余额";
            default -> method;
        };
    }
}
