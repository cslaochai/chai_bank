<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { accountTypeText, amount, money, time } from '@/lib/format'
import { loadOrgs, orgName } from '@/lib/orgs'

const accounts = ref([])
const summary = ref({})
const rates = ref([])
const rows = ref([])
const loading = ref(false)
const running = ref(false)
const bizDate = ref('')
const current = ref('')

const pendingAccounts = computed(() => accounts.value.filter(a => a.status === 'ACTIVE' && a.balanceMinor > 0))

// 有余额的正常户排前面，其次是冻结户，已关户沉底，避免空户占屏
const sortedAccounts = computed(() => {
  const rank = a => {
    if (a.status === 'ACTIVE' && a.balanceMinor > 0) return 0
    if (a.status === 'ACTIVE') return 1
    if (a.status === 'FROZEN') return 2
    return 3
  }
  return [...accounts.value].sort((x, y) => rank(x) - rank(y) || y.balanceMinor - x.balanceMinor)
})

async function load() {
  loading.value = true
  try {
    summary.value = await portalApi.interestSummary()
    accounts.value = await portalApi.interestAccounts()
    rates.value = summary.value.rates || []
    if (!current.value) {
      const first = pendingAccounts.value[0]
      current.value = first ? first.accountNo : ''
    }
    await loadAccruals()
  } finally {
    loading.value = false
  }
}

async function loadAccruals() {
  rows.value = current.value ? await portalApi.interestAccruals(current.value) : []
}

async function pick(no) {
  current.value = no
  await loadAccruals()
}

/** 计提：同一天重复点只算一次，后端按账号+日期去重。 */
async function accrue() {
  running.value = true
  try {
    const r = await portalApi.interestAccrue(bizDate.value || undefined)
    ElMessage.success(`计提完成：${r.accrued} 户，合计 ${amount(r.totalMinor)}，跳过 ${r.skipped} 户`)
    await load()
  } finally {
    running.value = false
  }
}

async function settle(a) {
  await ElMessageBox.confirm(
    `把 ${a.accountNo} 累计 ${amount(a.pendingMinor)} 的利息结入余额，结完明细转已结息`,
    '单户结息',
    { confirmButtonText: '确认结息', cancelButtonText: '取消' }
  )
  const r = await portalApi.interestSettle(a.accountNo)
  ElMessage.success(`已结息 ${amount(r.interestMinor)}，余额 ${amount(r.balanceAfterMinor)}`)
  await load()
}

async function settleAll() {
  if (!summary.value.pendingAccounts) {
    ElMessage.warning('当前没有待结息账户')
    return
  }
  await ElMessageBox.confirm(
    `对 ${summary.value.pendingAccounts} 个账户批量结息，合计 ${amount(summary.value.pendingMinor)}`,
    '批量结息',
    { confirmButtonText: '确认结息', cancelButtonText: '取消' }
  )
  const r = await portalApi.interestSettleAll()
  ElMessage.success(`已结息 ${r.settled} 户，合计 ${amount(r.totalMinor)}，失败 ${r.failed} 户`)
  await load()
}

