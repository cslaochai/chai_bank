<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { money, time } from '@/lib/format'

const day = ref(null)
const history = ref([])
const summary = ref({})
const rows = ref([])
const loading = ref(false)
const statusFilter = ref('')
const categoryFilter = ref('')

const CATEGORY_TEXT = {
  CLEARING: '清算',
  RETURN: '退汇',
  CHARGEBACK: '拒付',
  RECON: '对账',
  CARD: '卡片',
  OTHER: '其他'
}
const STATUS_TEXT = { OPEN: '待处理', PROCESSING: '处理中', RESOLVED: '已解决', CLOSED: '已关闭' }
const STATUS_TYPE = { OPEN: 'danger', PROCESSING: 'warning', RESOLVED: 'success', CLOSED: 'info' }

const form = reactive({
  open: false,
  category: 'CLEARING',
  title: '',
  detail: '',
  sourceRef: '',
  amountYuan: '',
  priority: 'P3',
  orgNo: 'CHB-CN'
})

async function loadDay() {
  day.value = await portalApi.businessDate()
  history.value = await portalApi.businessDateHistory(14)
}

async function loadTickets() {
  loading.value = true
  try {
    rows.value = await portalApi.tickets({
      status: statusFilter.value || undefined,
      category: categoryFilter.value || undefined,
      limit: 100
    })
    summary.value = await portalApi.ticketSummary()
  } finally {
    loading.value = false
  }
}

/** 手动跑一次 SLA 巡检。 */
async function slaScan() {
  const r = await portalApi.slaScan()
  ElMessage.success(r.escalated > 0 ? `本轮标记超期 ${r.escalated} 笔` : '暂无超期工单')
  await loadTickets()
}

async function cut() {
  await ElMessageBox.confirm(
    `将对营业日 ${day.value?.bizDate} 日切并开启次日，日切后当日流水封存。`,
    '日切',
    { type: 'warning' }
  )
  const next = await portalApi.cutBusinessDate('admin')
  ElMessage.success(`已日切，新营业日 ${next.bizDate}`)
  await loadDay()
}

async function create() {
  if (!form.title) return ElMessage.warning('请填写标题')
  await portalApi.createTicket({
    category: form.category,
    title: form.title,
    detail: form.detail || undefined,
    sourceRef: form.sourceRef || undefined,
    amountMinor: form.amountYuan ? Math.round(Number(form.amountYuan) * 100) : 0,
    priority: form.priority,
    orgNo: form.orgNo
  })
  ElMessage.success('工单已建')
  form.open = false
  form.title = ''
  form.detail = ''
  form.sourceRef = ''
  form.amountYuan = ''
  await loadTickets()
}

async function assign(row) {
  const { value } = await ElMessageBox.prompt('分派给谁', '分派工单', { inputValue: '张三' })
  await portalApi.assignTicket(row.ticketNo, value)
  ElMessage.success('已分派')
  await loadTickets()
}

async function resolve(row) {
  const { value } = await ElMessageBox.prompt('处理结论', '解决工单', {
    inputType: 'textarea',
    inputPlaceholder: '写清怎么处理的，便于复盘'
  })
  await portalApi.resolveTicket(row.ticketNo, value)
  ElMessage.success('已解决')
  await loadTickets()
}

async function close(row) {
  await ElMessageBox.confirm(`确认关闭 ${row.ticketNo}？`, '关闭工单', { type: 'warning' })
  await portalApi.closeTicket(row.ticketNo)
  ElMessage.success('已关闭')
  await loadTickets()
}

