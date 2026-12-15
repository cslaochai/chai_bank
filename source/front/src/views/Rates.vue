<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { auth } from '@/lib/auth'
import { accountTypeText, amount, money, time } from '@/lib/format'

const me = computed(() => auth.user?.realName || auth.user?.username || 'admin')

const summary = ref({})
const products = ref([])
const agreements = ref([])
const accounts = ref([])
const loading = ref(false)
const filterAccount = ref('')
const saving = ref(false)

const productDlg = reactive({ open: false, mode: 'create', form: blankProduct() })
const signDlg = reactive({ open: false, form: blankSign() })
const probe = reactive({ accountNo: '', date: '', result: null })

function blankProduct() {
  return {
    productCode: '',
    productName: '',
    accountType: 'PIA_CNY',
    currency: 'CNY',
    annualRate: 0.35,
    minBalanceYuan: null,
    remark: ''
  }
}

function blankSign() {
  return {
    accountNo: '',
    productCode: '',
    annualRate: null,
    effectiveFrom: '',
    remark: ''
  }
}

/** 档位按账户类型和币种圈定适用范围，签约时不匹配后端会直接挡掉。 */
const accountTypes = [
  { value: 'PIA_CNY', label: '人民币备付金户' },
  { value: 'PIA_FX', label: '外币备付金户' },
  { value: 'CORPORATE_SETTLE', label: '对公结算户' },
  { value: 'MERCHANT_SETTLE', label: '商户结算户' }
]

const activeProducts = computed(() => products.value.filter(p => p.status === 'ACTIVE'))

const signAccount = computed(() => accounts.value.find(a => a.accountNo === signDlg.form.accountNo))
const signProduct = computed(() => products.value.find(p => p.productCode === signDlg.form.productCode))

async function load() {
  loading.value = true
  try {
    summary.value = await portalApi.rateSummary()
    products.value = (await portalApi.rateProducts()).records || []
    agreements.value = await portalApi.rateAgreements(filterAccount.value || undefined)
  } finally {
    loading.value = false
  }
}

async function loadAccounts() {
  accounts.value = await portalApi.accounts()
}

function openCreate() {
  productDlg.mode = 'create'
  productDlg.form = blankProduct()
  productDlg.open = true
}

function openEdit(row) {
  productDlg.mode = 'edit'
  productDlg.form = {
    productCode: row.productCode,
    productName: row.productName,
    accountType: row.accountType,
    currency: row.currency || '',
    annualRate: row.annualRate,
    minBalanceYuan: row.minBalanceMinor ? row.minBalanceMinor / 100 : null,
    remark: row.remark || ''
  }
  productDlg.open = true
}

async function saveProduct() {
  const f = productDlg.form
  const body = {
    productCode: f.productCode.trim(),
    productName: f.productName.trim(),
    accountType: f.accountType,
    currency: f.currency || null,
    annualRate: f.annualRate,
    minBalanceMinor: f.minBalanceYuan ? Math.round(Number(f.minBalanceYuan) * 100) : null,
    remark: f.remark || null,
    operator: me.value
  }
  saving.value = true
  try {
    if (productDlg.mode === 'create') {
      await portalApi.rateProductCreate(body)
      ElMessage.success('档位已建立')
    } else {
      await portalApi.rateProductUpdate(body.productCode, body)
      ElMessage.success('档位已更新')
    }
    productDlg.open = false
    await load()
  } finally {
    saving.value = false
  }
}

async function toggle(row) {
  const next = row.status === 'ACTIVE' ? 'CLOSED' : 'ACTIVE'
  if (next === 'CLOSED') {
    await ElMessageBox.confirm(
      `停用后该档位不能再签新协议，已有协议不受影响。确认停用 ${row.productName}？`,
      '停用档位',
      { confirmButtonText: '确认停用', cancelButtonText: '取消' }
    )
  }
  await portalApi.rateProductStatus(row.productCode, next)
  ElMessage.success(next === 'ACTIVE' ? '档位已启用' : '档位已停用')
  await load()
}

function openSign(accountNo) {
  signDlg.form = blankSign()
  signDlg.form.accountNo = accountNo || filterAccount.value || ''
  signDlg.open = true
}

/** 选完档位把挂牌价带进年化，允许手工上下浮动。 */
function onPickProduct(code) {
  const p = products.value.find(x => x.productCode === code)
  if (p) signDlg.form.annualRate = p.annualRate
}

async function submitSign() {
  const f = signDlg.form
  if (!f.accountNo) {
    ElMessage.warning('请先选账户')
    return
  }
  const body = {
    accountNo: f.accountNo,
    productCode: f.productCode,
    annualRate: f.annualRate ?? null,
    effectiveFrom: f.effectiveFrom || null,
    operator: me.value,
    remark: f.remark || null
  }
  saving.value = true
  try {
    const r = await portalApi.rateSign(body)
    ElMessage.success(`已签约 ${r.agreementNo}，年化 ${r.annualRate}%`)
    signDlg.open = false
    await load()
  } finally {
    saving.value = false
  }
}

