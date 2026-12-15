<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText, dictOptions } from '@/lib/dict'
import { money, time } from '@/lib/format'

const dicts = useDicts()

const accounts = ref([])
const credits = ref([])
const loans = ref([])
const summary = ref({})
const loading = ref(false)
const filter = reactive({ status: '' })

const draw = reactive({
  creditNo: '',
  accountNo: '',
  amountYuan: 0,
  termDays: 90,
  remark: ''
})

const creditForm = reactive({
  customerNo: '',
  customerName: '',
  totalYuan: 0,
  annualRate: 3.85,
  expireDate: '',
  remark: ''
})

const customers = ref([])

// 选中客户后把名称带过去，开立授信时以客户号为准，重名也不会挂错户
function pickCustomer(no) {
  const c = customers.value.find(x => x.customerNo === no)
  creditForm.customerName = c ? c.customerName : ''
}

const selected = computed(() => credits.value.find(c => c.creditNo === draw.creditNo))

const freeMinor = computed(() => {
  const c = selected.value
  return c ? c.totalMinor - c.usedMinor : 0
})

const previewInterest = computed(() => {
  const c = selected.value
  const amount = Math.round(Number(draw.amountYuan || 0) * 100)
  const days = Number(draw.termDays || 0)
  if (!c || amount <= 0 || days <= 0) return 0
  return Math.round(amount * Number(c.annualRate) * days / (100 * 365))
})

async function load() {
  loading.value = true
  try {
    credits.value = await portalApi.credits()
    loans.value = await portalApi.loans()
    summary.value = await portalApi.loanSummary()
    customers.value = await portalApi.customers({ status: 'ACTIVE' })
    if (!draw.creditNo && credits.value.length) {
      const usable = credits.value.find(c => c.status === 'ACTIVE')
      if (usable) draw.creditNo = usable.creditNo
    }
  } finally {
    loading.value = false
  }
  refreshEstimates()
}

const shownLoans = computed(() =>
  filter.status ? loans.value.filter(l => l.status === filter.status) : loans.value
)

function accLabel(a) {
  return `${a.accountNo}・${a.currency}・${a.accountName || a.accountType}`
}

function creditTag(code) {
  if (code === 'ACTIVE') return 'success'
  if (code === 'FROZEN') return 'warning'
  return 'info'
}

function loanTag(code) {
  if (code === 'ACTIVE') return 'success'
  if (code === 'OVERDUE') return 'danger'
  return 'info'
}

function usedPct(c) {
  if (!c.totalMinor) return 0
  return Math.min(100, Math.round((c.usedMinor / c.totalMinor) * 100))
}

async function submitDraw() {
  if (!draw.creditNo) {
    ElMessage.warning('先选授信')
    return
  }
  if (!draw.accountNo) {
    ElMessage.warning('选放款入账账户')
    return
  }
  const amount = Math.round(Number(draw.amountYuan || 0) * 100)
  if (amount <= 0) {
    ElMessage.warning('填一下放款金额')
    return
  }
  if (amount > freeMinor.value) {
    ElMessage.warning(`可用额度只剩 ${money(freeMinor.value)}`)
    return
  }
  await portalApi.loanDraw({
    creditNo: draw.creditNo,
    accountNo: draw.accountNo,
    amountMinor: amount,
    termDays: Number(draw.termDays),
    operator: localStorage.getItem('chaibank.maker') || 'chen',
    remark: draw.remark
  })
  ElMessage.success('放款已入账')
  draw.amountYuan = 0
  draw.remark = ''
  accounts.value = await portalApi.accounts()
  await load()
}

async function submitCredit() {
  const total = Math.round(Number(creditForm.totalYuan || 0) * 100)
  if (!creditForm.customerName.trim()) {
    ElMessage.warning('填客户名称')
    return
  }
  if (total <= 0) {
    ElMessage.warning('填授信总额')
    return
  }
  await portalApi.creditOpen({
    customerNo: creditForm.customerNo,
    customerName: creditForm.customerName,
    totalMinor: total,
    annualRate: Number(creditForm.annualRate),
    expireDate: creditForm.expireDate || undefined,
    operator: localStorage.getItem('chaibank.maker') || 'chen',
    remark: creditForm.remark
  })
  ElMessage.success('授信已开立')
  creditForm.customerNo = ''
  creditForm.customerName = ''
  creditForm.totalYuan = 0
  creditForm.remark = ''
  await load()
}

