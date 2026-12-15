<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { accountTypeText, amount, bizTypeText, money, time } from '@/lib/format'
import { loadOrgs, orgName, orgState } from '@/lib/orgs'
import { useDicts, dictOptions, dictText } from '@/lib/dict'

const dicts = useDicts()
const accounts = ref([])
const current = ref('')
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const range = ref([])
const orgFilter = ref('')
const page = reactive({ page: 1, size: 20 })
const filter = reactive({ direction: '', bizType: '', keyword: '', minYuan: null, maxYuan: null })
const summary = ref({ count: 0, creditMinor: 0, debitMinor: 0, netMinor: 0 })

// 业务类型下拉取后端枚举，和流水列表里的中文名同源
const bizTypes = computed(() => dictOptions(dicts, 'BizType'))

/** 业务类型中文名：优先取后端字典，字典没覆盖的码值再回退本地映射。 */
function bizText(code) {
  const t = dictText(dicts, 'BizType', code)
  return t === code ? bizTypeText(code) : t
}

/** 把页面上的筛选条件收成接口参数，金额从元换算到分。 */
function queryParams() {
  return {
    from: range.value?.[0] || undefined,
    to: range.value?.[1] || undefined,
    direction: filter.direction || undefined,
    bizType: filter.bizType || undefined,
    keyword: filter.keyword.trim() || undefined,
    minAmountMinor: filter.minYuan == null ? undefined : Math.round(filter.minYuan * 100),
    maxAmountMinor: filter.maxYuan == null ? undefined : Math.round(filter.maxYuan * 100)
  }
}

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
    const params = queryParams()
    const res = await portalApi.txns(current.value, { ...params, page: page.page, size: page.size })
    rows.value = res.records || []
    total.value = res.total || 0
    summary.value = await portalApi.txnSummary(current.value, params)
  } finally {
    loading.value = false
  }
}

/** 切账户时流水与走势一起刷。 */
async function selectAccount(no) {
  current.value = no
  page.page = 1
  await Promise.all([loadTxns(), loadTrend()])
}

/** 查询：条件变了就回第一页。 */
function search() {
  page.page = 1
  loadTxns()
}

/** 重置：清空筛选与日期，回到全量。 */
function resetFilter() {
  filter.direction = ''
  filter.bizType = ''
  filter.keyword = ''
  filter.minYuan = null
  filter.maxYuan = null
  range.value = []
  search()
}

/** 导出：后端按同一套条件生成 CSV，新窗口直接下载。 */
function exportCsv() {
  if (!current.value) return
  window.open(portalApi.txnCsvUrl(current.value, queryParams()), '_blank')
}

/* ---------- 余额走势 ---------- */

const trendDays = ref(7)
const trend = ref([])

async function loadTrend() {
  if (!current.value) return
  trend.value = await portalApi.balanceTrend(current.value, trendDays.value)
}

/** 折线点：纵向留 8 的边，横轴按天数均分。 */
const sparkPoints = computed(() => {
  const list = trend.value
  if (list.length < 2) return ''
  const vals = list.map(p => p.closingMinor)
  const min = Math.min(...vals)
  const span = Math.max(Math.max(...vals) - min, 1)
  return vals
    .map((v, i) => `${(i / (vals.length - 1)) * 100},${52 - ((v - min) / span) * 44}`)
    .join(' ')
})

const trendFirst = computed(() => (trend.value.length ? trend.value[0].closingMinor : 0))
const trendLast = computed(() => (trend.value.length ? trend.value[trend.value.length - 1].closingMinor : 0))
const trendTxn = computed(() => trend.value.reduce((s, p) => s + p.txnCount, 0))

function onPage(p) {
  page.page = p
  loadTxns()
}

onMounted(async () => {
  await loadOrgs()
  await loadAccounts()
  await Promise.all([loadTxns(), loadTrend()])
})