onMounted(async () => {
  await loadOrgs()
  await load()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>活期计息</h2>
        <div class="sub">按日终余额计提，累计后结息入账；计提一天一条，结息汇成一笔流水</div>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">待结息合计</div>
        <div class="stat-value">{{ amount(summary.pendingMinor || 0) }}</div>
        <div class="stat-foot">{{ summary.pendingAccounts || 0 }} 个账户有未入账利息</div>
      </div>
      <div class="stat">
        <div class="stat-label">已结息合计</div>
        <div class="stat-value">{{ amount(summary.settledMinor || 0) }}</div>
        <div class="stat-foot">累计计提 {{ summary.accrualCount || 0 }} 条</div>
      </div>
      <div class="stat">
        <div class="stat-label">计息基数</div>
        <div class="stat-value">{{ summary.daysOfYear || 365 }}<small>天</small></div>
        <div class="stat-foot">日息 = 余额 × 年化 ÷ 基数，四舍五入到分</div>
      </div>
      <div class="stat">
        <div class="stat-label">人民币活期挂牌</div>
        <div class="stat-value">{{ (rates.find(r => r.currency === 'CNY')?.annualRate ?? '-') }}<small>%</small></div>
        <div class="stat-foot">利率按币种维护，可换版本</div>
      </div>
    </div>

    <div class="card">
      <div class="row">
        <strong>计提与结息</strong>
        <div class="spacer" />
        <el-date-picker v-model="bizDate" type="date" value-format="YYYY-MM-DD" placeholder="计提日，不填按今天"
                        style="width: 200px" />
        <el-button type="primary" :loading="running" @click="accrue">计提</el-button>
        <el-button type="warning" plain @click="settleAll">全部结息</el-button>
      </div>
      <div class="hint mt-2">计提只算状态正常且有余额的对客结算户、备付金户与商户结算户；资金池与营运户内部户不计息</div>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>账户利息</strong>
        <div class="spacer" />
        <span class="hint">点一行看该户计提明细</span>
      </div>
      <el-table v-loading="loading" :data="sortedAccounts" size="small" class="mt-3"
                :row-class-name="({ row }) => row.accountNo === current ? 'row-active' : ''"
                @row-click="row => pick(row.accountNo)">
        <el-table-column prop="accountNo" label="账号" width="170" />
        <el-table-column label="户名" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.accountName }}</template>
        </el-table-column>
        <el-table-column label="机构" width="150">
          <template #default="{ row }">{{ orgName(row.orgNo) }}</template>
        </el-table-column>
        <el-table-column label="类型" width="110">
          <template #default="{ row }">{{ accountTypeText(row.accountType) }}</template>
        </el-table-column>
        <el-table-column label="余额" width="150" align="right">
          <template #default="{ row }"><span class="money">{{ money(row.balanceMinor, row.currency) }}</span></template>
        </el-table-column>
        <el-table-column label="待结息" width="120" align="right">
          <template #default="{ row }">
            <span class="money money-in">{{ amount(row.pendingMinor) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="已计提" width="90" align="right">
          <template #default="{ row }">{{ row.pendingDays || 0 }} 天</template>
        </el-table-column>
        <el-table-column label="年化" width="80" align="right">
          <template #default="{ row }">{{ row.annualRate ?? '-' }}%</template>
        </el-table-column>
        <el-table-column label="计息" width="70">
          <template #default="{ row }">
            <span :class="row.takesInterest ? 'money-in' : 'muted'">{{ row.takesInterest ? '是' : '否' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">{{ row.status === 'ACTIVE' ? '正常' : row.status === 'FROZEN' ? '冻结' : '已关户' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.pendingMinor > 0" link type="primary" @click.stop="settle(row)">结息</el-button>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>计提明细</strong>
        <span class="hint">{{ current || '未选账户' }}</span>
      </div>
      <el-table :data="rows" size="small" class="mt-3">
        <el-table-column prop="bizDate" label="计提日" width="120" />
        <el-table-column label="计息本金" width="150" align="right">
          <template #default="{ row }"><span class="money">{{ amount(row.principalMinor) }}</span></template>
        </el-table-column>
        <el-table-column label="年化" width="80" align="right">
          <template #default="{ row }">{{ row.annualRate }}%</template>
        </el-table-column>
        <el-table-column label="计提利息" width="120" align="right">
          <template #default="{ row }"><span class="money money-in">{{ amount(row.interestMinor) }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">{{ row.status === 'SETTLED' ? '已结息' : '已计提' }}</template>
        </el-table-column>
        <el-table-column prop="settleNo" label="结息流水" min-width="200" show-overflow-tooltip />
        <el-table-column label="结息时间" width="160">
          <template #default="{ row }">{{ row.settledAt ? time(row.settledAt) : '-' }}</template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>