async function repay(row) {
  const interest = row.interestEstimateMinor
  await ElMessageBox.confirm(
    `结清 ${row.loanNo}？本金 ${money(row.amountMinor - row.repaidMinor)}，利息 ${money(interest)}`,
    '确认还款',
    { type: 'warning' }
  )
  await portalApi.loanRepay(row.loanNo, {
    operator: localStorage.getItem('chaibank.maker') || 'li',
    remark: '到期结清'
  })
  ElMessage.success('已结清，额度已释放')
  accounts.value = await portalApi.accounts()
  await load()
}

async function backdate(row) {
  await portalApi.loanBackdate(row.loanNo, 30)
  ElMessage.success('放款日与到期日各前移 30 天')
  await load()
}

async function runOverdue() {
  const r = await portalApi.loanOverdue()
  ElMessage.success(`逾期扫描完成，本次转逾期 ${r.marked || 0} 笔`)
  await load()
}

async function changeCredit(row, status) {
  await portalApi.creditStatus(row.creditNo, status)
  ElMessage.success(`授信已置为${dictText(dicts, 'CreditStatus', status)}`)
  await load()
}

onMounted(async () => {
  accounts.value = await portalApi.accounts()
  await load()
  refreshEstimates()
})

function refreshEstimates() {
  const today = new Date()
  loans.value.forEach(l => {
    if (l.status === 'REPAID') {
      l.interestEstimateMinor = l.paidInterestMinor
      return
    }
    const start = new Date(l.drawdownDate)
    const days = Math.max(0, Math.round((today - start) / 86400000))
    l.interestEstimateMinor = Math.round(
      (l.amountMinor - l.repaidMinor) * Number(l.annualRate) * days / (100 * 365)
    )
  })
}

/* ---------- 还款计划 ---------- */
/** 还款方式走字典，字典未到之前用本地兜底，避免下拉是空的。 */
const repayMethods = computed(() => {
  const items = dictOptions(dicts, 'RepayMethod')
  if (items.length) return items
  return [
    { code: 'EQUAL_INSTALLMENT', label: '等额本息' },
    { code: 'EQUAL_PRINCIPAL', label: '等额本金' },
    { code: 'INTEREST_ONLY', label: '按月付息到期还本' }
  ]
})
const plan = reactive({ visible: false, loanNo: '', method: 'EQUAL_INSTALLMENT', loading: false, data: null })

async function openPlan(row) {
  plan.loanNo = row.loanNo
  plan.method = row.repayMethod || 'EQUAL_INSTALLMENT'
  plan.visible = true
  plan.data = null
  await loadPlan()
}

async function loadPlan() {
  plan.loading = true
  try {
    plan.data = await portalApi.loanSchedule(plan.loanNo, plan.method)
  } finally {
    plan.loading = false
  }
}

function planRowTag(row) {
  if (row.paid) return 'info'
  if (row.overdue) return 'danger'
  return 'success'
}

