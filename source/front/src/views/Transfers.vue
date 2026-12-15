<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText, dictOptions } from '@/lib/dict'
import { accountTypeText, money, time } from '@/lib/format'

const dicts = useDicts()

const tab = ref('orders')
const accounts = ref([])
const participants = ref([])
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const summary = ref({})
const filter = reactive({ status: '', transferType: '' })
const page = reactive({ page: 1, size: 20 })

const payees = ref([])
const payeeKeyword = ref('')

const dialog = reactive({ open: false, form: blank(), pickedPayee: '' })
const review = reactive({ open: false, row: null, checker: '', comment: '', mode: 'approve' })
const detail = reactive({ open: false, row: null, history: [] })
const payeeDialog = reactive({ open: false, form: blankPayee() })

function blank() {
  return {
    payerAccountNo: '',
    transferType: 'INTERNAL',
    payeeName: '',
    payeeAccountNo: '',
    payeeBank: '',
    payeeBankCode: '',
    amountYuan: null,
    purpose: '',
    maker: localStorage.getItem('chaibank.maker') || 'chen'
  }
}

function blankPayee() {
  return {
    payeeName: '',
    payeeAccountNo: '',
    payeeBank: '',
    payeeBankCode: '',
    payeeType: 'CORPORATE',
    currency: 'CNY',
    orgNo: 'CHB-CN',
    remark: '',
    operator: localStorage.getItem('chaibank.maker') || 'chen'
  }
}

const crossBorder = computed(() => dialog.form.transferType !== 'INTERNAL')
const feeHint = computed(() => {
  if (dialog.form.transferType === 'INTERNAL') return '行内实时到账，免手续费'
  if (dialog.form.transferType === 'DOMESTIC') return '走人民币清算报文，手续费 2.00 元'
  return '走外币清算报文，手续费 50.00 元（按币种扣）'
})

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const res = await portalApi.transfers({
      status: filter.status || undefined,
      transferType: filter.transferType || undefined,
      page: page.page,
      size: page.size
    })
    rows.value = res.records || []
    total.value = res.total || 0
    summary.value = await portalApi.transferSummary()
  } finally {
    if (!silent) loading.value = false
  }
}

async function loadPayees() {
  payees.value = await portalApi.payees({ keyword: payeeKeyword.value || undefined })
}

function openDialog() {
  dialog.form = blank()
  dialog.pickedPayee = ''
  const pia = accounts.value.find(a => a.accountType === 'PIA_CNY')
  dialog.form.payerAccountNo = pia ? pia.accountNo : accounts.value[0]?.accountNo || ''
  dialog.open = true
}

/** 选了收款人就直接带出户名、账号、开户行与成员号。 */
function pickPayee(no) {
  const p = payees.value.find(x => x.payeeNo === no)
  if (!p) return
  dialog.form.payeeName = p.payeeName
  dialog.form.payeeAccountNo = p.payeeAccountNo
  dialog.form.payeeBank = p.payeeBank || ''
  dialog.form.payeeBankCode = p.payeeBankCode || ''
  if (p.payeeType === 'INTERNAL') dialog.form.transferType = 'INTERNAL'
  else if (p.currency !== 'CNY') dialog.form.transferType = 'OVERSEAS'
  else if (dialog.form.transferType === 'INTERNAL') dialog.form.transferType = 'DOMESTIC'
}

async function submit() {
  const f = dialog.form
  if (!f.payerAccountNo || !f.payeeName || !f.payeeAccountNo || !f.amountYuan) {
    ElMessage.warning('付款账户、收款信息与金额都要填')
    return
  }
  localStorage.setItem('chaibank.maker', f.maker)
  const res = await portalApi.submitTransfer({
    payerAccountNo: f.payerAccountNo,
    transferType: f.transferType,
    payeeName: f.payeeName,
    payeeAccountNo: f.payeeAccountNo,
    payeeBank: f.payeeBank || null,
    payeeBankCode: f.payeeBankCode || null,
    amountMinor: Math.round(Number(f.amountYuan) * 100),
    purpose: f.purpose || null,
    maker: f.maker
  })
  ElMessage.success(res.status === 'PENDING_APPROVAL' ? '已提交，等待他人复核' : '金额低于免复核阈值，已直接执行')
  dialog.open = false
  await load()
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
    await portalApi.approveTransfer(review.row.transferNo, review.checker, review.comment || '同意')
    ElMessage.success('复核通过，已执行')
  } else {
    if (!review.comment) {
      ElMessage.warning('退回要写原因')
      return
    }
    await portalApi.rejectTransfer(review.row.transferNo, review.checker, review.comment)
    ElMessage.success('已退回录入人')
  }
  review.open = false
  await load()
}

