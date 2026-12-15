import { createRouter, createWebHashHistory } from 'vue-router'
import { auth, loadAuth } from '@/lib/auth'

const routes = [
  { path: '/login', component: () => import('@/views/Login.vue'), meta: { public: true, title: '登录' } },
  { path: '/', redirect: '/dashboard' },
  { path: '/dashboard', component: () => import('@/views/Dashboard.vue'), meta: { title: '首页总览' } },
  { path: '/accounts', component: () => import('@/views/Accounts.vue'), meta: { title: '账户与流水' } },
  { path: '/customers', component: () => import('@/views/Customers.vue'), meta: { title: '客户管理' } },
  { path: '/transfers', component: () => import('@/views/Transfers.vue'), meta: { title: '转账与复核' } },
  { path: '/batch', component: () => import('@/views/BatchPay.vue'), meta: { title: '批量代发' } },
  { path: '/operators', component: () => import('@/views/Operators.vue'), meta: { title: '操作员与权限' } },
  { path: '/freezes', component: () => import('@/views/Freezes.vue'), meta: { title: '冻结与止付' } },
  { path: '/fx', component: () => import('@/views/Fx.vue'), meta: { title: '结售汇' } },
  { path: '/time-deposits', component: () => import('@/views/TimeDeposits.vue'), meta: { title: '定期存款' } },
  { path: '/credits', component: () => import('@/views/Credits.vue'), meta: { title: '授信与贷款' } },
  { path: '/interest', component: () => import('@/views/Interest.vue'), meta: { title: '活期计息' } },
  { path: '/rates', component: () => import('@/views/Rates.vue'), meta: { title: '账户利率' } },
  { path: '/payouts', component: () => import('@/views/Payouts.vue'), meta: { title: '出款业务' } },
  { path: '/statements', component: () => import('@/views/Statements.vue'), meta: { title: '对账单' } },
  { path: '/ledger', component: () => import('@/views/Ledger.vue'), meta: { title: '记账分录' } },
  { path: '/authorizations', component: () => import('@/views/Authorizations.vue'), meta: { title: '卡授权监控' } },
  { path: '/network', component: () => import('@/views/Network.vue'), meta: { title: '网络与清算' } },
    { path: '/chargebacks', component: () => import('@/views/Chargebacks.vue'), meta: { title: '拒付处理' } },
    { path: '/cards', component: () => import('@/views/Cards.vue'), meta: { title: '卡片管理' } },
    { path: '/ops', component: () => import('@/views/Ops.vue'), meta: { title: '运营与日终' } },
    { path: '/compliance', component: () => import('@/views/Compliance.vue'), meta: { title: '监管报送' } },
  { path: '/clearing', component: () => import('@/views/Clearing.vue'), meta: { title: '跨境清算' } },
  { path: '/partner-keys', component: () => import('@/views/PartnerKeys.vue'), meta: { title: '接口密钥' } },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({ history: createWebHashHistory(), routes })

router.beforeEach(to => {
  if (!auth.token) loadAuth()
  if (to.meta.public) {
    return auth.token ? '/dashboard' : true
  }
  return auth.token ? true : { path: '/login', query: { redirect: to.fullPath } }
})

export default router