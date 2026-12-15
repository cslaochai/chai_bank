<script setup>
import { onMounted, reactive, ref, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { money, time } from '@/lib/format'
import { dictText, useDicts } from '@/lib/dict'

/** 报文类型与状态一律读后端枚举字典，前端不再各写一份。 */
const dicts = useDicts()
const typeText = code => dictText(dicts.value, 'MessageType', code)
const statusText = code => dictText(dicts.value, 'ClearingStatus', code)

const queue = ref([])
const participants = ref([])
const messages = ref([])
/** 今日清算场次。 */
const sessions = ref([])
/** 本行签名公钥与指纹。 */
const signingKey = ref(null)
const form = reactive({
  senderNo: 'PAY_CP01',
  receiverNo: 'CHAI_CN',
  amountYuan: '1000.00',
  currency: 'CNY',
  debtorName: '深圳市跨境电子商务有限公司',
  debtorAccount: '6222000000000001',
  creditorName: 'ChaiBank 境内法人',
  creditorAccount: '6217000000000003',
  valueDate: '',
  remark: '跨境外贸货款'
})
const sending = ref(false)
const lastSend = ref(null)

const xmlView = reactive({ open: false, title: '', xml: '', related: [] })

/** 轧差。 */
const netting = reactive({ currency: 'CNY', bizDate: '', running: false, result: null })
const batches = ref([])
const batchItems = ref([])

const amountMinor = computed(() => Math.round(Number(form.amountYuan || 0) * 100))

async function loadParticipants() {
  participants.value = await portalApi.participants()
}

async function loadMessages() {
  messages.value = await portalApi.clearingMessages(30)
}

/** 场次与公钥。 */
async function loadSessions() {
  sessions.value = await portalApi.clearingSessions()
}
async function loadSigningKey() {
  signingKey.value = await portalApi.clearingSigningKey()
}

/** 多币种集中清算汇总：按币种看当日已清算 / 处理中 / 拒绝。 */
const currencyRows = ref([])
async function loadCurrencyReport() {
  currencyRows.value = await portalApi.currencyReport()
}

/** 关场。 */
async function closeSession(row) {
  await ElMessageBox.confirm(
    `关场后该场次不再接报文，确认关闭 ${row.sessionNo}（${row.windowCode}）？`,
    '关场确认',
    { type: 'warning' }
  )
  const s = await portalApi.closeSession(row.sessionNo)
  ElMessage.success(`已关场 ${s.sessionNo}：${s.msgCount} 笔 / ${money(s.amountMinor)}`)
  await loadSessions()
}

/** 复验报文签名。 */
async function verifyMsg(row) {
  const r = await portalApi.verifyClearingMessage(row.msgId)
  if (r.valid) {
    ElMessage.success(`${r.msgId} 签名有效（密钥 v${r.keyVersion ?? '-'}）`)
  } else {
    ElMessage.error(`${r.msgId} 签名校验失败`)
  }
}

/** 导出清算报文 CSV。 */
async function exportMessages() {
  const blob = await portalApi.clearingMessagesCsv(1000)
  const url = URL.createObjectURL(new Blob([blob], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url
  a.download = 'clearing-messages.csv'
  a.click()
  URL.revokeObjectURL(url)
}

/** 轮换签名密钥：旧公钥保留，历史报文仍可验。 */
async function rotateKey() {
  await ElMessageBox.confirm(
    '将生成新的 EC P-256 密钥对并升版本，旧密钥停用但保留公钥，历史报文仍可按版本验签。',
    '轮换密钥',
    { type: 'warning' }
  )
  const k = await portalApi.rotateSigningKey('admin')
  ElMessage.success(`已轮换到 v${k.keyVersion}，指纹 ${k.fingerprint}`)
  await loadSigningKey()
}

async function submit() {
  if (!amountMinor.value || amountMinor.value <= 0) {
    ElMessage.warning('金额要大于 0')
    return
  }
  sending.value = true
  try {
    lastSend.value = await portalApi.submitClearing({
      senderNo: form.senderNo,
      receiverNo: form.receiverNo,
      amountMinor: amountMinor.value,
      currency: form.currency,
      debtorName: form.debtorName,
      debtorAccount: form.debtorAccount,
      creditorName: form.creditorName,
      creditorAccount: form.creditorAccount,
      valueDate: form.valueDate || null,
      remark: form.remark
    })
    ElMessage.success(
      `pacs.008 ${lastSend.value.message.msgId} 受理 ${lastSend.value.message.status}，回执 ${lastSend.value.ack.status}`
    )
    await loadMessages()
  } finally {
    sending.value = false
  }
}

async function viewXml(row) {
  const detail = await portalApi.clearingMessage(row.msgId)
  xmlView.title = `${detail.msgType} · ${detail.msgId}`
  xmlView.xml = detail.payload
  xmlView.related = await portalApi.clearingRelated(row.msgId)
  xmlView.open = true
}

async function requestReturn(row) {
  const msg = await portalApi.returnClearing(row.msgId, 'AC04')
  ElMessage.success(`已发 camt.056 ${msg.msgId}，原报文置为已拒绝`)
  await loadMessages()
}

function copy(text) {
  navigator.clipboard?.writeText(text || '')
  ElMessage.success('已复制')
}

async function runNetting() {
  netting.running = true
  try {
    netting.result = await portalApi.runNetting({
      currency: netting.currency,
      bizDate: netting.bizDate || undefined
    })
    ElMessage.success(
      `批次 ${netting.result.batch.batchNo}：${netting.result.batch.txnCount} 笔，净额合计 ${money(
        netting.result.batch.netAmountMinor
      )}`
    )
    await loadBatches()
    await selectBatch(netting.result.batch.batchNo)
  } finally {
    netting.running = false
  }
}

async function loadBatches() {
  batches.value = await portalApi.nettingBatches(20)
}

async function selectBatch(batchNo) {
  batchItems.value = await portalApi.nettingItems(batchNo)
}

async function settle(batchNo) {
  const b = await portalApi.settleNetting(batchNo)
  ElMessage.success(`批次 ${b.batchNo} 已结算`)
  await loadBatches()
  await selectBatch(batchNo)
}

/** 排队中的报文（清算额度不足）。 */
async function loadQueue() {
  queue.value = await portalApi.clearingQueue(50)
}

/** 手工触发一次排队释放，等价于调度器的一轮。 */
async function releaseQueue() {
  const n = await portalApi.releaseQueue()
  ElMessage.success(`已尝试释放 ${n} 笔排队报文`)
  await loadQueue()
  await loadMessages()
}

/** 调整成员日间透支额度。 */
async function editOverdraft(row) {
  const { value } = await ElMessageBox.prompt(
    `${row.name}（${row.participantNo}）日间透支额度（元，0 表示不允许透支）`,
    '调整透支额度',
    { inputValue: String((row.overdraftLimitMinor || 0) / 100), inputPattern: /^\d+(\.\d{1,2})?$/ }
  )
  await portalApi.updateOverdraft(row.participantNo, Math.round(Number(value) * 100))
  ElMessage.success('额度已更新')
  await loadParticipants()
}

onMounted(async () => {
  await loadQueue()
  await loadParticipants()
  await loadMessages()
  await loadSessions()
  await loadSigningKey()
  await loadCurrencyReport()
  await loadBatches()
  if (batches.value.length) {
    await selectBatch(batches.value[0].batchNo)
  }
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>跨境清算</h2>
        <div class="sub">
          ISO 20022 报文清算：日间逐笔 pacs.008，状态回 pacs.002，日终按成员多边轧差只结差额
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-title">清算场次（批量时点）</div>
      <el-table :data="sessions" size="small" empty-text="今日场次未生成">
        <el-table-column prop="sessionNo" label="场次号" width="150" />
        <el-table-column prop="windowCode" label="窗口" width="130" />
        <el-table-column prop="cutTime" label="截止" width="90" />
        <el-table-column prop="msgCount" label="笔数" width="80" align="right" />
        <el-table-column label="金额" width="150" align="right">
          <template #default="{ row }">{{ money(row.amountMinor) }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'CLOSED' ? 'info' : 'success'" size="small">
              {{ row.status === 'CLOSED' ? '已关场' : '开放' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="关场时间" width="170">
          <template #default="{ row }">{{ row.closedAt ? time(row.closedAt) : '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110">
          <template #default="{ row }">
            <el-button
              v-if="row.status !== 'CLOSED'"
              link
              type="primary"
              @click="closeSession(row)"
            >
              关场
            </el-button>
            <span v-else class="muted">{{ row.closedBy || '—' }}</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="row" style="margin-top: 10px" v-if="signingKey">
        <span class="muted">
          报文签名 {{ signingKey.algorithm }}（{{ signingKey.curve }}）v{{ signingKey.keyVersion }}，公钥指纹
          <b>{{ signingKey.fingerprint }}</b>
        </span>
        <el-button link type="primary" @click="copy(signingKey.publicKey)">复制公钥</el-button>
        <el-button link type="warning" @click="rotateKey">轮换密钥</el-button>
      </div>
    </div>

    <div class="card">
      <div class="row">
        <div class="card-title" style="margin: 0">多币种集中清算（当日）</div>
        <div class="spacer" />
        <el-button link type="primary" @click="loadCurrencyReport">刷新</el-button>
      </div>
      <el-table :data="currencyRows" size="small" empty-text="当日没有 pacs.008 报文">
        <el-table-column prop="currency" label="币种" width="90" />
        <el-table-column prop="total" label="报文笔数" width="100" align="right" />
        <el-table-column label="报文金额" width="180" align="right">
          <template #default="{ row }">{{ money(row.totalMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column label="已清算" width="220" align="right">
          <template #default="{ row }">
            <span class="money-in">{{ row.cleared }} 笔 / {{ money(row.clearedMinor, row.currency) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="处理中" width="220" align="right">
          <template #default="{ row }">{{ row.pending }} 笔 / {{ money(row.pendingMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column label="已拒绝" width="220" align="right">
          <template #default="{ row }">
            <span class="money-out">{{ row.rejected }} 笔 / {{ money(row.rejectedMinor, row.currency) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="净头寸（已清算）" min-width="180" align="right">
          <template #default="{ row }">
            <span class="money">{{ money(row.clearedMinor - row.rejectedMinor, row.currency) }}</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="card-title">
        清算排队（额度不足）
        <el-button size="small" link type="primary" @click="releaseQueue">立即释放</el-button>
      </div>
      <el-table :data="queue" size="small" empty-text="无排队报文">
        <el-table-column prop="msgId" label="报文号" width="200" />
        <el-table-column prop="senderNo" label="付款行" width="120" />
        <el-table-column prop="receiverNo" label="收款行" width="120" />
        <el-table-column label="金额" width="150" align="right">
          <template #default="{ row }">{{ money(row.amountMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="110" />
        <el-table-column label="入队时间" width="170">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="card-title">发起跨境汇款（pacs.008）</div>
      <div class="grid">
        <label>
          <span>付款行</span>
          <el-select v-model="form.senderNo" filterable>
            <el-option
              v-for="p in participants"
              :key="p.participantNo"
              :label="`${p.name}（${p.participantNo}）`"
              :value="p.participantNo"
            />
          </el-select>
        </label>
        <label>
          <span>收款行</span>
          <el-select v-model="form.receiverNo" filterable>
            <el-option
              v-for="p in participants"
              :key="p.participantNo"
              :label="`${p.name}（${p.participantNo}）`"
              :value="p.participantNo"
            />
          </el-select>
        </label>
        <label>
          <span>金额（元）</span>
          <el-input v-model="form.amountYuan" />
        </label>
        <label>
          <span>币种</span>
          <el-select v-model="form.currency">
            <el-option v-for="c in ['CNY', 'USD']" :key="c" :label="c" :value="c" />
          </el-select>
        </label>
        <label>
          <span>付款人</span>
          <el-input v-model="form.debtorName" />
        </label>
        <label>
          <span>付款账号</span>
          <el-input v-model="form.debtorAccount" />
        </label>
        <label>
          <span>收款人</span>
          <el-input v-model="form.creditorName" />
        </label>
        <label>
          <span>收款账号</span>
          <el-input v-model="form.creditorAccount" />
        </label>
        <label>
          <span>附言</span>
          <el-input v-model="form.remark" />
        </label>
      </div>
      <div class="row" style="margin-top: 12px">
        <el-button type="primary" :loading="sending" @click="submit">发送报文</el-button>
        <span class="muted">
          收款账号以 999 结尾会被清算机构拒绝（AC04），用来演示拒绝路径
        </span>
      </div>
    </div>

    <div class="card">
      <div class="card-title">清算成员与日间透支额度</div>
      <el-table :data="participants" size="small">
        <el-table-column prop="participantNo" label="成员号" width="120" />
        <el-table-column prop="name" label="机构" width="160" />
        <el-table-column prop="bic" label="BIC" width="110" />
        <el-table-column prop="currency" label="币种" width="80" />
        <el-table-column prop="settleAccountNo" label="清算账户" width="180" />
        <el-table-column label="透支额度" width="130" align="right">
          <template #default="{ row }">{{ money(row.overdraftLimitMinor || 0) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110">
          <template #default="{ row }">
            <el-button link type="primary" @click="editOverdraft(row)">调整额度</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="muted" style="margin-top: 8px">
        余额不足时先在「余额 + 透支额度」内透支，仍不够才进排队；额度为 0 即不允许透支
      </div>
    </div>

    <div class="card">
      <div class="card-title">报文流水
        <el-button size="small" link type="primary" @click="exportMessages">导出 CSV</el-button>
      </div>
      <el-table :data="messages" size="small">
        <el-table-column prop="msgId" label="报文号" width="230" />
        <el-table-column label="类型" width="110">
          <template #default="{ row }">
            <span class="type">{{ typeText(row.msgType) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="路径" width="190">
          <template #default="{ row }">{{ row.senderNo }} → {{ row.receiverNo }}</template>
        </el-table-column>
        <el-table-column label="金额" width="140">
          <template #default="{ row }">{{ money(row.amountMinor) }}</template>
        </el-table-column>
        <el-table-column prop="currency" label="币种" width="70" />
        <el-table-column prop="sessionNo" label="场次" width="140" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACSC' ? 'success' : row.status === 'RJCT' ? 'danger' : 'warning'">
              {{ statusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="mac" label="MAC" width="140" />
        <el-table-column label="时间" width="160">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="190">
          <template #default="{ row }">
            <el-button link type="primary" @click="viewXml(row)">全文</el-button>
            <el-button link type="primary" @click="verifyMsg(row)">验签</el-button>
            <el-button
              v-if="row.msgType === 'pacs.008' && row.status === 'ACSC'"
              link
              type="danger"
              @click="requestReturn(row)"
            >
              退汇
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="row">
        <span class="card-title" style="margin: 0">多边净额轧差</span>
        <el-select v-model="netting.currency" style="width: 110px">
          <el-option v-for="c in ['CNY', 'USD']" :key="c" :label="c" :value="c" />
        </el-select>
        <el-date-picker
          v-model="netting.bizDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="清算日，默认今天"
          style="width: 190px"
        />
        <el-button type="primary" :loading="netting.running" @click="runNetting">跑轧差</el-button>
        <span class="muted">只取当日已清算的 pacs.008，成员净额之和必须为零</span>
      </div>

      <el-table :data="batches" size="small" style="margin-top: 12px" highlight-current-row @row-click="r => selectBatch(r.batchNo)">
        <el-table-column prop="batchNo" label="批次号" width="230" />
        <el-table-column prop="bizDate" label="清算日" width="120" />
        <el-table-column prop="currency" label="币种" width="70" />
        <el-table-column prop="txnCount" label="笔数" width="70" />
        <el-table-column prop="participantCount" label="成员" width="70" />
        <el-table-column label="贷记总额" width="150">
          <template #default="{ row }">{{ money(row.grossCreditMinor) }}</template>
        </el-table-column>
        <el-table-column label="净额合计" width="150">
          <template #default="{ row }">{{ money(row.netAmountMinor) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'SETTLED' ? 'success' : 'warning'">
              {{ row.status === 'SETTLED' ? '已结算' : '已轧差' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button v-if="row.status !== 'SETTLED'" link type="primary" @click.stop="settle(row.batchNo)">
              确认结算
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-table v-if="batchItems.length" :data="batchItems" size="small" style="margin-top: 10px">
        <el-table-column prop="participantNo" label="成员机构" width="130" />
        <el-table-column prop="participantName" label="机构名称" min-width="180" />
        <el-table-column label="应收" width="140">
          <template #default="{ row }">{{ money(row.creditMinor) }}</template>
        </el-table-column>
        <el-table-column label="应付" width="140">
          <template #default="{ row }">{{ money(row.debitMinor) }}</template>
        </el-table-column>
        <el-table-column label="净额" width="150">
          <template #default="{ row }">
            <b :class="row.netMinor >= 0 ? 'ok' : 'bad'">{{ money(row.netMinor) }}</b>
          </template>
        </el-table-column>
        <el-table-column label="方向" width="90">
          <template #default="{ row }">
            {{ row.direction === 'RECEIVE' ? '净收' : row.direction === 'PAY' ? '净付' : '平' }}
          </template>
        </el-table-column>
        <el-table-column prop="settleAccountNo" label="清算账户" width="180" />
        <el-table-column prop="status" label="状态" width="100" />
      </el-table>
    </div>

    <el-dialog v-model="xmlView.open" :title="xmlView.title" width="900px">
      <pre class="filebox">{{ xmlView.xml }}</pre>
      <div v-if="xmlView.related.length" class="muted" style="margin: 10px 0 6px">
        派生报文（回执 / 退汇）：{{ xmlView.related.map(r => `${r.msgType} ${r.msgId} ${r.status}`).join('；') }}
      </div>
      <template #footer>
        <el-button @click="copy(xmlView.xml)">复制全文</el-button>
        <el-button type="primary" @click="xmlView.open = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px 16px;
}

.grid label {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.grid label span {
  font-size: 12px;
  color: #6b8199;
}

.card-title {
  font-size: 14px;
  font-weight: 600;
  color: #0b4f8a;
  margin-bottom: 10px;
}

.type {
  color: #23527c;
}

.ok {
  color: #1f7a4d;
}

.bad {
  color: #c0392b;
}

.filebox {
  max-height: 460px;
  overflow: auto;
  background: #0d2233;
  color: #cfe6ff;
  border-radius: 8px;
  padding: 12px;
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
  line-height: 1.7;
}
</style>