/** 切换法人：重拉账户并回到第一页。 */
async function switchOrg(v) {
  orgFilter.value = v
  page.page = 1
  await loadAccounts()
  await Promise.all([loadTxns(), loadTrend()])
}

/** 差错冲正：生成反向红字流水，原流水留着不动。 */
async function reverse(row) {
  const { value } = await ElMessageBox.prompt(
    `${bizText(row.bizType)} ${amount(row.amountMinor)} 将按反向红字冲回，冲正后不可撤销`,
    '差错冲正',
    { confirmButtonText: '确认冲正', cancelButtonText: '取消', inputValue: '清算差错调整' }
  )
  const rev = await portalApi.reverseTxn(row.txnNo, value)
  ElMessage.success(`已冲正，红字流水 ${rev.txnNo}，账户余额 ${amount(rev.balanceAfterMinor)}`)
  await loadAccounts()
  await loadTxns()
}

/** 回单：后端渲成一页 HTML，新窗口直接打印。 */
function receipt(row) {
  window.open(portalApi.receiptUrl(row.txnNo), '_blank')
}

/* ---------- 开户：对客 / 内部户 ---------- */

const openVisible = ref(false)
const opening = ref(false)
const customers = ref([])
const openMode = ref('CUSTOMER')
const openForm = reactive({
  customerNo: '',
  accountType: 'CORPORATE_SETTLE',
  currency: 'CNY',
  accountName: '',
  orgNo: ''
})

// 内部户：备付金、资金池、营运户、商户结算户，挂法人不挂客户
const internalForm = reactive({
  orgNo: '',
  accountType: 'PIA_CNY',
  currency: 'CNY',
  accountName: '',
  ownerRef: '',
  openingYuan: null
})

const internalTypes = [
  { value: 'PIA_CNY', label: '人民币备付金户' },
  { value: 'PIA_FX', label: '外汇备付金户' },
  { value: 'SETTLE_POOL', label: '结算资金池' },
  { value: 'OPERATING', label: '营运户' },
  { value: 'MERCHANT_SETTLE', label: '商户结算户' }
]

// 只让正常且尽调已过的客户进下拉，避免选了才被拦
async function showOpen() {
  customers.value = (await portalApi.customers({ status: 'ACTIVE' }))
    .filter(c => c.kycStatus === 'PASSED')
  openMode.value = 'CUSTOMER'
  openForm.customerNo = ''
  openForm.accountType = 'CORPORATE_SETTLE'
  openForm.currency = 'CNY'
  openForm.accountName = ''
  openForm.orgNo = ''
  internalForm.orgNo = orgFilter.value || ''
  internalForm.accountType = 'PIA_CNY'
  internalForm.currency = 'CNY'
  internalForm.accountName = ''
  internalForm.ownerRef = ''
  internalForm.openingYuan = null
  openVisible.value = true
}

async function submitOpen() {
  if (openMode.value === 'INTERNAL') {
    await submitInternal()
    return
  }
  if (!openForm.customerNo) {
    ElMessage.warning('先选客户，没有档案就去客户管理里建档')
    return
  }
  opening.value = true
  try {
    const a = await portalApi.openAccount({
      customerNo: openForm.customerNo,
      accountType: openForm.accountType,
      currency: openForm.currency,
      accountName: openForm.accountName || undefined,
      orgNo: openForm.orgNo || undefined
    })
    ElMessage.success(`已开户 ${a.accountNo}`)
    openVisible.value = false
    await loadAccounts()
    await selectAccount(a.accountNo)
  } finally {
    opening.value = false
  }
}

