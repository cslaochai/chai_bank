<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import portalApi from '@/api/portal'
import { money, time } from '@/lib/format'
import { dictOptions, dictText, useDicts } from '@/lib/dict'

/** 报送类型。 */
const TYPE_TEXT = { LARGE: '大额', SUSPICIOUS: '可疑' }

/** 报送状态。 */
const dicts = useDicts()
const statusText = code => dictText(dicts.value, 'ReportStatus', code)
const statusOptions = computed(() => dictOptions(dicts.value, 'ReportStatus'))

const rows = ref([])
const summary = ref({})
const loading = ref(false)
const typeFilter = ref('')
const statusFilter = ref('')

const form = reactive({
  open: false,
  accountNo: '6217000000000001',
  counterparty: '',
  amountYuan: '10000.00',
  currency: 'CNY',
  refNo: '',
  remark: '',
  saving: false
})

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.complianceReports({
      type: typeFilter.value || undefined,
      status: statusFilter.value || undefined,
      limit: 100
    })
    summary.value = await portalApi.complianceSummary()
  } finally {
    loading.value = false
  }
}

/** 提交待报记录。 */
async function submitReport(row) {
  const r = await portalApi.submitReport(row.reportNo)
  ElMessage.success(`${r.reportNo} 已报送监管`)
  await load()
}

/** 标记监管受理。 */
async function acceptReport(row) {
  const r = await portalApi.acceptReport(row.reportNo)
  ElMessage.success(`${r.reportNo} 监管已受理`)
  await load()
}

/** 人工登记可疑交易。 */
async function create() {
  if (!form.remark) {
    ElMessage.warning('请填写可疑点描述')
    return
  }
  form.saving = true
  try {
    await portalApi.reportSuspicious({
      accountNo: form.accountNo,
      counterparty: form.counterparty,
      amountMinor: Math.round(Number(form.amountYuan || 0) * 100),
      currency: form.currency,
      refNo: form.refNo || null,
      remark: form.remark
    })
    ElMessage.success('可疑交易已登记')
    form.open = false
    form.counterparty = ''
    form.remark = ''
    await load()
  } finally {
    form.saving = false
  }
}

/** 二进制下载。 */
function saveBlob(blob, name) {
  const url = URL.createObjectURL(new Blob([blob], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  URL.revokeObjectURL(url)
}

/** 导出报送清单。 */
async function exportReports() {
  saveBlob(await portalApi.reportsCsv({ type: typeFilter.value || undefined, limit: 1000 }), 'regulatory-reports.csv')
}

/** 手动跑一次反洗钱拆分规则。 */
async function amlScan() {
  const r = await portalApi.amlScan()
  ElMessage.success(r.created > 0 ? `命中拆分规则 ${r.created} 条，已登记可疑` : '本轮未命中拆分规则')
  await load()
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>监管报送</h2>
        <div class="sub">
          达到阈值的大额交易由清算与授权自动生成待报记录，可疑交易人工登记，状态只往前走
        </div>
      </div>
    </div>

    <div class="stat-grid">
      <div class="stat">
        <div class="stat-label">待报</div>
        <div class="stat-value">{{ summary.PENDING || 0 }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">已报</div>
        <div class="stat-value">{{ summary.SUBMITTED || 0 }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">已受理</div>
        <div class="stat-value">{{ summary.ACCEPTED || 0 }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">大额阈值</div>
        <div class="stat-value">{{ money(summary.THRESHOLD_MINOR || 0) }}</div>
      </div>
    </div>

    <div class="card">
      <div class="card-title">
        报送清单
        <div class="row">
          <el-select v-model="typeFilter" placeholder="全部类型" clearable style="width: 120px" @change="load">
            <el-option v-for="(v, k) in TYPE_TEXT" :key="k" :label="v" :value="k" />
          </el-select>
          <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 120px" @change="load">
            <el-option v-for="o in statusOptions" :key="o.code" :label="o.label" :value="o.code" />
          </el-select>
          <el-button @click="amlScan">跑拆分规则</el-button>
          <el-button @click="exportReports">导出 CSV</el-button>
          <el-button type="primary" @click="form.open = true">登记可疑</el-button>
        </div>
      </div>
      <el-table :data="rows" size="small" v-loading="loading" empty-text="暂无报送记录">
        <el-table-column prop="reportNo" label="报送编号" width="210" />
        <el-table-column label="类型" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.reportType === 'SUSPICIOUS' ? 'warning' : 'primary'">
              {{ TYPE_TEXT[row.reportType] || row.reportType }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="refType" label="来源" width="100" />
        <el-table-column prop="refNo" label="来源单号" width="200" show-overflow-tooltip />
        <el-table-column prop="counterparty" label="对手方" width="150" show-overflow-tooltip />
        <el-table-column label="金额" width="130" align="right">
          <template #default="{ row }">{{ money(row.amountMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="row.status === 'ACCEPTED' ? 'success' : row.status === 'SUBMITTED' ? 'primary' : 'warning'"
            >
              {{ statusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="说明" min-width="180" show-overflow-tooltip />
        <el-table-column label="时间" width="160">
          <template #default="{ row }">{{ time(row.submittedAt || row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'PENDING'" link type="primary" @click="submitReport(row)">报送</el-button>
            <el-button
              v-if="row.status === 'SUBMITTED'"
              link
              type="success"
              @click="acceptReport(row)"
            >
              受理
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="form.open" title="登记可疑交易" width="520px">
      <el-form label-width="90px">
        <el-form-item label="本方账号">
          <el-input v-model="form.accountNo" />
        </el-form-item>
        <el-form-item label="对手方">
          <el-input v-model="form.counterparty" placeholder="收款人/付款人" />
        </el-form-item>
        <el-form-item label="金额（元）">
          <el-input v-model="form.amountYuan" />
        </el-form-item>
        <el-form-item label="币种">
          <el-select v-model="form.currency">
            <el-option v-for="c in ['CNY', 'USD']" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联单号">
          <el-input v-model="form.refNo" placeholder="可空，如报文号或授权号" />
        </el-form-item>
        <el-form-item label="可疑点">
          <el-input v-model="form.remark" type="textarea" :rows="3" placeholder="拆分交易、频繁跨境、对手方异常等" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="form.open = false">取消</el-button>
        <el-button type="primary" :loading="form.saving" @click="create">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>