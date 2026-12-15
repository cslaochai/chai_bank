<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { ArrowRight, Bell, Coin, Connection, CreditCard, Document, Key, Lock, Money, Notebook, Postcard, Promotion, RefreshLeft, Right, SetUp, Sort, SwitchButton, Ticket, TrendCharts, UserFilled, Wallet, Warning } from '@element-plus/icons-vue'
import { auth, clearAuth, loadAuth } from '@/lib/auth'
import portalApi from '@/api/portal'

const route = useRoute()
const router = useRouter()

const todo = ref({ total: 0, urgent: 0, items: [] })
const todoOpen = ref(false)

async function loadTodo() {
  if (isPublic.value) return
  try {
    todo.value = await portalApi.todos()
  } catch {
    todo.value = { total: 0, urgent: 0, items: [] }
  }
}

function openTodo() {
  todoOpen.value = true
  loadTodo()
}

function gotoTodo(t) {
  todoOpen.value = false
  router.push(t.path)
}

const isPublic = computed(() => route.meta?.public === true)
const title = computed(() => route.meta?.title || '企业网银')
const user = computed(() => auth.user || {})
const initial = computed(() => (user.value.realName || user.value.username || 'U').slice(0, 1))

/** 侧栏分级：单条菜单放 path，成组的放 group + items。 */
const navs = [
  { path: '/dashboard', label: '首页总览', icon: TrendCharts },
  {
    group: 'account',
    label: '客户与账户',
    icon: Coin,
    items: [
      { path: '/customers', label: '客户管理', icon: UserFilled },
      { path: '/accounts', label: '账户与流水', icon: Coin },
      { path: '/freezes', label: '冻结与止付', icon: Lock, adminOnly: true }
    ]
  },
  {
    group: 'payment',
    label: '支付结算',
    icon: Right,
    items: [
      { path: '/transfers', label: '转账与复核', icon: Right },
      { path: '/batch', label: '批量代发', icon: SetUp },
      { path: '/payouts', label: '出款业务', icon: Money }
    ]
  },
  {
    group: 'card',
    label: '卡片与收单',
    icon: CreditCard,
    items: [
      { path: '/authorizations', label: '卡授权监控', icon: CreditCard },
      { path: '/cards', label: '卡片管理', icon: Postcard },
      { path: '/chargebacks', label: '拒付处理', icon: RefreshLeft }
    ]
  },
  {
    group: 'clearing',
    label: '清算与网络',
    icon: Connection,
    items: [
      { path: '/network', label: '网络与清算', icon: Connection },
      { path: '/clearing', label: '跨境清算', icon: Promotion }
    ]
  },
  {
    group: 'product',
    label: '存贷与外汇',
    icon: Wallet,
    items: [
      { path: '/fx', label: '结售汇', icon: Sort },
      { path: '/time-deposits', label: '定期存款', icon: Wallet },
      { path: '/credits', label: '授信与贷款', icon: TrendCharts },
      { path: '/interest', label: '活期计息', icon: Coin },
      { path: '/rates', label: '账户利率', icon: Ticket }
    ]
  },
  {
    group: 'book',
    label: '对账与会计',
    icon: Document,
    items: [
      { path: '/statements', label: '对账单', icon: Document },
      { path: '/ledger', label: '记账分录', icon: Notebook }
    ]
  },
  {
    group: 'ops',
    label: '运营与合规',
    icon: Warning,
    items: [
      { path: '/ops', label: '运营与日终', icon: SetUp },
      { path: '/compliance', label: '监管报送', icon: Warning }
    ]
  },
  {
    group: 'system',
    label: '系统管理',
    icon: UserFilled,
    items: [
      { path: '/operators', label: '操作员与权限', icon: UserFilled, adminOnly: true },
      { path: '/partner-keys', label: '接口密钥', icon: Key, adminOnly: true }
    ]
  }
]

const myRole = computed(() => (auth.user?.role || '').toUpperCase())
const roleLabel = computed(() => ({ ADMIN: '管理员', CHECKER: '复核员', OPERATOR: '制单员', AUDITOR: '审计' }[myRole.value] || ''))

/** 维护类菜单只给管理员看；组内全被过滤掉的，整组不出。 */
function allowed(item) {
  return !item.adminOnly || myRole.value === 'ADMIN'
}