async function cancelRow(row) {
  const { value } = await ElMessageBox.prompt('撤销原因', '撤销 ' + row.transferNo, {
    inputPlaceholder: '录错了',
    confirmButtonText: '撤销',
    cancelButtonText: '返回'
  })
  await portalApi.cancelTransfer(row.transferNo, row.maker, value || '录入人撤销')
  ElMessage.success('已撤销')
  await load()
}

async function openDetail(row) {
  detail.row = row
  detail.history = await portalApi.transferHistory(row.transferNo)
  detail.open = true
}

async function createPayee() {
  const f = payeeDialog.form
  if (!f.payeeName || !f.payeeAccountNo) {
    ElMessage.warning('户名与账号都要填')
    return
  }
  await portalApi.createPayee(f)
  ElMessage.success('收款人已加入')
  payeeDialog.open = false
  payeeDialog.form = blankPayee()
  await loadPayees()
}

async function togglePayee(row) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  await portalApi.payeeStatus(row.payeeNo, next)
  await loadPayees()
}

function statusText(code) {
  return dictText(dicts.value, 'TransferStatus', code)
}

function statusType(code) {
  return {
    PENDING_APPROVAL: 'warning',
    APPROVED: 'primary',
    PROCESSING: 'primary',
    SUCCESS: 'success',
    REJECTED: 'danger',
    CANCELLED: 'info'
  }[code] || 'info'
}

function typeText(code) {
  return dictText(dicts.value, 'TransferType', code)
}

function onPage(p) {
  page.page = p
  load()
}

