<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { accountTypeText, amount, bizTypeText, money, time } from '@/lib/format'
import { loadOrgs, orgName, orgState } from '@/lib/orgs'

const accounts = ref([])
const current = ref('')
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const range = ref([])
const orgFilter = ref('')
const page = reactive({ page: 1, size: 20 })

async function loadAccounts() {
  accounts.value = await portalApi.accounts({ orgNo: orgFilter.value || undefined })
  if (!accounts.value.find(a => a.accountNo === current.value)) {
    current.value = accounts.value.length ? accounts.value[0].accountNo : ''
  }
}

async function loadTxns() {
  if (!current.value) return
  loading.value = true
  try {
    const res = await portalApi.txns(current.value, {
      from: range.value?.[0] || undefined,
      to: range.value?.[1] || undefined,
      page: page.page,
      size: page.size
    })
    rows.value = res.records || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

async function selectAccount(no) {
  current.value = no
  page.page = 1
  await loadTxns()
}

function onPage(p) {
  page.page = p
  loadTxns()
}

onMounted(async () => {
  await loadOrgs()
  await loadAccounts()
  await loadTxns()
})

/** 切换法人：重拉账户并回到第一页。 */
async function switchOrg(v) {
  orgFilter.value = v
  page.page = 1
  await loadAccounts()
  await loadTxns()
}

/** 差错冲正：生成反向红字流水，原流水留着不动。 */
async function reverse(row) {
  const { value } = await ElMessageBox.prompt(
    `${bizTypeText(row.bizType)} ${amount(row.amountMinor)} 将按反向红字冲回，冲正后不可撤销`,
    '差错冲正',
    { confirmButtonText: '确认冲正', cancelButtonText: '取消', inputValue: '清算差错调整' }
  )
  const rev = await portalApi.reverseTxn(row.txnNo, value)
  ElMessage.success(`已冲正，红字流水 ${rev.txnNo}，账户余额 ${amount(rev.balanceAfterMinor)}`)
  await loadAccounts()
  await loadTxns()
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>账户与流水</h2>
        <div class="sub">每一笔动账都带记账后余额，可直接用于对账与还原</div>
      </div>
      <el-button :loading="loading" @click="loadTxns">刷新</el-button>
    </div>

    <div class="row" style="margin-bottom: 12px">
      <el-radio-group :model-value="orgFilter" size="small" @change="switchOrg">
        <el-radio-button value="">全部机构</el-radio-button>
        <el-radio-button v-for="o in orgState.list" :key="o.orgNo" :value="o.orgNo">{{ o.orgName }}</el-radio-button>
      </el-radio-group>
    </div>

    <div class="stat-grid">
      <div
        v-for="a in accounts"
        :key="a.accountNo"
        class="stat"
        style="cursor: pointer"
        :style="current === a.accountNo ? 'border-color:#1269b5; box-shadow:0 0 0 2px rgba(18,105,181,.12)' : ''"
        @click="selectAccount(a.accountNo)"
      >
        <div class="stat-label">{{ orgName(a.orgNo) }} · {{ accountTypeText(a.accountType) }} · {{ a.currency }}</div>
        <div class="stat-value">{{ money(a.balanceMinor, a.currency) }}</div>
        <div class="stat-foot">{{ a.accountNo }}<br />{{ a.accountName }}</div>
      </div>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>账户流水</strong>
        <span class="hint">{{ current }}</span>
        <div class="spacer" />
        <el-date-picker
          v-model="range"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="起始日"
          end-placeholder="截止日"
          style="width: 260px"
          @change="page.page = 1; loadTxns()"
        />
      </div>

      <el-table v-loading="loading" :data="rows" size="small" class="mt-3">
        <el-table-column label="发生时间" width="160">
          <template #default="{ row }">{{ time(row.occurredAt) }}</template>
        </el-table-column>
        <el-table-column label="方向" width="70">
          <template #default="{ row }">
            <span :class="row.direction === 'CREDIT' ? 'money-in' : 'money-out'">
              {{ row.direction === 'CREDIT' ? '收入' : '支出' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="金额" width="130" align="right">
          <template #default="{ row }">
            <span class="money" :class="row.direction === 'CREDIT' ? 'money-in' : 'money-out'">
              {{ row.direction === 'CREDIT' ? '+' : '-' }}{{ amount(row.amountMinor) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="记账后余额" width="140" align="right">
          <template #default="{ row }"><span class="money">{{ amount(row.balanceAfterMinor) }}</span></template>
        </el-table-column>
        <el-table-column label="业务类型" width="120">
          <template #default="{ row }">{{ bizTypeText(row.bizType) }}</template>
        </el-table-column>
        <el-table-column prop="counterpartyName" label="对方户名" min-width="160" show-overflow-tooltip />
        <el-table-column prop="counterpartyAccount" label="对方账号" min-width="150" />
        <el-table-column prop="refNo" label="关联业务号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="remark" label="摘要" min-width="120" show-overflow-tooltip />
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.bizType !== 'REVERSAL'" link type="danger" @click="reverse(row)">冲正</el-button>
            <span v-else class="muted">红字</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="row mt-3">
        <div class="spacer" />
        <el-pagination
          layout="total, prev, pager, next"
          :total="total"
          :page-size="page.size"
          :current-page="page.page"
          @current-change="onPage"
        />
      </div>
    </div>
  </div>
</template>