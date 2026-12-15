<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText, dictOptions } from '@/lib/dict'
import { money, time } from '@/lib/format'

const dicts = useDicts()

const accounts = ref([])
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const summary = ref({})
const filter = reactive({ status: '', batchType: '' })
const page = reactive({ page: 1, size: 20 })

const maker = ref(localStorage.getItem('chaibank.maker') || 'chen')

const dialog = reactive({ open: false, form: blank(), parsing: false, parsed: [] })
const review = reactive({ open: false, row: null, checker: '', comment: '', mode: 'approve' })
const detail = reactive({ open: false, row: null, items: [] })

function blank() {
  return {
    payerAccountNo: '',
    batchType: 'PAYROLL',
    purpose: '',
    remark: '',
    maker: maker.value,
    text: ''
  }
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const res = await portalApi.batchList({
      status: filter.status || undefined,
      batchType: filter.batchType || undefined,
      page: page.page,
      size: page.size
    })
    rows.value = res.records || []
    total.value = res.total || 0
    summary.value = await portalApi.batchSummary()
  } finally {
    if (!silent) loading.value = false
  }
}

function openDialog() {
  dialog.form = blank()
  dialog.parsed = []
  const pia = accounts.value.find(a => a.accountType === 'PIA_CNY')
  dialog.form.payerAccountNo = pia ? pia.accountNo : accounts.value[0]?.accountNo || ''
  dialog.open = true
}

/** 解析粘贴明细，只对合规行计入批次。 */
async function parseRows() {
  if (!dialog.form.text.trim()) {
    ElMessage.warning('先把明细粘进来，一行一个收款人')
    return
  }
  dialog.parsing = true
  try {
    dialog.parsed = await portalApi.batchParse({ text: dialog.form.text })
    const bad = dialog.parsed.filter(r => !r.valid).length
    if (bad > 0) ElMessage.warning(`${bad} 行不合规，已标红，提交时自动跳过`)
    else ElMessage.success(`解析 ${dialog.parsed.length} 行，全部合规`)
  } finally {
    dialog.parsing = false
  }
}

const validRows = () => dialog.parsed.filter(r => r.valid)

async function submit() {
  const f = dialog.form
  const items = validRows()
  if (!f.payerAccountNo) {
    ElMessage.warning('请选择付款账户')
    return
  }
  if (items.length === 0) {
    ElMessage.warning('没有可提交的明细，先解析并修正标红行')
    return
  }
  localStorage.setItem('chaibank.maker', f.maker)
  maker.value = f.maker
  const res = await portalApi.batchCreate({
    payerAccountNo: f.payerAccountNo,
    batchType: f.batchType,
    purpose: f.purpose || null,
    remark: f.remark || null,
    maker: f.maker,
    items: items.map(r => ({
      payeeName: r.payeeName,
      payeeAccountNo: r.payeeAccountNo,
      payeeBank: r.payeeBank || null,
      amountMinor: r.amountMinor
    }))
  })
  if (res.status === 'PENDING_APPROVAL') {
    ElMessage.success('批次已提交，等待他人复核')
  } else if (res.status === 'DONE') {
    ElMessage.success(`执行完成，${res.successCount} 笔全部成功`)
  } else if (res.status === 'PARTIAL_FAILED') {
    ElMessage.warning(`执行完成，成功 ${res.successCount} 笔、失败 ${res.failCount} 笔，点明细看原因`)
  } else {
    ElMessage.error(`执行结束，状态 ${res.status}`)
  }
  dialog.open = false
  await load()
  await openDetail(res.batchNo)
}

function openReview(row, mode) {
  review.row = row
  review.mode = mode
  review.checker = ''
  review.comment = ''
  review.open = true
}

async function doReview() {
  if (!review.checker) {
    ElMessage.warning('请填复核人')
    return
  }
  if (review.mode === 'approve') {
    const res = await portalApi.batchApprove(review.row.batchNo, review.checker, review.comment || '同意')
    ElMessage.success(res.status === 'DONE' ? '复核通过，整批执行成功' : `复核通过，执行完成（失败 ${res.failCount} 笔）`)
  } else {
    if (!review.comment) {
      ElMessage.warning('退回要写原因')
      return
    }
    await portalApi.batchReject(review.row.batchNo, review.checker, review.comment)
    ElMessage.success('已退回录入人')
  }
  review.open = false
  await load()
}

async function cancelRow(row) {
  const { value } = await ElMessageBox.prompt('撤销原因', '撤销批次 ' + row.batchNo, {
    inputPlaceholder: '名单有误',
    confirmButtonText: '撤销',
    cancelButtonText: '返回'
  })
  await portalApi.batchCancel(row.batchNo, row.maker, value || '录入人撤销')
  ElMessage.success('已撤销')
  await load()
}

