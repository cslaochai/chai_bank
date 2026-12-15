<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText } from '@/lib/dict'
import { money, time } from '@/lib/format'

const dicts = useDicts()

const accounts = ref([])
const rates = ref([])
const rows = ref([])
const summary = ref({})
const loading = ref(false)
const filter = reactive({ status: '', accountNo: '' })

const form = reactive(blank())

function blank() {
  return {
    accountNo: '',
    amountYuan: 0,
    termMonths: 3,
    autoRenew: false,
    remark: ''
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.timeDeposits({
      status: filter.status || undefined,
      accountNo: filter.accountNo || undefined
    })
    summary.value = await portalApi.timeDepositSummary()
    rates.value = await portalApi.timeDepositRates()
  } finally {
    loading.value = false
  }
}

function accLabel(a) {
  return `${a.accountNo}・${a.currency}・${a.accountName || a.accountType}`
}

function rateOf(term) {
  return rates.value.find(r => r.termMonths === term)
}

function statusTag(code) {
  if (code === 'ACTIVE') return 'success'
  if (code === 'MATURED') return 'warning'
  return 'info'
}

async function open() {
  const f = form
  if (!f.accountNo) {
    ElMessage.warning('先选资金来源账户')
    return
  }
  const r = rateOf(f.termMonths)
  if (r && Number(f.amountYuan) * 100 < Number(r.minAmountMinor)) {
    ElMessage.warning(`低于起存金额 ${money(r.minAmountMinor)}`)
    return
  }
  if (!f.amountYuan || Number(f.amountYuan) <= 0) {
    ElMessage.warning('填一下本金')
    return
  }
  await portalApi.timeDepositOpen({
    accountNo: f.accountNo,
    amountMinor: Math.round(Number(f.amountYuan) * 100),
    termMonths: f.termMonths,
    operator: localStorage.getItem('chaibank.maker') || 'chen',
    autoRenew: f.autoRenew,
    remark: f.remark
  })
  ElMessage.success('定期已开立')
  form.amountYuan = 0
  form.remark = ''
  accounts.value = await portalApi.accounts()
  await load()
}

async function withdraw(row) {
  await ElMessageBox.confirm(
    `支取 ${row.depositNo}？本金 ${money(row.amountMinor)}，${
      row.status === 'MATURED' ? '已到期按约定利率结息' : '未到期按活期利率结息'
    }`,
    '确认支取',
    { type: 'warning' }
  )
  const operator = localStorage.getItem('chaibank.maker') || 'li'
  await portalApi.timeDepositWithdraw(row.depositNo, operator, '柜面支取')
  ElMessage.success('已支取，本金与利息回活期户')
  accounts.value = await portalApi.accounts()
  await load()
}

/** 存单凭证：后端渲一页 HTML，新窗口直接打印。 */
function printCert(row) {
  window.open(portalApi.depositCertificateUrl(row.depositNo), '_blank')
}

async function backdate(row) {
  await portalApi.timeDepositBackdate(row.depositNo, 100)
  ElMessage.success('日期已回拨 100 天，可手动跑到期')
  await load()
}

async function runMature() {
  const n = await portalApi.timeDepositMature()
  ElMessage.success(`到期处理 ${n} 笔`)
  await load()
}

