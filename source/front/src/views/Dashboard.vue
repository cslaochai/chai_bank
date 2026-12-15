<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import portalApi from '@/api/portal'
import TrendChart from '@/components/TrendChart.vue'
import { accountTypeText, authResultText, authResultType, money, time } from '@/lib/format'
import { loadOrgs, orgName, orgState, regionText } from '@/lib/orgs'

const overview = ref(null)
const stats = ref(null)
const auths = ref([])
const trend = ref({ days: 7, points: [] })
const trendDays = ref(7)
const loading = ref(false)
const orgs = orgState

const piaCny = computed(() => {
  if (!overview.value) return 0
  return overview.value.accounts
    .filter(a => a.accountType === 'PIA_CNY')
    .reduce((sum, a) => sum + Number(a.balanceMinor), 0)
})

const piaFx = computed(() => {
  if (!overview.value) return 0
  return overview.value.accounts
    .filter(a => a.accountType === 'PIA_FX')
    .reduce((sum, a) => sum + Number(a.balanceMinor), 0)
})

const approvalRate = computed(() => {
  if (!overview.value || !overview.value.todayAuths) return '-'
  return ((overview.value.approvedAuths / overview.value.todayAuths) * 100).toFixed(1) + '%'
})

async function load() {
  loading.value = true
  try {
    overview.value = await portalApi.overview()
    stats.value = await portalApi.stats()
    auths.value = await portalApi.auths(8)
    trend.value = await portalApi.trend(trendDays.value)
  } finally {
    loading.value = false
  }
}

async function loadTrend() {
  trend.value = await portalApi.trend(trendDays.value)
}

const trendLabels = computed(() => trend.value.points.map(p => p.date.slice(5)))

const authSeries = computed(() => [
  { name: '授权笔数', color: '#409eff', type: 'bar', values: trend.value.points.map(p => p.authCount) },
  { name: '通过笔数', color: '#67c23a', type: 'bar', values: trend.value.points.map(p => p.authApproved) }
])

const amountSeries = computed(() => [
  { name: '授权金额', color: '#409eff', type: 'line', values: trend.value.points.map(p => p.authAmountMinor / 100) },
  { name: '清算金额', color: '#e6a23c', type: 'line', values: trend.value.points.map(p => p.clearingAmountMinor / 100) }
])

const flowSeries = computed(() => [
  { name: '入账', color: '#67c23a', type: 'bar', values: trend.value.points.map(p => p.creditMinor / 100) },
  { name: '出账', color: '#f56c6c', type: 'bar', values: trend.value.points.map(p => p.debitMinor / 100) }
])

const clearingCountSeries = computed(() => [
  { name: '清算报文', color: '#909399', type: 'bar', values: trend.value.points.map(p => p.clearingCount) }
])

const asInt = v => String(Math.round(v))
const asYuan = v => {
  const n = Number(v)
  if (n >= 100000000) return (n / 100000000).toFixed(1).replace(/\.0$/, '') + '亿'
  if (n >= 10000) return (n / 10000).toFixed(0) + '万'
  return String(Math.round(n))
}

watch(trendDays, loadTrend)

onMounted(async () => {
  await loadOrgs()
  await load()
})
</script>