const visibleNavs = computed(() =>
  navs
    .map(n => (n.path ? n : { ...n, items: (n.items || []).filter(allowed) }))
    .filter(n => n.path || (n.items && n.items.length))
)

const opened = reactive({})

/** 当前路由所在组自动展开，其余保持用户手动的开合。 */
function syncOpen() {
  for (const n of navs) {
    if (n.group && (n.items || []).some(s => s.path === route.path)) {
      opened[n.group] = true
    }
  }
}

function toggleGroup(key) {
  opened[key] = !opened[key]
}

watch(() => route.path, syncOpen, { immediate: true })
onMounted(() => {
  loadAuth()
  loadTodo()
})

async function logout() {
  await ElMessageBox.confirm('确认退出登录？', '提示', { type: 'warning' })
  clearAuth()
  router.push('/login')
}
</script>

<template>
  <div v-if="isPublic">
    <router-view />
  </div>

  <div v-else class="shell">
    <aside class="sidebar">
      <div class="brand">
        <div class="brand-mark">CB</div>
        <div>
          <div class="brand-name">ChaiBank</div>
          <div class="brand-sub">企业网银 · 资金作业</div>
        </div>
      </div>

      <nav class="nav">
        <template v-for="n in visibleNavs" :key="n.path || n.group">
          <router-link
            v-if="n.path"
            :to="n.path"
            class="nav-item"
            :class="{ active: route.path === n.path }"
          >
            <el-icon><component :is="n.icon" /></el-icon>
            <span>{{ n.label }}</span>
          </router-link>

          <div v-else class="nav-group">
            <div
              class="nav-group-head"
              :class="{ open: opened[n.group], 'in-current': n.items.some(s => s.path === route.path) }"
              @click="toggleGroup(n.group)"
            >
              <el-icon><component :is="n.icon" /></el-icon>
              <span class="nav-group-label">{{ n.label }}</span>
              <el-icon class="nav-arrow" :class="{ open: opened[n.group] }"><ArrowRight /></el-icon>
            </div>
            <div v-show="opened[n.group]" class="nav-sub">
              <router-link
                v-for="s in n.items"
                :key="s.path"
                :to="s.path"
                class="nav-item sub"
                :class="{ active: route.path === s.path }"
              >
                <el-icon><component :is="s.icon" /></el-icon>
                <span>{{ s.label }}</span>
              </router-link>
            </div>
          </div>
        </template>
      </nav>

      <div class="sidebar-foot">ChaiBank · 资金清算与账户服务</div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="topbar-left">
          <span class="topbar-title">{{ title }}</span>
          <span class="topbar-env">资金作业平台</span>
        </div>
        <div class="topbar-right">
          <span class="topbar-bell" @click="openTodo">
            <el-badge :value="todo.total" :hidden="!todo.total" :type="todo.urgent ? 'danger' : 'primary'">
              <el-icon :size="18"><Bell /></el-icon>
            </el-badge>
          </span>
          <div class="topbar-user">
            <div class="avatar"><el-icon><UserFilled /></el-icon></div>
            <span>{{ user.realName || user.username || '未登录' }}</span>
            <span class="topbar-env">{{ user.dept || '' }}</span>
            <span v-if="roleLabel" class="topbar-role">{{ roleLabel }}</span>
          </div>
          <span class="topbar-link" @click="logout">
            <el-icon style="vertical-align: -2px; margin-right: 4px"><SwitchButton /></el-icon>退出
          </span>
        </div>
      </header>

      <main class="content">
        <router-view />
      </main>

      <el-drawer v-model="todoOpen" title="待办" size="360px">
        <div class="todo-sum">
          共 <b>{{ todo.total }}</b> 项待办，其中需要尽快处理 <b>{{ todo.urgent }}</b> 项
        </div>
        <div v-for="t in todo.items" :key="t.key" class="todo-item"
             :class="{ zero: !t.count }" @click="gotoTodo(t)">
          <div class="todo-main">
            <span class="todo-dot" :class="t.level"></span>
            <span class="todo-title">{{ t.title }}</span>
          </div>
          <div class="todo-side">
            <span class="todo-count">{{ t.count }}</span>
            <el-icon><Right /></el-icon>
          </div>
          <div class="todo-hint">{{ t.hint }}</div>
        </div>
      </el-drawer>
    </div>
  </div>
</template>