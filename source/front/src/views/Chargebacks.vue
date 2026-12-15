<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { money, time } from '@/lib/format'

const rows = ref([])
const loading = ref(false)
const statusFilter = ref('')
const reasons = ref([])

const STAGE_TEXT = { FIRST: '首次拒付', REPRESENTMENT: '收单行申驳', ARBITRATION: '仲裁' }
const STATUS_TEXT = { INITIATED: '待收单行答复', ACCEPTED: '拒付成立', REJECTED: '已申驳', ARBITRATED: '仲裁成立', CLOSED: '仲裁败诉' }
const STATUS_TYPE = { INITIATED: 'warning', ACCEPTED: 'danger', REJECTED: 'info', ARBITRATED: 'success', CLOSED: 'info' }

const form = reactive({ open: false, authNo: '', amountYuan: '100', reasonCode: '13.3', reasonText: '' })

const visible = computed(() =>
  statusFilter.value ? rows.value.filter(r => r.status === statusFilter.value) : rows.value
)

/** 当前选中原因码的答复时限，给发卡行看还剩几天。 */
const selectedReason = computed(() => reasons.value.find(r => r.code === form.reasonCode))

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.chargebacks({ limit: 100 })
  } finally {
    loading.value = false
  }
}

async function raise() {
  if (!form.authNo) return ElMessage.warning('请填写原授权号')
  const amount = Math.round(Number(form.amountYuan) * 100)
  if (!amount || amount <= 0) return ElMessage.warning('拒付金额必须大于 0')
  const vo = await portalApi.raiseChargeback({
    authNo: form.authNo.trim(),
    amountMinor: amount,
    reasonCode: form.reasonCode,
    reasonText: form.reasonText || undefined
  })
  ElMessage.success(`拒付 ${vo.chargebackNo} 已发起，报文 MAC ${vo.mac}`)
  form.open = false
  await load()
}

async function accept(row) {
  await ElMessageBox.confirm(
    `接受拒付 ${row.chargebackNo}？接受后 ${money(row.amountMinor, row.currency)} 从收单行退回发卡行`,
    '接受拒付',
    { type: 'warning' }
  )
  const vo = await portalApi.acceptChargeback(row.chargebackNo)
  ElMessage.success(`拒付成立，入账 ${vo.settleRef}`)
  await load()
}

async function reject(row) {
  const { value } = await ElMessageBox.prompt('申驳理由（发给发卡行）', '收单行申驳', {
    confirmButtonText: '提交申驳',
    cancelButtonText: '取消',
    inputValue: '交易凭证有效，持卡人已签收'
  })
  await portalApi.rejectChargeback(row.chargebackNo, value)
  ElMessage.success('已申驳，等发卡行仲裁')
  await load()
}

async function arbitrate(row) {
  const { value } = await ElMessageBox.prompt('仲裁结果：输入 1 发卡行胜诉，0 收单行胜诉', '发起仲裁', {
    confirmButtonText: '提交',
    cancelButtonText: '取消',
    inputValue: '1'
  })
  const win = String(value).trim() === '1'
  await portalApi.arbitrateChargeback(row.chargebackNo, win)
  ElMessage.success(win ? '仲裁成立，资金已退回' : '仲裁败诉，拒付关闭')
  await load()
}

function reasonText(code) {
  return (reasons.value.find(r => r.code === code) || {}).name || code
}

onMounted(async () => {
  await load()
  reasons.value = await portalApi.chargebackReasons()
  if (!reasons.value.some(r => r.code === form.reasonCode)) {
    form.reasonCode = reasons.value[0]?.code || ''
  }
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>拒付处理</h2>
        <div class="sub">发卡行发起 → 收单行七天内答复 → 申驳后仲裁；拒付成立才动账，落到该法人清算资金池</div>
      </div>
      <div>
        <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 150px; margin-right: 8px">
          <el-option label="待答复" value="INITIATED" />
          <el-option label="已成立" value="ACCEPTED" />
          <el-option label="已申驳" value="REJECTED" />
          <el-option label="仲裁成立" value="ARBITRATED" />
          <el-option label="仲裁败诉" value="CLOSED" />
        </el-select>
        <el-button type="primary" @click="form.open = true">发起拒付</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card shadow="never">
      <el-table :data="visible" size="small" v-loading="loading">
        <el-table-column prop="chargebackNo" label="拒付单号" width="215" />
        <el-table-column prop="authNo" label="原授权号" width="200" />
        <el-table-column prop="merchantName" label="商户" min-width="150" show-overflow-tooltip />
        <el-table-column label="金额" width="130" align="right">
          <template #default="{ row }">{{ money(row.amountMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column label="原因" width="150">
          <template #default="{ row }">{{ row.reasonCode }} {{ reasonText(row.reasonCode) }}</template>
        </el-table-column>
        <el-table-column label="阶段" width="110">
          <template #default="{ row }">{{ STAGE_TEXT[row.stage] || row.stage }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag :type="STATUS_TYPE[row.status]" size="small">{{ STATUS_TEXT[row.status] || row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="答复截止" width="110">
          <template #default="{ row }">{{ row.dueDate || '-' }}</template>
        </el-table-column>
        <el-table-column label="发起时间" width="150">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'INITIATED'" link type="danger" @click="accept(row)">接受</el-button>
            <el-button v-if="row.status === 'INITIATED'" link type="primary" @click="reject(row)">申驳</el-button>
            <el-button v-if="row.status === 'REJECTED'" link type="warning" @click="arbitrate(row)">仲裁</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="form.open" title="发起拒付" width="460px">
      <el-form label-width="90px">
        <el-form-item label="原授权号">
          <el-input v-model="form.authNo" placeholder="在卡授权监控页复制" />
        </el-form-item>
        <el-form-item label="拒付金额">
          <el-input v-model="form.amountYuan" placeholder="元，例如 100" />
        </el-form-item>
        <el-form-item label="原因码">
          <el-select v-model="form.reasonCode" filterable style="width: 100%">
            <el-option
              v-for="r in reasons"
              :key="r.brand + r.code"
              :label="`${r.brand} ${r.code} ${r.name}`"
              :value="r.code"
            />
          </el-select>
          <div v-if="selectedReason" class="muted" style="font-size: 12px; margin-top: 4px">
            答复时限 {{ selectedReason.dueDays }} 天 · {{ selectedReason.representable ? '收单行可申驳' : '不可申驳' }}
          </div>
        </el-form-item>
        <el-form-item label="补充说明">
          <el-input v-model="form.reasonText" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="form.open = false">取消</el-button>
        <el-button type="primary" @click="raise">提交拒付</el-button>
      </template>
    </el-dialog>
  </div>
</template>