<template>
  <div v-loading="loading">
    <div class="page-head">
      <div>
        <h2>首页总览</h2>
        <div class="sub">备付金与清算资金的全景视图，数据实时取自账户流水</div>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>

    <div class="card" style="margin-bottom: 16px">
      <div class="row">
        <strong>双法人</strong>
        <span class="hint">同一套系统既当境内发卡行，也当境外发卡行；卡走哪家由 BIN 段决定</span>
      </div>
      <div class="stat-grid mt-3">
        <div v-for="o in orgs.list" :key="o.orgNo" class="stat">
          <div class="stat-label">{{ regionText(o.region) }} · {{ o.orgNo }}</div>
          <div class="stat-value" style="font-size: 17px">{{ o.orgName }}</div>
          <div class="stat-foot">BIN {{ o.binPrefix }} · 本位币 {{ o.baseCurrency }} · {{ o.bic }}</div>
        </div>
      </div>
    </div>

    <div class="card" style="margin-bottom: 16px">
      <div class="row">
        <strong>运营看板</strong>
        <span class="hint">营业日 {{ stats?.bizDate || '-' }} · 当日清算、卡、工单汇总，取自然日口径</span>
      </div>
      <div class="stat-grid mt-3">
        <div class="stat">
          <div class="stat-label">当日报文</div>
          <div class="stat-value">{{ stats?.clearingToday || 0 }}</div>
          <div class="stat-foot">被拒 {{ stats?.clearingRejected || 0 }} · 排队提交 {{ stats?.clearingPending || 0 }}</div>
        </div>
        <div class="stat">
          <div class="stat-label">排队待放行</div>
          <div class="stat-value">{{ stats?.queuePending || 0 }}</div>
          <div class="stat-foot">额度补充后由调度器自动重试</div>
        </div>
        <div class="stat">
          <div class="stat-label">在途拒付</div>
          <div class="stat-value">{{ stats?.chargebackOpen || 0 }}</div>
          <div class="stat-foot">已发起未答复 + 已申驳待仲裁</div>
        </div>
        <div class="stat">
          <div class="stat-label">在用卡</div>
          <div class="stat-value">{{ stats?.cardsActive || 0 }}</div>
          <div class="stat-foot">卡总数 {{ stats?.cardsTotal || 0 }}</div>
        </div>
        <div class="stat">
          <div class="stat-label">差错工单</div>
          <div class="stat-value">{{ stats?.ticketsOpen || 0 }}</div>
          <div class="stat-foot">处理中 {{ stats?.ticketsProcessing || 0 }}</div>
        </div>
      </div>
    </div>

    <div class="stat-grid">
      <div class="stat">
        <div class="stat-label">人民币备付金</div>
        <div class="stat-value">{{ money(piaCny) }}</div>
        <div class="stat-foot">外汇备付金另计 {{ money(piaFx, 'USD') }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日收入</div>
        <div class="stat-value money-in">{{ money(overview?.todayCreditMinor || 0) }}</div>
        <div class="stat-foot">清算入账与退汇入账</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日支出</div>
        <div class="stat-value money-out">{{ money(overview?.todayDebitMinor || 0) }}</div>
        <div class="stat-foot">出款与手续费扣账</div>
      </div>
      <div class="stat">
        <div class="stat-label">待处理出款</div>
        <div class="stat-value">{{ overview?.pendingPayouts ?? 0 }}<small>笔</small></div>
        <div class="stat-foot">受理未终态，自动推进中</div>
      </div>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>近日走势</strong>
        <span class="hint">授权、清算、出入账按自然日切片，末位是今天</span>
        <div class="spacer" />
        <el-radio-group v-model="trendDays" size="small">
          <el-radio-button :value="7">7 天</el-radio-button>
          <el-radio-button :value="14">14 天</el-radio-button>
          <el-radio-button :value="30">30 天</el-radio-button>
        </el-radio-group>
      </div>
      <div class="chart-grid mt-3">
        <div class="chart-box">
          <div class="chart-title">授权笔数 <span class="chart-sub">通过 / 请求</span></div>
          <TrendChart :labels="trendLabels" :series="authSeries" :formatter="asInt" :height="170" />
        </div>
        <div class="chart-box">
          <div class="chart-title">授权与清算金额 <span class="chart-sub">元，多币种未折算</span></div>
          <TrendChart :labels="trendLabels" :series="amountSeries" :formatter="asYuan" :height="170" />
        </div>
        <div class="chart-box">
          <div class="chart-title">出入账 <span class="chart-sub">元</span></div>
          <TrendChart :labels="trendLabels" :series="flowSeries" :formatter="asYuan" :height="170" />
        </div>
        <div class="chart-box">
          <div class="chart-title">清算报文笔数 <span class="chart-sub">含回执与退汇</span></div>
          <TrendChart :labels="trendLabels" :series="clearingCountSeries" :formatter="asInt" :height="170" />
        </div>
      </div>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>账户余额</strong>
        <span class="hint">账户类型与归属主体由核心系统维护</span>
        <div class="spacer" />
        <span class="hint">今日授权 {{ overview?.todayAuths ?? 0 }} 笔 · 通过率 {{ approvalRate }} · 3DS {{ overview?.threeDsAuths ?? 0 }} 笔</span>
      </div>

      <el-table :data="overview?.accounts || []" size="small" class="mt-3">
        <el-table-column prop="accountNo" label="账号" min-width="170" />
        <el-table-column prop="accountName" label="户名" min-width="240" show-overflow-tooltip />
        <el-table-column label="机构" width="125">
          <template #default="{ row }">{{ orgName(row.orgNo) }}</template>
        </el-table-column>
        <el-table-column label="类型" width="130">
          <template #default="{ row }">{{ accountTypeText(row.accountType) }}</template>
        </el-table-column>
        <el-table-column prop="currency" label="币种" width="70" />
        <el-table-column label="账面余额" width="170" align="right">
          <template #default="{ row }">
            <span class="money">{{ money(row.balanceMinor, row.currency) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="可用余额" width="170" align="right">
          <template #default="{ row }">
            <span class="money">{{ money(row.availableMinor, row.currency) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === 'ACTIVE' ? '正常' : row.status }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>最近授权</strong>
        <span class="hint">收单机构送来的卡授权请求</span>
        <div class="spacer" />
        <router-link to="/authorizations" class="hint">查看全部</router-link>
      </div>
      <el-table :data="auths" size="small" class="mt-3">
        <el-table-column prop="authNo" label="授权号" min-width="180" />
        <el-table-column prop="cardNoMasked" label="卡号" min-width="160" />
        <el-table-column label="金额" width="140" align="right">
          <template #default="{ row }">{{ money(row.amountMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column prop="merchantName" label="商户" min-width="150" show-overflow-tooltip />
        <el-table-column label="发卡行" width="100">
          <template #default="{ row }">{{ orgName(row.orgNo) }}</template>
        </el-table-column>
        <el-table-column label="结果" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="authResultType(row.result)">{{ authResultText(row.result) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="responseCode" label="应答码" width="90" />
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>