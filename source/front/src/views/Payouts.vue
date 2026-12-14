<script setup>
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import portalApi from '@/api/portal'
import { accountTypeText, money, payoutStatusText, payoutStatusType, time } from '@/lib/format'

const accounts = ref([])
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const status = ref('')
const page = reactive({ page: 1, size: 20 })
const dialog = reactive({ open: false, form: blank() })
let timer = null

function blank() {
  return {
    payoutNo: 'PO' + Date.now() + Math.floor(Math.random() * 900 + 100),
    payerAccountNo: '',
    payeeName: '',
    payeeAccountNo: '',
    payeeBank: '',
    amountYuan: null,
    remark: ''
  }
}

/** silent=true 时用于轮询，不显示整表 loading，避免每 5 秒闪一次。 */
async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const res = await portalApi.payouts({ status: status.value || undefined, page: page.page, size: page.size })
    rows.value = res.records || []
    total.value = res.total || 0
  } finally {
    if (!silent) loading.value = false
  }
}

function openDialog() {
  dialog.form = blank()
  const pia = accounts.value.find(a => a.accountType === 'PIA_CNY')
  dialog.form.payerAccountNo = pia ? pia.accountNo : accounts.value[0]?.accountNo || ''
  dialog.open = true
}

async function submit() {
  const f = dialog.form
  if (!f.payeeName || !f.payeeAccountNo || !f.payeeBank || !f.amountYuan) {
    ElMessage.warning('收款信息与金额都要填')
    return
  }
  await portalApi.submitPayout({
    payoutNo: f.payoutNo,
    payerAccountNo: f.payerAccountNo,
    payeeName: f.payeeName,
    payeeAccountNo: f.payeeAccountNo,
    payeeBank: f.payeeBank,
    amountMinor: Math.round(Number(f.amountYuan) * 100),
    remark: f.remark
  })
  ElMessage.success('出款指令已受理，处理中')
  dialog.open = false
  await load()
}

function onPage(p) {
  page.page = p
  load()
}

onMounted(async () => {
  accounts.value = await portalApi.accounts()
  await load()
  // 出款是异步推进的，列表每 5 秒静默刷一次
  timer = setInterval(() => load(true), 5000)
})

onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>出款业务</h2>
        <div class="sub">受理即扣账；到账或退汇后状态与流水同步更新</div>
      </div>
      <div class="row">
        <el-select v-model="status" placeholder="全部状态" clearable style="width: 130px" @change="page.page = 1; load()">
          <el-option label="已受理" value="ACCEPTED" />
          <el-option label="处理中" value="PROCESSING" />
          <el-option label="已到账" value="SUCCESS" />
          <el-option label="已退汇" value="RETURNED" />
        </el-select>
        <el-button type="primary" @click="openDialog">发起出款</el-button>
      </div>
    </div>

    <div class="card">
      <el-table v-loading="loading" :data="rows" size="small">
        <el-table-column prop="payoutNo" label="指令号" min-width="190" show-overflow-tooltip />
        <el-table-column prop="payeeName" label="收款户名" min-width="140" show-overflow-tooltip />
        <el-table-column prop="payeeAccountNo" label="收款账号" min-width="160" />
        <el-table-column label="金额" width="110" align="right">
          <template #default="{ row }"><span class="money">{{ money(row.amountMinor, row.currency) }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="payoutStatusType(row.status)">{{ payoutStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="receiptNo" label="银行回执" min-width="150" show-overflow-tooltip />
        <el-table-column label="受理时间" width="160">
          <template #default="{ row }">{{ time(row.submittedAt) }}</template>
        </el-table-column>
        <el-table-column label="失败原因" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.failReason" class="money-out">{{ row.failCode }} {{ row.failReason }}</span>
            <span v-else class="hint">-</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="row mt-3">
        <span class="hint">列表每 5 秒自动刷新</span>
        <div class="spacer" />
        <el-pagination layout="total, prev, pager, next" :total="total" :page-size="page.size"
                       :current-page="page.page" @current-change="onPage" />
      </div>
    </div>

    <el-dialog v-model="dialog.open" title="发起出款" width="520px">
      <el-form label-width="96px" size="small">
        <el-form-item label="付款账号">
          <el-select v-model="dialog.form.payerAccountNo" style="width: 100%">
            <el-option v-for="a in accounts" :key="a.accountNo" :value="a.accountNo"
                       :label="`${accountTypeText(a.accountType)} · ${a.accountNo}`" />
          </el-select>
        </el-form-item>
        <el-form-item label="收款户名"><el-input v-model="dialog.form.payeeName" /></el-form-item>
        <el-form-item label="收款账号"><el-input v-model="dialog.form.payeeAccountNo" placeholder="尾号 99 会走退汇" /></el-form-item>
        <el-form-item label="收款开户行"><el-input v-model="dialog.form.payeeBank" /></el-form-item>
        <el-form-item label="金额（元）">
          <el-input-number v-model="dialog.form.amountYuan" :min="0.01" :precision="2" :step="100" style="width: 200px" />
        </el-form-item>
        <el-form-item label="附言"><el-input v-model="dialog.form.remark" placeholder="货款结算" /></el-form-item>
        <el-form-item label="指令号"><el-input v-model="dialog.form.payoutNo" disabled /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.open = false">取消</el-button>
        <el-button type="primary" :loading="loading" @click="submit">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>