async function terminate(row) {
  const { value } = await ElMessageBox.prompt('填写解约原因，写进协议备注', '解除协议', {
    confirmButtonText: '确认解约',
    cancelButtonText: '取消',
    inputPlaceholder: '如：客户调整定价、账户关户'
  })
  await portalApi.rateTerminate(row.agreementNo, me.value, value)
  ElMessage.success('协议已解除')
  await load()
}

async function queryEffective() {
  if (!probe.accountNo) {
    ElMessage.warning('请先选账户')
    return
  }
  probe.result = await portalApi.rateEffective(probe.accountNo, probe.date || undefined)
}

function rangeText(row) {
  return row.effectiveTo ? `${row.effectiveFrom} ~ ${row.effectiveTo}` : `${row.effectiveFrom} 起`
}

onMounted(async () => {
  await Promise.all([loadAccounts(), load()])
  const first = accounts.value.find(a => a.accountNo === '6217000000000001')
    || accounts.value.find(a => a.status === 'ACTIVE')
  if (first) probe.accountNo = first.accountNo
  await queryEffective()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>账户利率</h2>
        <div class="sub">档位定产品价，协议定账户价；计息先看协议，没有协议再回币种挂牌</div>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">利率档位</div>
        <div class="stat-value">{{ summary.activeProductCount || 0 }}<small>/ {{ summary.productCount || 0 }}</small></div>
        <div class="stat-foot">生效 / 全部</div>
      </div>
      <div class="stat">
        <div class="stat-label">账户协议</div>
        <div class="stat-value">{{ summary.agreementCount || 0 }}<small>份</small></div>
        <div class="stat-foot">在执行 {{ summary.activeAgreementCount || 0 }} 份</div>
      </div>
      <div class="stat">
        <div class="stat-label">协议均价</div>
        <div class="stat-value">
          {{ summary.avgAgreementRate ?? '-' }}<small>%</small>
        </div>
        <div class="stat-foot">在执行协议按份算术平均</div>
      </div>
      <div class="stat">
        <div class="stat-label">人民币挂牌</div>
        <div class="stat-value">
          {{ (summary.listedRates || []).find(r => r.currency === 'CNY')?.annualRate ?? '-' }}<small>%</small>
        </div>
        <div class="stat-foot">无协议账户按币种挂牌执行</div>
      </div>
    </div>

    <div class="card">
      <div class="row">
        <strong>利率档位</strong>
        <div class="spacer" />
        <el-button type="primary" @click="openCreate">新建档位</el-button>
      </div>
      <div class="hint mt-2">档位按账户类型圈定适用范围，币种留空表示不限；起存额按日均余额控制</div>
      <el-table :data="products" size="small" class="mt-3">
        <el-table-column prop="productCode" label="档位代码" width="170" />
        <el-table-column prop="productName" label="档位名称" min-width="130" />
        <el-table-column label="适用账户" width="140">
          <template #default="{ row }">{{ row.accountType ? accountTypeText(row.accountType) : '不限' }}</template>
        </el-table-column>
        <el-table-column label="币种" width="80">
          <template #default="{ row }">{{ row.currency || '不限' }}</template>
        </el-table-column>
        <el-table-column label="年化" width="90" align="right">
          <template #default="{ row }"><span class="money">{{ row.annualRate }}%</span></template>
        </el-table-column>
        <el-table-column label="起存额" width="130" align="right">
          <template #default="{ row }">{{ row.minBalanceMinor ? amount(row.minBalanceMinor) : '不限' }}</template>
        </el-table-column>
        <el-table-column label="生效协议" width="90" align="right">
          <template #default="{ row }">{{ row.usedCount || 0 }}</template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <span :class="row.status === 'ACTIVE' ? 'money-in' : 'muted'">
              {{ row.status === 'ACTIVE' ? '生效' : '停用' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="维护人" width="90" />
        <el-table-column prop="remark" label="说明" min-width="150" show-overflow-tooltip />
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">改价</el-button>
            <el-button link :type="row.status === 'ACTIVE' ? 'danger' : 'success'" @click="toggle(row)">
              {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>账户协议</strong>
        <div class="spacer" />
        <el-select v-model="filterAccount" clearable filterable placeholder="按账户筛选" style="width: 220px"
                   @change="load">
          <el-option v-for="a in accounts" :key="a.accountNo" :label="`${a.accountNo} ${a.accountName}`"
                     :value="a.accountNo" />
        </el-select>
        <el-button type="primary" @click="openSign()">签约</el-button>
      </div>
      <div class="hint mt-2">签新协议会把上一份的失效日截到前一天，历史按日期回看仍取当时的价</div>
      <el-table :data="agreements" size="small" class="mt-3">
        <el-table-column prop="agreementNo" label="协议号" width="230" show-overflow-tooltip />
        <el-table-column prop="accountNo" label="账号" width="170" />
        <el-table-column prop="productCode" label="档位" width="170" />
        <el-table-column label="年化" width="90" align="right">
          <template #default="{ row }"><span class="money">{{ row.annualRate }}%</span></template>
        </el-table-column>
        <el-table-column label="有效期" width="220">
          <template #default="{ row }">{{ rangeText(row) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <span :class="row.status === 'ACTIVE' ? 'money-in' : 'muted'">
              {{ row.status === 'ACTIVE' ? '生效' : '已解除' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="经办" width="90" />
        <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'ACTIVE'" link type="danger" @click="terminate(row)">解约</el-button>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>执行利率查询</strong>
        <div class="spacer" />
        <el-select v-model="probe.accountNo" filterable placeholder="账户" style="width: 220px">
          <el-option v-for="a in accounts" :key="a.accountNo" :label="`${a.accountNo} ${a.accountName}`"
                     :value="a.accountNo" />
        </el-select>
        <el-date-picker v-model="probe.date" type="date" value-format="YYYY-MM-DD" placeholder="按日期，不填今天"
                        style="width: 190px" />
        <el-button type="primary" plain @click="queryEffective">查询</el-button>
      </div>
      <div v-if="probe.result" class="mt-3">
        <span class="hint">{{ probe.result.date }} · {{ probe.result.currency }}</span>
        <span style="margin-left: 12px" class="money">{{ probe.result.annualRate }}%</span>
        <el-tag size="small" style="margin-left: 10px">{{ probe.result.sourceLabel }}</el-tag>
        <span class="hint" style="margin-left: 10px">
          {{ probe.result.agreementNo ? `协议 ${probe.result.agreementNo}` : '未签协议，按币种挂牌' }}
        </span>
        <span v-if="probe.result.productCode" class="hint" style="margin-left: 10px">
          档位 {{ probe.result.productCode }}
        </span>
      </div>
    </div>

    <el-dialog v-model="productDlg.open" :title="productDlg.mode === 'create' ? '新建利率档位' : '调整利率档位'"
               width="560px" append-to-body>
      <div class="form-grid">
        <label>档位代码</label>
        <el-input v-model="productDlg.form.productCode" :disabled="productDlg.mode === 'edit'"
                  placeholder="如 RP_DEMAND_VIP" />
        <label>档位名称</label>
        <el-input v-model="productDlg.form.productName" placeholder="如 VIP 活期" />
        <label>适用账户</label>
        <el-select v-model="productDlg.form.accountType" style="width: 100%">
          <el-option v-for="t in accountTypes" :key="t.value" :label="t.label" :value="t.value" />
        </el-select>
        <label>币种</label>
        <el-select v-model="productDlg.form.currency" clearable placeholder="不限" style="width: 100%">
          <el-option v-for="c in ['CNY', 'USD', 'EUR', 'HKD', 'SGD']" :key="c" :label="c" :value="c" />
        </el-select>
        <label>年化 %</label>
        <el-input-number v-model="productDlg.form.annualRate" :min="0" :max="20" :precision="4"
                         :step="0.05" style="width: 100%" />
        <label>起存额 元</label>
        <el-input-number v-model="productDlg.form.minBalanceYuan" :min="0" :precision="2"
                         placeholder="留空不限" style="width: 100%" />
        <label>说明</label>
        <el-input v-model="productDlg.form.remark" type="textarea" :rows="2" />
      </div>
      <template #footer>
        <el-button @click="productDlg.open = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveProduct">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="signDlg.open" title="签订利率协议" width="560px" append-to-body>
      <div class="form-grid">
        <label>账户</label>
        <el-select v-model="signDlg.form.accountNo" filterable style="width: 100%">
          <el-option v-for="a in accounts" :key="a.accountNo" :label="`${a.accountNo} ${a.accountName}`"
                     :value="a.accountNo" />
        </el-select>
        <label>档位</label>
        <el-select v-model="signDlg.form.productCode" filterable style="width: 100%"
                   @change="onPickProduct">
          <el-option v-for="p in activeProducts" :key="p.productCode"
                     :label="`${p.productName} ${p.annualRate}%`" :value="p.productCode" />
        </el-select>
        <label>年化 %</label>
        <el-input-number v-model="signDlg.form.annualRate" :min="0" :max="20" :precision="4" :step="0.05"
                         style="width: 100%" placeholder="留空按档位价" />
        <label>生效日</label>
        <el-date-picker v-model="signDlg.form.effectiveFrom" type="date" value-format="YYYY-MM-DD"
                        placeholder="不填即今天" style="width: 100%" />
        <label>备注</label>
        <el-input v-model="signDlg.form.remark" type="textarea" :rows="2" />
      </div>
      <div class="hint mt-2" v-if="signAccount && signProduct">
        {{ signAccount.accountNo }} 为 {{ accountTypeText(signAccount.accountType) }}，档位适用
        {{ accountTypeText(signProduct.accountType) }}；账户余额 {{ money(signAccount.balanceMinor, signAccount.currency) }}
      </div>
      <template #footer>
        <el-button @click="signDlg.open = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitSign">签约</el-button>
      </template>
    </el-dialog>
  </div>
</template>