onMounted(async () => {
  accounts.value = await portalApi.accounts()
  participants.value = await portalApi.participants()
  await Promise.all([load(), loadPayees()])
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>转账与复核</h2>
        <div class="sub">录入与复核分开，达到阈值必须他人复核；行内两腿实时记账，跨行跨境走清算报文</div>
      </div>
      <div class="row">
        <el-button v-if="tab === 'orders'" type="primary" @click="openDialog">新建转账</el-button>
        <el-button v-else type="primary" @click="payeeDialog.open = true">新增收款人</el-button>
        <el-button @click="load(); loadPayees()">刷新</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">待复核</div>
        <div class="stat-value">{{ summary.pendingCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">合计 {{ money(summary.pendingAmountMinor || 0) }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日录入</div>
        <div class="stat-value">{{ summary.todayCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">金额 {{ money(summary.todayAmountMinor || 0) }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">已成功</div>
        <div class="stat-value">{{ summary.statusCount?.SUCCESS || 0 }}<small>笔</small></div>
        <div class="stat-foot">处理中 {{ summary.statusCount?.PROCESSING || 0 }} 笔</div>
      </div>
      <div class="stat">
        <div class="stat-label">退回 / 撤销</div>
        <div class="stat-value">{{ (summary.statusCount?.REJECTED || 0) + (summary.statusCount?.CANCELLED || 0) }}<small>笔</small></div>
        <div class="stat-foot">退回 {{ summary.statusCount?.REJECTED || 0 }} · 撤销 {{ summary.statusCount?.CANCELLED || 0 }}</div>
      </div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="转账指令" name="orders">
        <div class="card">
          <div class="row" style="margin-bottom: 12px">
            <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 140px"
                       @change="page.page = 1; load()">
              <el-option v-for="o in dictOptions(dicts, 'TransferStatus')" :key="o.value"
                         :label="o.label" :value="o.code" />
            </el-select>
            <el-select v-model="filter.transferType" placeholder="全部类型" clearable style="width: 140px"
                       @change="page.page = 1; load()">
              <el-option v-for="o in dictOptions(dicts, 'TransferType')" :key="o.value"
                         :label="o.label" :value="o.code" />
            </el-select>
          </div>

          <el-table v-loading="loading" :data="rows" size="small">
            <el-table-column prop="transferNo" label="指令号" min-width="185" show-overflow-tooltip />
            <el-table-column label="类型" width="96">
              <template #default="{ row }">{{ typeText(row.transferType) }}</template>
            </el-table-column>
            <el-table-column prop="payerAccountNo" label="付款账号" width="155" />
            <el-table-column prop="payeeName" label="收款户名" min-width="130" show-overflow-tooltip />
            <el-table-column prop="payeeAccountNo" label="收款账号" width="155" />
            <el-table-column label="金额" width="120" align="right">
              <template #default="{ row }">
                <span class="money">{{ money(row.amountMinor, row.currency) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="手续费" width="90" align="right">
              <template #default="{ row }">
                <span class="hint">{{ row.feeMinor ? money(row.feeMinor, row.currency) : '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="92">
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
            <el-table-column label="清算报文" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <span :class="row.clearingMsgId ? '' : 'hint'">{{ row.clearingMsgId || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="录入时间" width="155">
              <template #default="{ row }">{{ time(row.submittedAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="190" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status === 'PENDING_APPROVAL'" size="small" type="primary" link
                           @click="openReview(row, 'approve')">复核</el-button>
                <el-button v-if="row.status === 'PENDING_APPROVAL'" size="small" type="danger" link
                           @click="openReview(row, 'reject')">退回</el-button>
                <el-button v-if="row.status === 'PENDING_APPROVAL'" size="small" link
                           @click="cancelRow(row)">撤销</el-button>
                <el-button size="small" link @click="openDetail(row)">留痕</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="row mt-3">
            <span class="hint">达到免复核阈值的指令必须由他人复核，复核人不能与录入人相同</span>
            <div class="spacer" />
            <el-pagination layout="total, prev, pager, next" :total="total" :page-size="page.size"
                           :current-page="page.page" @current-change="onPage" />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="收款人簿" name="payees">
        <div class="card">
          <div class="row" style="margin-bottom: 12px">
            <el-input v-model="payeeKeyword" placeholder="户名或账号" clearable style="width: 220px"
                      @keyup.enter="loadPayees" />
            <el-button @click="loadPayees">搜索</el-button>
          </div>
          <el-table :data="payees" size="small">
            <el-table-column prop="payeeNo" label="编号" width="180" />
            <el-table-column prop="payeeName" label="收款户名" min-width="170" show-overflow-tooltip />
            <el-table-column prop="payeeAccountNo" label="收款账号" width="165" />
            <el-table-column prop="payeeBank" label="开户行" min-width="170" show-overflow-tooltip />
            <el-table-column label="类型" width="90">
              <template #default="{ row }">{{ dictText(dicts, 'PayeeType', row.payeeType) }}</template>
            </el-table-column>
            <el-table-column prop="currency" label="币种" width="70" />
            <el-table-column label="状态" width="86">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
                  {{ dictText(dicts, 'PayeeStatus', row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
            <el-table-column label="操作" width="90">
              <template #default="{ row }">
                <el-button size="small" link @click="togglePayee(row)">
                  {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="dialog.open" title="新建转账" width="580px">
      <el-form label-width="104px" size="small">
        <el-form-item label="付款账户">
          <el-select v-model="dialog.form.payerAccountNo" style="width: 100%" filterable>
            <el-option v-for="a in accounts" :key="a.accountNo" :value="a.accountNo"
                       :label="`${accountTypeText(a.accountType)} · ${a.accountNo} · ${a.currency}`" />
          </el-select>
        </el-form-item>
        <el-form-item label="收款人">
          <el-select v-model="dialog.pickedPayee" placeholder="从收款人簿选，或直接手填" clearable
                     style="width: 100%" @change="pickPayee">
            <el-option v-for="p in payees" :key="p.payeeNo" :value="p.payeeNo"
                       :label="`${p.payeeName} · ${p.payeeAccountNo}`" />
          </el-select>
        </el-form-item>
        <el-form-item label="转账类型">
          <el-radio-group v-model="dialog.form.transferType">
            <el-radio-button value="INTERNAL">行内</el-radio-button>
            <el-radio-button value="DOMESTIC">跨行</el-radio-button>
            <el-radio-button value="OVERSEAS">跨境</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="收款户名"><el-input v-model="dialog.form.payeeName" /></el-form-item>
        <el-form-item label="收款账号">
          <el-input v-model="dialog.form.payeeAccountNo" placeholder="行内转账填本行账号，尾号 999 视为销户" />
        </el-form-item>
        <el-form-item v-if="crossBorder" label="收款开户行">
          <el-input v-model="dialog.form.payeeBank" />
        </el-form-item>
        <el-form-item v-if="crossBorder" label="收款清算行">
          <el-select v-model="dialog.form.payeeBankCode" clearable placeholder="不填用默认收款行"
                     style="width: 100%">
            <el-option v-for="p in participants" :key="p.participantNo" :value="p.participantNo"
                       :label="`${p.participantNo} · ${p.name} · ${p.currency}`" />
          </el-select>
        </el-form-item>
        <el-form-item label="金额（元）">
          <el-input-number v-model="dialog.form.amountYuan" :min="0.01" :precision="2" :step="100"
                           style="width: 200px" />
          <span class="hint" style="margin-left: 10px">{{ feeHint }}</span>
        </el-form-item>
        <el-form-item label="附言"><el-input v-model="dialog.form.purpose" placeholder="货款结算" /></el-form-item>
        <el-form-item label="录入人">
          <el-input v-model="dialog.form.maker" style="width: 200px" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.open = false">取消</el-button>
        <el-button type="primary" @click="submit">提交</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="review.open" :title="review.mode === 'approve' ? '复核通过' : '复核退回'" width="460px">
      <div class="hint" style="margin-bottom: 12px">
        {{ review.row?.transferNo }} · {{ typeText(review.row?.transferType) }} ·
        {{ money(review.row?.amountMinor, review.row?.currency) }} · 录入人 {{ review.row?.maker }}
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

    <el-dialog v-model="detail.open" title="复核留痕" width="560px">
      <el-table :data="detail.history" size="small">
        <el-table-column label="动作" width="120">
          <template #default="{ row }">{{ dictText(dicts, 'ApprovalAction', row.action) }}</template>
        </el-table-column>
        <el-table-column prop="operator" label="操作人" width="100" />
        <el-table-column prop="comment" label="意见" min-width="180" show-overflow-tooltip />
        <el-table-column label="时间" width="155">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <el-dialog v-model="payeeDialog.open" title="新增收款人" width="520px">
      <el-form label-width="96px" size="small">
        <el-form-item label="归属法人">
          <el-input v-model="payeeDialog.form.orgNo" style="width: 180px" />
        </el-form-item>
        <el-form-item label="收款户名"><el-input v-model="payeeDialog.form.payeeName" /></el-form-item>
        <el-form-item label="收款账号"><el-input v-model="payeeDialog.form.payeeAccountNo" /></el-form-item>
        <el-form-item label="开户行"><el-input v-model="payeeDialog.form.payeeBank" /></el-form-item>
        <el-form-item label="清算行">
          <el-input v-model="payeeDialog.form.payeeBankCode" placeholder="如 BK_ICBC，行内可空" />
        </el-form-item>
        <el-form-item label="类型">
          <el-radio-group v-model="payeeDialog.form.payeeType">
            <el-radio-button value="PERSONAL">个人</el-radio-button>
            <el-radio-button value="CORPORATE">企业</el-radio-button>
            <el-radio-button value="INTERNAL">行内</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="币种">
          <el-select v-model="payeeDialog.form.currency" style="width: 120px">
            <el-option label="CNY" value="CNY" />
            <el-option label="USD" value="USD" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="payeeDialog.form.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="payeeDialog.open = false">取消</el-button>
        <el-button type="primary" @click="createPayee">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>