onMounted(async () => {
  await loadDay()
  await loadTickets()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>运营与日终</h2>
        <div class="sub">营业日决定账务归属，日切后当日封账；差错工单承接清算失败、退汇、拒付这类需要人跟的单子</div>
      </div>
      <div>
        <el-button type="primary" @click="cut">日切</el-button>
        <el-button @click="loadDay">刷新</el-button>
      </div>
    </div>

    <el-card shadow="never" style="margin-bottom: 12px">
      <div style="display: flex; gap: 40px; align-items: center">
        <div>
          <div class="sub">当前营业日</div>
          <div style="font-size: 22px; font-weight: 600">{{ day?.bizDate || '-' }}</div>
        </div>
        <div>
          <div class="sub">状态</div>
          <el-tag :type="day?.status === 'OPEN' ? 'success' : 'info'" size="small">
            {{ day?.status === 'OPEN' ? '营业中' : '已日切' }}
          </el-tag>
        </div>
        <div>
          <div class="sub">开日时间</div>
          <div>{{ time(day?.openedAt) }}</div>
        </div>
        <div>
          <div class="sub">上一营业日</div>
          <div>{{ day?.prevDate || '-' }}</div>
        </div>
        <div style="flex: 1">
          <div class="sub" style="margin-bottom: 4px">最近营业日</div>
          <div style="display: flex; gap: 6px; flex-wrap: wrap">
            <el-tag v-for="h in history" :key="h.bizDate" :type="h.status === 'OPEN' ? 'success' : 'info'" size="small">
              {{ h.bizDate }}
            </el-tag>
          </div>
        </div>
      </div>
    </el-card>

    <el-card shadow="never">
      <div style="display: flex; align-items: center; margin-bottom: 10px">
        <div class="sub" style="flex: 1">
          差错工单 · 待处理 {{ summary.OPEN || 0 }} / 处理中 {{ summary.PROCESSING || 0 }} / 已解决
          {{ summary.RESOLVED || 0 }} / 已关闭 {{ summary.CLOSED || 0 }} / 超期
          <b style="color: #c0392b">{{ summary.OVERDUE || 0 }}</b>
        </div>
        <el-button style="margin-right: 8px" @click="slaScan">SLA 巡检</el-button>
        <el-select v-model="categoryFilter" placeholder="全部类别" clearable style="width: 120px; margin-right: 8px" @change="loadTickets">
          <el-option v-for="(v, k) in CATEGORY_TEXT" :key="k" :label="v" :value="k" />
        </el-select>
        <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 120px; margin-right: 8px" @change="loadTickets">
          <el-option v-for="(v, k) in STATUS_TEXT" :key="k" :label="v" :value="k" />
        </el-select>
        <el-button type="primary" @click="form.open = true">新建工单</el-button>
      </div>

      <el-table :data="rows" size="small" v-loading="loading">
        <el-table-column prop="ticketNo" label="工单号" width="190" />
        <el-table-column label="类别" width="80">
          <template #default="{ row }">{{ CATEGORY_TEXT[row.category] || row.category }}</template>
        </el-table-column>
        <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
        <el-table-column prop="sourceRef" label="来源单据" width="180" show-overflow-tooltip />
        <el-table-column label="金额" width="110" align="right">
          <template #default="{ row }">{{ money(row.amountMinor || 0, row.currency) }}</template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="80" />
        <el-table-column label="答复时限" width="160">
          <template #default="{ row }">
            <span :style="row.escalated ? 'color:#c0392b' : ''">
              {{ row.dueAt ? time(row.dueAt) : '—' }}
            </span>
            <el-tag v-if="row.escalated" type="danger" size="small" style="margin-left: 4px">超期</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="assignee" label="处理人" width="90" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="STATUS_TYPE[row.status]" size="small">{{ STATUS_TEXT[row.status] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="150">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'OPEN'" link type="primary" @click="assign(row)">分派</el-button>
            <el-button v-if="row.status === 'OPEN' || row.status === 'PROCESSING'" link type="success" @click="resolve(row)">
              解决
            </el-button>
            <el-button v-if="row.status === 'RESOLVED'" link @click="close(row)">关闭</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="form.open" title="新建差错工单" width="480px">
      <el-form label-width="90px">
        <el-form-item label="类别">
          <el-select v-model="form.category" style="width: 100%">
            <el-option v-for="(v, k) in CATEGORY_TEXT" :key="k" :label="v" :value="k" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题">
          <el-input v-model="form.title" placeholder="一句话说清问题" />
        </el-form-item>
        <el-form-item label="来源单据">
          <el-input v-model="form.sourceRef" placeholder="报文号 / 拒付号 / 批次号，选填" />
        </el-form-item>
        <el-form-item label="涉及金额">
          <el-input v-model="form.amountYuan" placeholder="元，选填" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-select v-model="form.priority" style="width: 100%">
            <el-option label="P1 紧急" value="P1" />
            <el-option label="P2 高" value="P2" />
            <el-option label="P3 普通" value="P3" />
          </el-select>
        </el-form-item>
        <el-form-item label="法人">
          <el-select v-model="form.orgNo" style="width: 100%">
            <el-option label="境内 CHB-CN" value="CHB-CN" />
            <el-option label="境外 CHB-SG" value="CHB-SG" />
          </el-select>
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="form.detail" type="textarea" :rows="3" placeholder="现象、影响、已排查过的点" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="form.open = false">取消</el-button>
        <el-button type="primary" @click="create">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>