/** 内部户开户：必须选法人，期初按元填，后端落 OPENING 期初流水。 */
async function submitInternal() {
  if (!internalForm.orgNo) {
    ElMessage.warning('内部户要指定归属法人')
    return
  }
  opening.value = true
  try {
    const a = await portalApi.openInternalAccount({
      orgNo: internalForm.orgNo,
      accountType: internalForm.accountType,
      currency: internalForm.currency,
      accountName: internalForm.accountName || undefined,
      ownerRef: internalForm.ownerRef || undefined,
      openingMinor: internalForm.openingYuan == null ? 0 : Math.round(internalForm.openingYuan * 100)
    })
    ElMessage.success(`已开内部户 ${a.accountNo}`)
    openVisible.value = false
    await loadAccounts()
    await selectAccount(a.accountNo)
  } finally {
    opening.value = false
  }
}

/** 存款证明：按账户当前余额出具，新窗口打印。 */
function balanceCert(a) {
  window.open(portalApi.balanceCertificateUrl(a.accountNo), '_blank')
}

/** 关户：余额必须为零，关完不可恢复。 */
async function closeAccount(a) {
  const { value } = await ElMessageBox.prompt(
    `关户后账号 ${a.accountNo} 不再可用，余额与可用余额必须为零`,
    '账户关户',
    { confirmButtonText: '确认关户', cancelButtonText: '取消', inputValue: '客户申请销户' }
  )
  const r = await portalApi.closeAccount(a.accountNo, value)
  ElMessage.success(`${r.accountNo} 已关户`)
  await loadAccounts()
  await loadTxns()
}

/* ---------- 账户限额 ---------- */

const limitVisible = ref(false)
const limitSaving = ref(false)
const limitInfo = ref(null)
const limitAccount = ref(null)
const limitForm = reactive({ singleYuan: null, dailyYuan: null })

/** 打开限额弹框：库里存分，页面按元回填，留空表示不限。 */
async function showLimit(a) {
  limitAccount.value = a
  limitInfo.value = await portalApi.accountLimits(a.accountNo)
  limitForm.singleYuan = limitInfo.value.singleLimitMinor == null ? null : limitInfo.value.singleLimitMinor / 100
  limitForm.dailyYuan = limitInfo.value.dailyLimitMinor == null ? null : limitInfo.value.dailyLimitMinor / 100
  limitVisible.value = true
}

/** 今日剩余额度：未设日限额返回「不限」。 */
const limitRemaining = computed(() => {
  const v = limitInfo.value?.dailyRemainingMinor
  return v == null ? '不限' : amount(v)
})

async function submitLimit() {
  if (limitForm.singleYuan != null && limitForm.dailyYuan != null && limitForm.singleYuan > limitForm.dailyYuan) {
    ElMessage.warning('单笔限额不能大于日累计限额')
    return
  }
  limitSaving.value = true
  try {
    await portalApi.updateAccountLimits(
      limitAccount.value.accountNo,
      limitForm.singleYuan == null ? null : Math.round(limitForm.singleYuan * 100),
      limitForm.dailyYuan == null ? null : Math.round(limitForm.dailyYuan * 100)
    )
    ElMessage.success('限额已保存')
    limitVisible.value = false
    await loadAccounts()
    await loadTrend()
  } finally {
    limitSaving.value = false
  }
}

/* ---------- 余额构成与对账 ---------- */

const balVisible = ref(false)
const balInfo = ref(null)
const balAccount = ref(null)

async function showBalance(a) {
  balAccount.value = a
  balInfo.value = await portalApi.accountBalance(a.accountNo)
  balVisible.value = true
}

const reconVisible = ref(false)
const reconInfo = ref(null)
const reconAccount = ref(null)
const reconLoading = ref(false)
const reconForm = reactive({ from: '', to: '' })