async function openDetail(no) {
  detail.row = await portalApi.batchDetail(no)
  detail.items = await portalApi.batchItems(no)
  detail.open = true
}

function downloadReceipt(no) {
  window.open(portalApi.batchReceiptUrl(no), '_blank')
}

function statusText(code) {
  return dictText(dicts.value, 'BatchStatus', code)
}

function statusType(code) {
  return {
    VALIDATED: 'info',
    PENDING_APPROVAL: 'warning',
    PROCESSING: 'primary',
    DONE: 'success',
    PARTIAL_FAILED: 'warning',
    FAILED: 'danger',
    REJECTED: 'danger',
    CANCELLED: 'info'
  }[code] || 'info'
}

function typeText(code) {
  return dictText(dicts.value, 'BatchType', code)
}

function onPage(p) {
  page.page = p
  load()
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
        <h2>批量代发</h2>
        <div class="sub">一批明细只审一次，审完逐笔执行；失败行单独回写原因，不拖累同批其他行</div>
      </div>
      <div class="row">
        <el-button type="primary" @click="openDialog">新建批次</el-button>
        <el-button @click="load()">刷新</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">待复核批次</div>
        <div class="stat-value">{{ summary.pendingCount || 0 }}<small>批</small></div>
        <div class="stat-foot">整批复核，复核人不能是录入人</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日批次</div>
        <div class="stat-value">{{ summary.todayBatchCount || 0 }}<small>批</small></div>
        <div class="stat-foot">{{ summary.todayItemCount || 0 }} 笔明细</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日金额</div>
        <div class="stat-value">{{ money(summary.todayAmountMinor || 0) }}</div>
        <div class="stat-foot">不含已退回与已撤销</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日失败明细</div>
        <div class="stat-value">{{ summary.todayFailItemCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">点明细看失败原因</div>
      </div>
    </div>

    <div class="card">
      <div class="row" style="margin-bottom: 12px">
        <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 150px"
                   @change="page.page = 1; load()">
          <el-option v-for="o in dictOptions(dicts, 'BatchStatus')" :key="o.value"
                     :label="o.label" :value="o.code" />
        </el-select>
        <el-select v-model="filter.batchType" placeholder="全部类型" clearable style="width: 150px"
                   @change="page.page = 1; load()">
          <el-option v-for="o in dictOptions(dicts, 'BatchType')" :key="o.value"
                     :label="o.label" :value="o.code" />
        </el-select>
      </div>

      <el-table v-loading="loading" :data="rows" size="small">
        <el-table-column label="批次号" min-width="185">
          <template #default="{ row }">
            <el-link type="primary" :underline="false" @click="openDetail(row.batchNo)">{{ row.batchNo }}</el-link>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="100">
          <template #default="{ row }">{{ typeText(row.batchType) }}</template>
        </el-table-column>
        <el-table-column prop="payerAccountNo" label="付款账号" width="155" />
        <el-table-column label="明细" width="110">
          <template #default="{ row }">
            <span>{{ row.totalCount }} 笔</span>
            <span v-if="row.failCount" class="hint"> · 失败 {{ row.failCount }}</span>
          </template>
        </el-table-column>
        <el-table-column label="合计" width="130" align="right">
          <template #default="{ row }">
            <span class="money">{{ money(row.totalAmountMinor, row.currency) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="105">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="maker" label="录入" width="80" />
        <el-table-column prop="checker" label="复核" width="80">
          <template #default="{ row }">
            <span :class="row.checker ? '' : 'hint'">{{ row.checker || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="155">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'PENDING_APPROVAL'" size="small" type="primary" link
                       @click="openReview(row, 'approve')">复核</el-button>
            <el-button v-if="row.status === 'PENDING_APPROVAL'" size="small" type="danger" link
                       @click="openReview(row, 'reject')">退回</el-button>
            <el-button v-if="row.status === 'PENDING_APPROVAL'" size="small" link
                       @click="cancelRow(row)">撤销</el-button>
            <el-button size="small" link @click="openDetail(row.batchNo)">明细</el-button>
            <el-button size="small" link @click="downloadReceipt(row.batchNo)">回执</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="row mt-3">
        <span class="hint">整批合计达到免复核阈值必须由他人复核；已执行的批次不能撤销</span>
        <div class="spacer" />
        <el-pagination layout="total, prev, pager, next" :total="total" :page-size="page.size"
                       :current-page="page.page" @current-change="onPage" />
      </div>
    </div>

    <el-dialog v-model="dialog.open" title="新建批量代发" width="760px">
      <el-form label-width="88px" size="small">
        <el-form-item label="付款账户">
          <el-select v-model="dialog.form.payerAccountNo" filterable style="width: 100%">
            <el-option v-for="a in accounts" :key="a.accountNo" :value="a.accountNo"
                       :label="`${a.accountNo} · ${a.accountName} · ${money(a.balanceMinor, a.currency)}`" />
          </el-select>
        </el-form-item>
        <el-form-item label="批次类型">
          <el-radio-group v-model="dialog.form.batchType">
            <el-radio-button value="PAYROLL">代发工资</el-radio-button>
            <el-radio-button value="PAYOUT">批量付款</el-radio-button>
            <el-radio-button value="REFUND">批量退款</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="用途"><el-input v-model="dialog.form.purpose" placeholder="9 月工资" /></el-form-item>
        <el-form-item label="明细">
          <el-input v-model="dialog.form.text" type="textarea" :rows="6"
                    placeholder="每行「户名,账号,开户行,金额」，逗号或制表符都认，金额按元；从 Excel 直接复制粘贴即可" />
        </el-form-item>
        <el-form-item label=" ">
          <el-button :loading="dialog.parsing" @click="parseRows">解析明细</el-button>
          <span class="hint" style="margin-left: 10px">
            合规 {{ validRows().length }} 行 / 共 {{ dialog.parsed.length }} 行
          </span>
        </el-form-item>
        <el-form-item v-if="dialog.parsed.length" label="预览">
          <el-table :data="dialog.parsed" size="small" max-height="240">
            <el-table-column prop="rowNo" label="#" width="46" />
            <el-table-column prop="payeeName" label="收款户名" min-width="110" show-overflow-tooltip />
            <el-table-column prop="payeeAccountNo" label="收款账号" width="150" />
            <el-table-column prop="payeeBank" label="开户行" min-width="120" show-overflow-tooltip />
            <el-table-column label="金额" width="100" align="right">
              <template #default="{ row }">{{ row.amountMinor ? money(row.amountMinor) : '-' }}</template>
            </el-table-column>
            <el-table-column label="校验" min-width="150">
              <template #default="{ row }">
                <el-tag v-if="row.valid" size="small" type="success">合规</el-tag>
                <el-tag v-else size="small" type="danger">{{ row.reason }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-form-item>
        <el-form-item label="录入人">
          <el-input v-model="dialog.form.maker" style="width: 200px" />
        </el-form-item>
      </el-form>
      <template #footer>
        <span class="hint" style="float: left">
          合计 {{ money(validRows().reduce((s, r) => s + (r.amountMinor || 0), 0)) }}
        </span>
        <el-button @click="dialog.open = false">取消</el-button>
        <el-button type="primary" @click="submit">提交批次</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="review.open" :title="review.mode === 'approve' ? '复核通过并执行' : '退回批次'" width="460px">
      <div class="hint" style="margin-bottom: 12px">
        {{ review.row?.batchNo }} · {{ typeText(review.row?.batchType) }} ·
        {{ review.row?.totalCount }} 笔 · {{ money(review.row?.totalAmountMinor, review.row?.currency) }} ·
        录入人 {{ review.row?.maker }}
      </div>
      <el-form label-width="80px" size="small">
        <el-form-item label="复核人">
          <el-input v-model="review.checker" placeholder="不能与录入人相同" />
        </el-form-item>
        <el-form-item :label="review.mode === 'approve' ? '意见' : '原因'">
          <el-input v-model="review.comment" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="review.open = false">取消</el-button>
        <el-button :type="review.mode === 'approve' ? 'primary' : 'danger'" @click="doReview">
          {{ review.mode === 'approve' ? '通过并执行' : '退回' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detail.open" title="批次明细" width="820px">
      <div class="hint" style="margin-bottom: 12px">
        {{ detail.row?.batchNo }} · {{ typeText(detail.row?.batchType) }} ·
        {{ statusText(detail.row?.status) }} · 成功 {{ detail.row?.successCount }} 笔 / 失败 {{ detail.row?.failCount }} 笔 ·
        合计 {{ money(detail.row?.totalAmountMinor, detail.row?.currency) }}
      </div>
      <el-table :data="detail.items" size="small" max-height="380">
        <el-table-column prop="seqNo" label="#" width="46" />
        <el-table-column prop="payeeName" label="收款户名" min-width="120" show-overflow-tooltip />
        <el-table-column prop="payeeAccountNo" label="收款账号" width="155" />
        <el-table-column label="金额" width="110" align="right">
          <template #default="{ row }">{{ money(row.amountMinor, detail.row?.currency) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'SUCCESS' ? 'success' : row.status === 'FAILED' ? 'danger' : 'info'">
              {{ dictText(dicts, 'BatchItemStatus', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="转账指令号" width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.transferNo ? '' : 'hint'">{{ row.transferNo || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="失败原因" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.failReason ? 'text-danger' : 'hint'">{{ row.failReason || '-' }}</span>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="detail.open = false">关闭</el-button>
        <el-button type="primary" @click="downloadReceipt(detail.row.batchNo)">下载回执</el-button>
      </template>
    </el-dialog>
  </div>
</template>