function planRowText(row) {
  if (row.paid) return '已结清'
  if (row.overdue) return '已逾期'
  return '待还'
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>授信与贷款</h2>
        <div class="sub">提款占用授信额度、资金进活期户，还款按实际天数结息并释放额度</div>
      </div>
      <div class="row">
        <el-button @click="runOverdue">逾期扫描</el-button>
        <el-button @click="load()">刷新</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">授信总额</div>
        <div class="stat-value">{{ money(summary.creditTotalMinor || 0) }}</div>
        <div class="stat-foot">{{ summary.creditCount || 0 }} 户生效授信</div>
      </div>
      <div class="stat">
        <div class="stat-label">可用额度</div>
        <div class="stat-value">{{ money(summary.creditFreeMinor || 0) }}</div>
        <div class="stat-foot">已用 {{ money(summary.creditUsedMinor || 0) }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">在贷余额</div>
        <div class="stat-value">{{ money(summary.outstandingMinor || 0) }}</div>
        <div class="stat-foot">今日放款 {{ money(summary.drawnTodayMinor || 0) }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">逾期本金</div>
        <div class="stat-value">{{ money(summary.overdueMinor || 0) }}</div>
        <div class="stat-foot">已收利息 {{ money(summary.interestTotalMinor || 0) }}</div>
      </div>
    </div>

    <div class="row" style="align-items: flex-start; gap: 16px">
      <div class="card" style="flex: 1; min-width: 420px">
        <div style="font-weight: 600; margin-bottom: 10px">提款放款</div>
        <el-form label-width="96px" size="small">
          <el-form-item label="授信">
            <el-select v-model="draw.creditNo" filterable style="width: 100%" placeholder="选可用授信">
              <el-option v-for="c in credits.filter(x => x.status === 'ACTIVE')" :key="c.creditNo"
                         :label="`${c.creditNo}・${c.customerName}・余 ${money(c.totalMinor - c.usedMinor)}`"
                         :value="c.creditNo" />
            </el-select>
          </el-form-item>
          <el-form-item label="入账账户">
            <el-select v-model="draw.accountNo" filterable style="width: 100%" placeholder="选人民币活期户">
              <el-option v-for="a in accounts.filter(x => x.currency === 'CNY')" :key="a.accountNo"
                         :label="accLabel(a)" :value="a.accountNo" />
            </el-select>
          </el-form-item>
          <el-form-item label="放款金额">
            <el-input v-model="draw.amountYuan" type="number"><template #append>元</template></el-input>
          </el-form-item>
          <el-form-item label="期限">
            <el-input v-model="draw.termDays" type="number"><template #append>天</template></el-input>
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="draw.remark" placeholder="选填" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="submitDraw">放款</el-button>
            <span class="hint" style="margin-left: 10px">
              利率 {{ selected ? Number(selected.annualRate).toFixed(2) + '%' : '-' }}，到期预估利息
              {{ money(previewInterest) }}
            </span>
          </el-form-item>
        </el-form>
      </div>

      <div class="card" style="flex: 1; min-width: 380px">
        <div style="font-weight: 600; margin-bottom: 10px">开立授信</div>
        <el-form label-width="96px" size="small">
          <el-form-item label="客户名称">
            <el-select v-model="creditForm.customerNo" filterable placeholder="选择客户" @change="pickCustomer">
              <el-option v-for="c in customers" :key="c.customerNo"
                         :label="`${c.customerName}（${c.customerNo}）`" :value="c.customerNo" />
            </el-select>
          </el-form-item>
          <el-form-item label="授信总额">
            <el-input v-model="creditForm.totalYuan" type="number"><template #append>元</template></el-input>
          </el-form-item>
          <el-form-item label="执行利率">
            <el-input v-model="creditForm.annualRate" type="number"><template #append>%</template></el-input>
          </el-form-item>
          <el-form-item label="额度到期">
            <el-input v-model="creditForm.expireDate" placeholder="yyyy-MM-dd，不填默认一年" />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="creditForm.remark" placeholder="选填" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="submitCredit">开立授信</el-button>
          </el-form-item>
        </el-form>
      </div>
    </div>

    <div class="card" style="margin-top: 16px">
      <div style="font-weight: 600; margin-bottom: 10px">授信额度</div>
      <el-table :data="credits" size="small">
        <el-table-column prop="creditNo" label="授信编号" width="185" />
        <el-table-column prop="customerName" label="客户" min-width="220" show-overflow-tooltip />
        <el-table-column label="额度" width="130" align="right">
          <template #default="{ row }">{{ money(row.totalMinor) }}</template>
        </el-table-column>
        <el-table-column label="已用 / 占用比" width="170">
          <template #default="{ row }">
            <div class="hint" style="margin-bottom: 2px">{{ money(row.usedMinor) }}</div>
            <el-progress :percentage="usedPct(row)" :show-text="false" :stroke-width="4" />
          </template>
        </el-table-column>
        <el-table-column label="可用" width="130" align="right">
          <template #default="{ row }">{{ money(row.totalMinor - row.usedMinor) }}</template>
        </el-table-column>
        <el-table-column label="利率" width="80" align="right">
          <template #default="{ row }">{{ Number(row.annualRate).toFixed(2) }}%</template>
        </el-table-column>
        <el-table-column prop="expireDate" label="额度到期" width="110" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="creditTag(row.status)">
              {{ dictText(dicts, 'CreditStatus', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'ACTIVE'" link size="small"
                       @click="changeCredit(row, 'FROZEN')">冻结</el-button>
            <el-button v-if="row.status === 'FROZEN'" link type="primary" size="small"
                       @click="changeCredit(row, 'ACTIVE')">恢复</el-button>
            <el-button link size="small" @click="changeCredit(row, 'CLOSED')">关闭</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card" style="margin-top: 16px">
      <div class="row" style="margin-bottom: 12px">
        <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 150px">
          <el-option v-for="o in [{ code: 'ACTIVE', label: '在贷' }, { code: 'OVERDUE', label: '逾期' }, { code: 'REPAID', label: '已结清' }]"
                     :key="o.code" :label="o.label" :value="o.code" />
        </el-select>
        <span class="hint">利息按放款日到还款日实际天数、一年 365 天计</span>
      </div>
      <el-table v-loading="loading" :data="shownLoans" size="small">
        <el-table-column prop="loanNo" label="借据号" width="200" />
        <el-table-column prop="creditNo" label="授信编号" width="185" />
        <el-table-column prop="accountNo" label="入账账户" width="155" />
        <el-table-column label="本金" width="130" align="right">
          <template #default="{ row }">{{ money(row.amountMinor) }}</template>
        </el-table-column>
        <el-table-column label="利率" width="80" align="right">
          <template #default="{ row }">{{ Number(row.annualRate).toFixed(2) }}%</template>
        </el-table-column>
        <el-table-column label="放款 / 到期" width="195">
          <template #default="{ row }">{{ row.drawdownDate }} → {{ row.dueDate }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="loanTag(row.status)">
              {{ dictText(dicts, 'LoanStatus', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="应付利息" width="110" align="right">
          <template #default="{ row }">
            <span v-if="row.status === 'REPAID'">{{ money(row.paidInterestMinor) }}</span>
            <span v-else class="hint">{{ money(row.interestEstimateMinor || 0) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="结清" width="150">
          <template #default="{ row }">
            <span :class="row.repaidAt ? '' : 'hint'">{{ row.repaidAt ? time(row.repaidAt) : '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="215" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openPlan(row)">还款计划</el-button>
            <template v-if="row.status !== 'REPAID'">
              <el-button link type="primary" size="small" @click="repay(row)">结清</el-button>
              <el-button link size="small" @click="backdate(row)">回拨 30 天</el-button>
            </template>
            <span v-else class="hint">已结束</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-drawer v-model="plan.visible" title="还款计划" size="820px">
      <div class="row" style="margin-bottom: 12px">
        <el-select v-model="plan.method" style="width: 190px" @change="loadPlan">
          <el-option v-for="m in repayMethods" :key="m.code" :label="m.label" :value="m.code" />
        </el-select>
        <span class="hint">{{ plan.loanNo }} · 换方式可试算，实际扣款仍按借据上的方式</span>
      </div>
      <div v-if="plan.data" class="plan-sum">
        <span>本金 <b>{{ money(plan.data.principalMinor) }}</b></span>
        <span>年化 <b>{{ Number(plan.data.annualRate).toFixed(2) }}%</b></span>
        <span>期数 <b>{{ plan.data.termMonths }}</b></span>
        <span>利息合计 <b>{{ money(plan.data.totalInterestMinor) }}</b></span>
        <span>本息合计 <b>{{ money(plan.data.totalRepayMinor) }}</b></span>
        <span>已结清 <b>{{ plan.data.paidPeriods }} / {{ plan.data.termMonths }}</b> 期</span>
      </div>
      <el-table v-loading="plan.loading" :data="plan.data ? plan.data.installments : []" size="small" max-height="520">
        <el-table-column prop="period" label="期次" width="60" align="right" />
        <el-table-column prop="dueDate" label="应还日" width="110" />
        <el-table-column label="应还本金" width="120" align="right">
          <template #default="{ row }">{{ money(row.principalMinor) }}</template>
        </el-table-column>
        <el-table-column label="应还利息" width="110" align="right">
          <template #default="{ row }">{{ money(row.interestMinor) }}</template>
        </el-table-column>
        <el-table-column label="应还合计" width="120" align="right">
          <template #default="{ row }">{{ money(row.totalMinor) }}</template>
        </el-table-column>
        <el-table-column label="剩余本金" width="130" align="right">
          <template #default="{ row }">{{ money(row.remainPrincipalMinor) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="planRowTag(row)">{{ planRowText(row) }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>
