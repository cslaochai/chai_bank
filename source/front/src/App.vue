<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { Bell, Coin, Connection, CreditCard, Document, Key, Lock, Money, Notebook, Postcard, Promotion, RefreshLeft, Right, SetUp, Sort, SwitchButton, TrendCharts, UserFilled, Wallet, Warning } from '@element-plus/icons-vue'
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

const navs = [
  { path: '/dashboard', label: '首页总览', icon: TrendCharts },
  { path: '/accounts', label: '账户与流水', icon: Coin },
  { path: '/transfers', label: '转账与复核', icon: Right },
  { path: '/batch', label: '批量代发', icon: SetUp },
  { path: '/operators', label: '操作员与权限', icon: UserFilled, adminOnly: true },
  { path: '/freezes', label: '冻结与止付', icon: Lock, adminOnly: true },
  { path: '/fx', label: '结售汇', icon: Sort },
  { path: '/time-deposits', label: '定期存款', icon: Wallet },
  { path: '/credits', label: '授信与贷款', icon: TrendCharts },
  { path: '/payouts', label: '出款业务', icon: Money },
  { path: '/statements', label: '对账单', icon: Document },
  { path: '/ledger', label: '记账分录', icon: Notebook },
  { path: '/authorizations', label: '卡授权监控', icon: CreditCard },
  { path: '/cards', label: '卡片管理', icon: Postcard },
  { path: '/network', label: '网络与清算', icon: Connection },
  { path: '/clearing', label: '跨境清算', icon: Promotion },
  { path: '/chargebacks', label: '拒付处理', icon: RefreshLeft },
  { path: '/ops', label: '运营与日终', icon: SetUp },
  { path: '/compliance', label: '监管报送', icon: Warning },
  { path: '/partner-keys', label: '接口密钥', icon: Key, adminOnly: true }
]

const myRole = computed(() => (auth.user?.role || '').toUpperCase())
const roleLabel = computed(() => ({ ADMIN: '管理员', CHECKER: '复核员', OPERATOR: '制单员', AUDITOR: '审计' }[myRole.value] || ''))
/** 维护类菜单只给管理员看，其余角色按业务面展示。 */
const visibleNavs = computed(() => navs.filter(n => !n.adminOnly || myRole.value === 'ADMIN'))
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
        <router-link
          v-for="n in visibleNavs"
          :key="n.path"
          :to="n.path"
          class="nav-item"
          :class="{ active: route.path === n.path }"
        >
          <el-icon><component :is="n.icon" /></el-icon>
          <span>{{ n.label }}</span>
        </router-link>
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