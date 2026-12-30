export interface MenuItem {
  path: string
  title: string
  icon: string
  perm?: string
}

export interface MenuGroup {
  group: string
  items: MenuItem[]
}

export const tenantMenus: MenuGroup[] = [
  {
    group: '经营总览',
    items: [
      { path: '/dashboard', title: '经营看板', icon: 'Odometer', perm: 'dashboard:view' },
      { path: '/pos', title: 'POS 收银', icon: 'ShoppingCart', perm: 'pos:use' }
    ]
  },
  {
    group: '商品与库存',
    items: [
      { path: '/products', title: '商品管理', icon: 'Goods', perm: 'product:view' },
      { path: '/products/taxonomy', title: '分类与品牌', icon: 'CollectionTag', perm: 'product:view' },
      { path: '/inventory/stock', title: '库存查询', icon: 'Box', perm: 'inventory:view' },
      { path: '/inventory/logs', title: '库存流水', icon: 'Tickets', perm: 'inventory:view' },
      { path: '/inventory/warnings', title: '库存预警', icon: 'Bell', perm: 'inventory:view' },
      { path: '/inventory/stocktakes', title: '库存盘点', icon: 'List', perm: 'inventory:view' },
      { path: '/inventory/transfers', title: '门店调拨', icon: 'Switch', perm: 'inventory:view' },
      { path: '/inventory/adjustments', title: '报损报溢', icon: 'EditPen', perm: 'inventory:view' }
    ]
  },
  {
    group: '采购管理',
    items: [
      { path: '/purchase/orders', title: '采购订单', icon: 'Document', perm: 'purchase:view' },
      { path: '/purchase/receipts', title: '采购入库', icon: 'Box', perm: 'purchase:view' },
      { path: '/purchase/returns', title: '采购退货', icon: 'RefreshLeft', perm: 'purchase:view' },
      { path: '/purchase/suppliers', title: '供应商', icon: 'OfficeBuilding', perm: 'purchase:view' }
    ]
  },
  {
    group: '销售与会员',
    items: [
      { path: '/sales/orders', title: '销售订单', icon: 'List', perm: 'sale:view' },
      { path: '/sales/refunds', title: '退款管理', icon: 'RefreshLeft', perm: 'sale:view' },
      { path: '/sales/shifts', title: '交班管理', icon: 'Clock', perm: 'sale:shift' },
      { path: '/members', title: '会员管理', icon: 'User', perm: 'member:view' },
      { path: '/members/levels', title: '会员等级', icon: 'Medal', perm: 'member:view' },
      { path: '/marketing/coupons', title: '优惠券', icon: 'Ticket', perm: 'marketing:view' },
      { path: '/marketing/grants', title: '发券记录', icon: 'Postcard', perm: 'marketing:view' },
      { path: '/marketing/promotions', title: '促销活动', icon: 'Present', perm: 'marketing:view' }
    ]
  },
  {
    group: '数据与智能',
    items: [
      { path: '/reports', title: '经营报表', icon: 'TrendCharts', perm: 'report:view' },
      { path: '/ai', title: 'AI 智能中心', icon: 'MagicStick', perm: 'ai:use' }
    ]
  },
  {
    group: '系统管理',
    items: [
      { path: '/system/stores', title: '门店与仓库', icon: 'Shop', perm: 'store:manage' },
      { path: '/system/staff', title: '员工管理', icon: 'UserFilled', perm: 'staff:view' },
      { path: '/system/roles', title: '角色权限', icon: 'Lock', perm: 'staff:view' },
      { path: '/system/messages', title: '消息中心', icon: 'Message', perm: '' },
      { path: '/system/tenant', title: '租户设置', icon: 'Setting', perm: 'setting:manage' },
      { path: '/system/login-logs', title: '登录日志', icon: 'Key', perm: 'staff:view' },
      { path: '/system/audit-logs', title: '审计日志', icon: 'Notebook', perm: 'audit:view' }
    ]
  }
]

export const platformMenus: MenuGroup[] = [
  {
    group: '平台运营',
    items: [
      { path: '/platform', title: '平台概览', icon: 'DataAnalysis' },
      { path: '/platform/tenants', title: '租户管理', icon: 'OfficeBuilding' },
      { path: '/platform/plans', title: '套餐管理', icon: 'PriceTag' },
      { path: '/platform/audit-logs', title: '平台审计', icon: 'Notebook' }
    ]
  }
]