onMounted(async () => {
  accounts.value = await portalApi.accounts()
  await load()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>定期存款</h2>
        <div class="sub">本金从活期户转出，到期按锁定利率结息，未到期支取按活期利率算</div>
      </div>
      <div class="row">
        <el-button @click="runMature">跑到期处理</el-button>
        <el-button @click="load()">刷新</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">存续存单</div>
        <div class="stat-value">{{ summary.activeCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">未到期、未支取</div>
      </div>
      <div class="stat">
        <div class="stat-label">存续本金</div>
        <div class="stat-value">{{ money(summary.activePrincipalMinor || 0) }}</div>
        <div class="stat-foot">在定期上的资金</div>
      </div>
      <div class="stat">
        <div class="stat-label">已到期</div>
        <div class="stat-value">{{ summary.maturedCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">待客户支取</div>
      </div>
      <div class="stat">
        <div class="stat-label">到期本金</div>
        <div class="stat-value">{{ money(summary.maturedPrincipalMinor || 0) }}</div>
        <div class="stat-foot">已结息、本金待回活期</div>
      </div>
    </div>

    <div class="row" style="align-items: flex-start; gap: 16px">
      <div class="card" style="flex: 1; min-width: 400px">
        <div style="font-weight: 600; margin-bottom: 10px">开立定期</div>
        <el-form label-width="96px" size="small">
          <el-form-item label="资金来源">
            <el-select v-model="form.accountNo" filterable style="width: 100%" placeholder="选人民币活期户">
              <el-option v-for="a in accounts.filter(x => x.currency === 'CNY')" :key="a.accountNo"
                         :label="accLabel(a)" :value="a.accountNo" />
            </el-select>
          </el-form-item>
          <el-form-item label="期限">
            <el-select v-model="form.termMonths" style="width: 100%">
              <el-option v-for="r in rates" :key="r.termMonths"
                         :label="`${r.termName}・年化 ${r.annualRate}%`" :value="r.termMonths" />
            </el-select>
          </el-form-item>
          <el-form-item label="本金">
            <el-input v-model="form.amountYuan" type="number"><template #append>元</template></el-input>
          </el-form-item>
          <el-form-item label="自动转存">
            <el-switch v-model="form.autoRenew" />
            <span class="hint" style="margin-left: 8px">到期自动按原期限续存，利息当期入活期</span>
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="form.remark" placeholder="选填" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="open">开立</el-button>
            <span class="hint" style="margin-left: 10px">
              起存 {{ rateOf(form.termMonths) ? money(rateOf(form.termMonths).minAmountMinor) : '-' }}
            </span>
          </el-form-item>
        </el-form>
      </div>

      <div class="card" style="width: 400px">
        <div style="font-weight: 600; margin-bottom: 10px">在售利率</div>
        <el-table :data="rates" size="small">
          <el-table-column prop="termName" label="期限" width="90" />
          <el-table-column label="年化" width="90" align="right">
            <template #default="{ row }">{{ Number(row.annualRate).toFixed(2) }}%</template>
          </el-table-column>
          <el-table-column label="起存" width="110" align="right">
            <template #default="{ row }">{{ money(row.minAmountMinor) }}</template>
          </el-table-column>
          <el-table-column label="提前支取" min-width="90" align="right">
            <template #default="{ row }">{{ Number(row.earlyRate).toFixed(2) }}%</template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <div class="card" style="margin-top: 16px">
      <div class="row" style="margin-bottom: 12px">
        <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 150px"
                   @change="load()">
          <el-option v-for="o in [{ code: 'ACTIVE', label: '存续' }, { code: 'MATURED', label: '已到期' }, { code: 'WITHDRAWN', label: '已支取' }]"
                     :key="o.code" :label="o.label" :value="o.code" />
        </el-select>
        <el-select v-model="filter.accountNo" placeholder="全部账户" clearable filterable style="width: 220px"
                   @change="load()">
          <el-option v-for="a in accounts" :key="a.accountNo" :label="accLabel(a)" :value="a.accountNo" />
        </el-select>
      </div>

      <el-table v-loading="loading" :data="rows" size="small">
        <el-table-column prop="depositNo" label="存单编号" width="200" />
        <el-table-column prop="accountNo" label="资金来源" width="155" />
        <el-table-column label="本金" width="130" align="right">
          <template #default="{ row }">{{ money(row.amountMinor) }}</template>
        </el-table-column>
        <el-table-column label="期限" width="80">
          <template #default="{ row }">{{ row.termMonths }} 月</template>
        </el-table-column>
        <el-table-column label="利率" width="80" align="right">
          <template #default="{ row }">{{ Number(row.annualRate).toFixed(2) }}%</template>
        </el-table-column>
        <el-table-column label="起存 / 到期" width="190">
          <template #default="{ row }">{{ row.startDate }} → {{ row.maturityDate }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTag(row.status)">{{ dictText(dicts, 'TimeDepositStatus', row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="利息" width="110" align="right">
          <template #default="{ row }">
            <span v-if="row.paidInterestMinor" :title="'实付利息'">{{ money(row.paidInterestMinor) }}</span>
            <span v-else class="hint" title="到期利息预估">{{ money(row.interestMinor || 0) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="支取" width="150">
          <template #default="{ row }">
            <span :class="row.withdrawnAt ? '' : 'hint'">{{ row.withdrawnAt ? time(row.withdrawnAt) : '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="215" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="printCert(row)">存单</el-button>
            <template v-if="row.status !== 'WITHDRAWN'">
              <el-button link type="primary" size="small" @click="withdraw(row)">支取</el-button>
              <el-button link size="small" @click="backdate(row)">回拨</el-button>
            </template>
            <span v-else class="hint">已结束</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>