/** 对账弹框，默认本月 1 日到今天。 */
async function showRecon(a) {
  reconAccount.value = a
  const now = new Date()
  const pad = n => String(n).padStart(2, '0')
  reconForm.from = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-01`
  reconForm.to = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
  reconVisible.value = true
  await runRecon()
}

async function runRecon() {
  reconLoading.value = true
  try {
    reconInfo.value = await portalApi.accountRecon(reconAccount.value.accountNo, {
      from: reconForm.from || undefined,
      to: reconForm.to || undefined
    })
  } finally {
    reconLoading.value = false
  }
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
      <el-button type="primary" @click="showOpen">开户</el-button>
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
        <div class="stat-foot">
          {{ a.accountNo }}<br />{{ a.accountName }}
          <div v-if="a.status === 'CLOSED'" class="muted">已关户 · {{ a.closeReason }}</div>
          <div v-else-if="a.singleLimitMinor || a.dailyLimitMinor" class="muted">
            限额 单笔 {{ a.singleLimitMinor ? amount(a.singleLimitMinor) : '不限' }} · 日 {{ a.dailyLimitMinor ? amount(a.dailyLimitMinor) : '不限' }}
          </div>
          <div v-if="a.status !== 'CLOSED'" class="stat-act">
            <el-button link type="primary" size="small" @click.stop="showLimit(a)">限额</el-button>
            <el-button link type="primary" size="small" @click.stop="showBalance(a)">余额构成</el-button>
            <el-button link type="primary" size="small" @click.stop="showRecon(a)">对账</el-button>
            <el-button link type="primary" size="small" @click.stop="balanceCert(a)">存款证明</el-button>
            <el-button link type="danger" size="small" @click.stop="closeAccount(a)">关户</el-button>
          </div>
        </div>
      </div>
    </div>

    <el-dialog v-model="openVisible" title="开户" width="520px" :close-on-click-modal="false">
      <el-radio-group v-model="openMode" size="small" style="margin-bottom: 14px">
        <el-radio-button value="CUSTOMER">对客开户</el-radio-button>
        <el-radio-button value="INTERNAL">内部户开户</el-radio-button>
      </el-radio-group>

      <el-form v-if="openMode === 'CUSTOMER'" label-width="86px">
        <el-form-item label="客户">
          <el-select v-model="openForm.customerNo" filterable placeholder="选客户（仅正常且尽调已过）" style="width: 100%">
            <el-option v-for="c in customers" :key="c.customerNo"
                       :label="`${c.customerName}（${c.customerNo}）`" :value="c.customerNo" />
          </el-select>
        </el-form-item>
        <el-form-item label="账户类型">
          <el-select v-model="openForm.accountType" style="width: 100%">
            <el-option label="对公结算户" value="CORPORATE_SETTLE" />
            <el-option label="对私结算户" value="PERSONAL_SETTLE" />
          </el-select>
        </el-form-item>
        <el-form-item label="币种">
          <el-select v-model="openForm.currency" style="width: 100%">
            <el-option v-for="c in ['CNY', 'USD', 'EUR', 'HKD', 'SGD']" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item label="户名">
          <el-input v-model="openForm.accountName" placeholder="不填按客户名+类型自动拼" />
        </el-form-item>
        <el-form-item label="归属法人">
          <el-select v-model="openForm.orgNo" clearable placeholder="不填报客户档案上的法人" style="width: 100%">
            <el-option v-for="o in orgState.list" :key="o.orgNo" :label="o.orgName" :value="o.orgNo" />
          </el-select>
        </el-form-item>
      </el-form>

      <el-form v-else label-width="86px">
        <el-form-item label="归属法人">
          <el-select v-model="internalForm.orgNo" placeholder="必选，分境内 / 境外" style="width: 100%">
            <el-option v-for="o in orgState.list" :key="o.orgNo" :label="`${o.orgName}（${o.orgNo}）`" :value="o.orgNo" />
          </el-select>
        </el-form-item>
        <el-form-item label="账户类型">
          <el-select v-model="internalForm.accountType" style="width: 100%">
            <el-option v-for="t in internalTypes" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="币种">
          <el-select v-model="internalForm.currency" style="width: 100%">
            <el-option v-for="c in ['CNY', 'USD', 'EUR', 'HKD', 'SGD']" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item label="户名">
          <el-input v-model="internalForm.accountName" placeholder="不填按法人名+类型自动拼" />
        </el-form-item>
        <el-form-item label="归属方">
          <el-input v-model="internalForm.ownerRef" placeholder="商户结算户填商户号，不填记 BANK_SELF" />
        </el-form-item>
        <el-form-item label="期初余额">
          <el-input-number v-model="internalForm.openingYuan" :min="0" :controls="false"
                           placeholder="0" style="width: 160px" />
          <span class="muted" style="margin-left: 8px">元，落一笔期初流水</span>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="openVisible = false">取消</el-button>
        <el-button type="primary" :loading="opening" @click="submitOpen">
          {{ openMode === 'INTERNAL' ? '确认开内部户' : '确认开户' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="limitVisible" title="账户限额" width="460px">
      <div class="muted" style="margin-bottom: 10px">
        {{ limitAccount?.accountNo }} · {{ limitAccount?.accountName }}
      </div>
      <el-form label-width="96px">
        <el-form-item label="单笔限额">
          <el-input-number v-model="limitForm.singleYuan" :min="0" :controls="false" placeholder="不限" style="width: 160px" />
          <span class="muted" style="margin-left: 8px">元，留空不限</span>
        </el-form-item>
        <el-form-item label="日累计限额">
          <el-input-number v-model="limitForm.dailyYuan" :min="0" :controls="false" placeholder="不限" style="width: 160px" />
          <span class="muted" style="margin-left: 8px">元，留空不限</span>
        </el-form-item>
        <el-form-item label="今日已出账">
          <span>{{ amount(limitInfo?.todayDebitMinor || 0) }}</span>
          <span class="muted" style="margin-left: 12px">剩余 {{ limitRemaining }}</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="limitVisible = false">取消</el-button>
        <el-button type="primary" :loading="limitSaving" @click="submitLimit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="balVisible" title="余额构成" width="620px">
      <div class="muted" style="margin-bottom: 10px">
        {{ balAccount?.accountNo }} · {{ balAccount?.accountName }}
      </div>
      <div v-if="balInfo" class="stat-grid" style="margin-bottom: 12px">
        <div class="stat">
          <div class="stat-label">账面余额</div>
          <div class="stat-value">{{ money(balInfo.balanceMinor, balInfo.currency) }}</div>
          <div class="stat-foot">流水记账后余额的最后一笔</div>
        </div>
        <div class="stat">
          <div class="stat-label">可用余额</div>
          <div class="stat-value">{{ money(balInfo.availableMinor, balInfo.currency) }}</div>
          <div class="stat-foot">扣掉部分冻结后可出款</div>
        </div>
        <div class="stat">
          <div class="stat-label">冻结合计</div>
          <div class="stat-value">{{ money(balInfo.frozenMinor, balInfo.currency) }}</div>
          <div class="stat-foot">{{ balInfo.partialCount }} 笔部分冻结</div>
        </div>
        <div class="stat">
          <div class="stat-label">出款状态</div>
          <div class="stat-value" :class="balInfo.payable ? 'money-in' : 'money-out'">
            {{ balInfo.payable ? '可付' : '受限' }}
          </div>
          <div class="stat-foot">全额冻结 {{ balInfo.fullFreezeCount }} · 止付 {{ balInfo.stopPayCount }}</div>
        </div>
      </div>
      <div v-if="balInfo && balInfo.unexplainedFrozenMinor !== 0" class="hint" style="color: #c45656">
        账面与可用差 {{ amount(balInfo.unexplainedFrozenMinor) }}，在冻登记里找不到对应，需查历史冻结或手工调账
      </div>
      <div v-if="balInfo" class="hint mt-2">
        今日已出账 {{ amount(balInfo.todayDebitMinor) }}，单笔限额
        {{ balInfo.singleLimitMinor ? amount(balInfo.singleLimitMinor) : '不限' }}，日累计剩余
        {{ balInfo.dailyRemainingMinor == null ? '不限' : amount(balInfo.dailyRemainingMinor) }}
      </div>
      <el-table v-if="balInfo" :data="balInfo.details" size="small" class="mt-3">
        <el-table-column prop="freezeNo" label="冻结号" width="200" show-overflow-tooltip />
        <el-table-column prop="freezeTypeLabel" label="类型" width="90" />
        <el-table-column label="金额" width="120" align="right">
          <template #default="{ row }">{{ row.amountMinor ? amount(row.amountMinor) : '-' }}</template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="120" show-overflow-tooltip />
        <el-table-column label="到期" width="150">
          <template #default="{ row }">{{ row.expireAt ? time(row.expireAt) : '长期' }}</template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="balVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="reconVisible" title="账户对账" width="760px">
      <div class="row" style="margin-bottom: 12px">
        <span class="muted">{{ reconAccount?.accountNo }} · {{ reconAccount?.accountName }}</span>
        <div class="spacer" />
        <el-date-picker v-model="reconForm.from" type="date" value-format="YYYY-MM-DD" placeholder="起始日" style="width: 150px" />
        <el-date-picker v-model="reconForm.to" type="date" value-format="YYYY-MM-DD" placeholder="截止日" style="width: 150px" />
        <el-button size="small" :loading="reconLoading" @click="runRecon">重算</el-button>
      </div>
      <div v-if="reconInfo" v-loading="reconLoading">
        <el-tag :type="reconInfo.balanced ? 'success' : 'danger'" style="margin-bottom: 10px">
          {{ reconInfo.balanced ? '三方一致' : '存在差异' }}
        </el-tag>
        <span class="hint">
          余额差额 {{ reconInfo.balanceDiffMinor == null ? '不适用' : amount(reconInfo.balanceDiffMinor) }} · 余额链断裂 {{ reconInfo.breakCount }} 处 ·
          分录差 {{ reconInfo.entryCountDiff }} 条 / {{ amount(reconInfo.entryAmountDiffMinor) }}
        </span>
        <el-table :data="[{ ...reconInfo }]" size="small" class="mt-3" :show-header="false">
          <el-table-column prop="openingMinor" label="期初" width="150" align="right">
            <template #default="{ row }">期初 {{ amount(row.openingMinor) }}</template>
          </el-table-column>
          <el-table-column label="入账" width="150" align="right">
            <template #default="{ row }">入 {{ amount(row.creditMinor) }}</template>
          </el-table-column>
          <el-table-column label="出账" width="150" align="right">
            <template #default="{ row }">出 {{ amount(row.debitMinor) }}</template>
          </el-table-column>
          <el-table-column label="应得期末" width="160" align="right">
            <template #default="{ row }">应得 {{ amount(row.closingByFlowMinor) }}</template>
          </el-table-column>
          <el-table-column label="账面期末" min-width="160" align="right">
            <template #default="{ row }">账面 {{ amount(row.closingMinor) }}</template>
          </el-table-column>
        </el-table>
        <div class="hint mt-2">
          {{ reconInfo.txnCount }} 笔流水，应落 {{ reconInfo.expectEntryCount }} 条分录，实际
          {{ reconInfo.entryCount }} 条
        </div>
        <el-table v-if="reconInfo.breaks && reconInfo.breaks.length" :data="reconInfo.breaks" size="small" class="mt-3">
          <el-table-column prop="txnNo" label="流水号" width="220" show-overflow-tooltip />
          <el-table-column label="时间" width="150">
            <template #default="{ row }">{{ time(row.occurredAt) }}</template>
          </el-table-column>
          <el-table-column prop="direction" label="方向" width="80" />
          <el-table-column label="金额" width="120" align="right">
            <template #default="{ row }">{{ amount(row.amountMinor) }}</template>
          </el-table-column>
          <el-table-column label="记账后余额" width="140" align="right">
            <template #default="{ row }">{{ amount(row.balanceAfterMinor) }}</template>
          </el-table-column>
          <el-table-column label="按前笔推算" min-width="140" align="right">
            <template #default="{ row }">{{ amount(row.expectedMinor) }}</template>
          </el-table-column>
        </el-table>
      </div>
      <template #footer>
        <el-button @click="reconVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <div class="card mt-4">
      <div class="row">
        <strong>账户流水</strong>
        <span class="hint">{{ current }}</span>
        <div class="spacer" />
        <el-button size="small" @click="exportCsv">导出</el-button>
      </div>

      <div class="spark-box">
        <div class="row">
          <strong>近 {{ trendDays }} 日余额</strong>
          <el-radio-group v-model="trendDays" size="small" @change="loadTrend">
            <el-radio-button :value="7">7 日</el-radio-button>
            <el-radio-button :value="30">30 日</el-radio-button>
          </el-radio-group>
          <span class="hint">{{ trendTxn }} 笔动账</span>
          <div class="spacer" />
          <span class="hint">
            期初 {{ amount(trendFirst) }} → 最新 <b>{{ amount(trendLast) }}</b>
          </span>
        </div>
        <svg class="spark" viewBox="0 0 100 56" preserveAspectRatio="none">
          <polyline
            :points="sparkPoints"
            fill="none"
            stroke="#1269b5"
            stroke-width="1.5"
            vector-effect="non-scaling-stroke"
          />
        </svg>
        <div class="row spark-axis">
          <span>{{ trend[0]?.date }}</span>
          <div class="spacer" />
          <span>{{ trend[trend.length - 1]?.date }}</span>
        </div>
      </div>

      <div class="row mt-3" style="flex-wrap: wrap; gap: 8px">
        <el-date-picker
          v-model="range"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="起始日"
          end-placeholder="截止日"
          style="width: 240px"
          @change="search"
        />
        <el-select v-model="filter.direction" clearable placeholder="方向" style="width: 100px" @change="search">
          <el-option label="收入" value="CREDIT" />
          <el-option label="支出" value="DEBIT" />
        </el-select>
        <el-select v-model="filter.bizType" clearable filterable placeholder="业务类型" style="width: 150px" @change="search">
          <el-option v-for="b in bizTypes" :key="b.code" :label="b.label" :value="b.code" />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="流水号 / 对方户名 / 摘要"
          clearable
          style="width: 220px"
          @keyup.enter="search"
          @clear="search"
        />
        <el-input-number v-model="filter.minYuan" :min="0" :controls="false" placeholder="金额从" style="width: 105px" />
        <span class="muted">—</span>
        <el-input-number v-model="filter.maxYuan" :min="0" :controls="false" placeholder="金额到" style="width: 105px" />
        <el-button type="primary" size="small" @click="search">查询</el-button>
        <el-button size="small" @click="resetFilter">重置</el-button>
      </div>

      <div class="row mt-3 txn-sum">
        <span>共 <b>{{ summary.count }}</b> 笔</span>
        <span class="money-in">收入 {{ amount(summary.creditMinor) }}</span>
        <span class="money-out">支出 {{ amount(summary.debitMinor) }}</span>
        <span>净额 <b :class="summary.netMinor >= 0 ? 'money-in' : 'money-out'">{{ amount(summary.netMinor) }}</b></span>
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
          <template #default="{ row }">{{ bizText(row.bizType) }}</template>
        </el-table-column>
        <el-table-column prop="counterpartyName" label="对方户名" min-width="160" show-overflow-tooltip />
        <el-table-column prop="counterpartyAccount" label="对方账号" min-width="150" />
        <el-table-column prop="refNo" label="关联业务号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="remark" label="摘要" min-width="120" show-overflow-tooltip />
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="receipt(row)">回单</el-button>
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