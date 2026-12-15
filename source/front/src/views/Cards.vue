<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { money, time } from '@/lib/format'
import { dictText, useDicts } from '@/lib/dict'

const rows = ref([])
const bins = ref([])
const loading = ref(false)
const orgFilter = ref('')
const statusFilter = ref('')

const dicts = useDicts()
const statusText = code => dictText(dicts.value, 'CardStatus', code)
const STATUS_TYPE = { ACTIVE: 'success', FROZEN: 'warning', CLOSED: 'info' }

const form = reactive({
  open: false,
  bin: '424242',
  holderName: '',
  holderIdNo: '',
  cardType: 'DEBIT',
  currency: 'CNY',
  balanceYuan: '1000',
  creditYuan: '0'
})

const issued = ref(null)

const visible = computed(() =>
  rows.value.filter(
    r => (!orgFilter.value || r.orgNo === orgFilter.value) && (!statusFilter.value || r.status === statusFilter.value)
  )
)

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.cards({ limit: 100 })
  } finally {
    loading.value = false
  }
}

async function openCard() {
  if (!form.holderName) return ElMessage.warning('请填写持卡人')
  const body = {
    bin: form.bin,
    holderName: form.holderName,
    holderIdNo: form.holderIdNo || undefined,
    cardType: form.cardType,
    currency: form.currency,
    balanceMinor: Math.round(Number(form.balanceYuan || 0) * 100),
    creditLimitMinor: Math.round(Number(form.creditYuan || 0) * 100)
  }
  const vo = await portalApi.openCard(body)
  issued.value = vo
  form.open = false
  ElMessage.success(`开卡成功 ${vo.card.cardNoMasked}`)
  await load()
}

async function change(row, value, label) {
  await ElMessageBox.confirm(`确认将 ${row.cardNoMasked} 置为${label}？`, '卡状态', { type: 'warning' })
  await portalApi.cardStatus(row.cardNoMasked, value)
  ElMessage.success(`已${label}`)
  await load()
}

function money2(row) {
  return row.cardType === 'CREDIT'
    ? `${money(row.usedCreditMinor, row.currency)} / ${money(row.creditLimitMinor, row.currency)}`
    : money(row.balanceMinor, row.currency)
}

const drawer = reactive({ open: false, card: null, rows: [] })

async function openTxns(row) {
  drawer.card = row
  drawer.rows = await portalApi.cardTxns(row.cardNoMasked, 50)
  drawer.open = true
}

async function topup(row) {
  const { value } = await ElMessageBox.prompt(`给 ${row.cardNoMasked} 入金（元）`, '卡入金', {
    inputPattern: /^\d+(\.\d{1,2})?$/,
    inputErrorMessage: '请输入金额'
  })
  await portalApi.cardTopup(row.cardNoMasked, Math.round(Number(value) * 100), `TOP${Date.now()}`)
  ElMessage.success('入金成功')
  await load()
}

onMounted(async () => {
  bins.value = await portalApi.cardBins()
  await load()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>卡片管理</h2>
        <div class="sub">卡号只存哈希与掩码；冻结即拒付（应答 41），销卡即无效卡（14），授权按卡上限额与余额实时校验</div>
      </div>
      <div>
        <el-select v-model="orgFilter" placeholder="全部法人" clearable style="width: 130px; margin-right: 8px">
          <el-option label="境内 CHB-CN" value="CHB-CN" />
          <el-option label="境外 CHB-SG" value="CHB-SG" />
        </el-select>
        <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 120px; margin-right: 8px">
          <el-option label="正常" value="ACTIVE" />
          <el-option label="已冻结" value="FROZEN" />
          <el-option label="已销卡" value="CLOSED" />
        </el-select>
        <el-button type="primary" @click="form.open = true">开卡</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-card shadow="never" style="margin-bottom: 12px">
      <div class="sub" style="margin-bottom: 8px">卡段（BIN）</div>
      <el-table :data="bins" size="small">
        <el-table-column prop="bin" label="BIN" width="100" />
        <el-table-column prop="orgNo" label="归属法人" width="110" />
        <el-table-column prop="brand" label="品牌" width="110" />
        <el-table-column prop="cardType" label="卡类型" width="100" />
        <el-table-column prop="country" label="发卡国" width="90" />
        <el-table-column label="单笔限额" width="130" align="right">
          <template #default="{ row }">{{ money(row.singleLimitMinor, 'CNY') }}</template>
        </el-table-column>
        <el-table-column label="3DS 门槛" width="130" align="right">
          <template #default="{ row }">{{ money(row.threeDsThresholdMinor, 'CNY') }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" />
      </el-table>
    </el-card>

    <el-card shadow="never">
      <el-table :data="visible" size="small" v-loading="loading">
        <el-table-column prop="cardNoMasked" label="卡号" width="200" />
        <el-table-column prop="holderName" label="持卡人" width="110" />
        <el-table-column prop="orgNo" label="法人" width="100" />
        <el-table-column prop="cardType" label="类型" width="90">
          <template #default="{ row }">{{ row.cardType === 'CREDIT' ? '贷记' : '借记' }}</template>
        </el-table-column>
        <el-table-column prop="currency" label="币种" width="80" />
        <el-table-column label="余额 / 额度" width="200" align="right">
          <template #default="{ row }">{{ money2(row) }}</template>
        </el-table-column>
        <el-table-column label="单笔限额" width="120" align="right">
          <template #default="{ row }">{{ money(row.singleLimitMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column label="有效期" width="100">
          <template #default="{ row }">{{ String(row.expiryMonth).padStart(2, '0') }}/{{ row.expiryYear }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="STATUS_TYPE[row.status]" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="开卡时间" width="150">
          <template #default="{ row }">{{ time(row.openedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button link @click="openTxns(row)">流水</el-button>
            <el-button v-if="row.status === 'ACTIVE'" link type="primary" @click="topup(row)">入金</el-button>
            <el-button v-if="row.status === 'ACTIVE'" link type="warning" @click="change(row, 'FROZEN', '冻结')">冻结</el-button>
            <el-button v-if="row.status === 'FROZEN'" link type="success" @click="change(row, 'ACTIVE', '解冻')">解冻</el-button>
            <el-button v-if="row.status !== 'CLOSED'" link type="danger" @click="change(row, 'CLOSED', '销卡')">销卡</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="form.open" title="开卡" width="440px">
      <el-form label-width="90px">
        <el-form-item label="卡 BIN">
          <el-select v-model="form.bin" style="width: 100%">
            <el-option v-for="b in bins" :key="b.bin" :label="`${b.bin} ${b.brand} ${b.orgNo}`" :value="b.bin" />
          </el-select>
        </el-form-item>
        <el-form-item label="持卡人">
          <el-input v-model="form.holderName" placeholder="姓名" />
        </el-form-item>
        <el-form-item label="证件号">
          <el-input v-model="form.holderIdNo" placeholder="可脱敏，选填" />
        </el-form-item>
        <el-form-item label="卡类型">
          <el-select v-model="form.cardType" style="width: 100%">
            <el-option label="借记卡" value="DEBIT" />
            <el-option label="贷记卡" value="CREDIT" />
          </el-select>
        </el-form-item>
        <el-form-item label="币种">
          <el-select v-model="form.currency" style="width: 100%">
            <el-option label="CNY" value="CNY" />
            <el-option label="USD" value="USD" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.cardType === 'DEBIT'" label="初始余额">
          <el-input v-model="form.balanceYuan" placeholder="元" />
        </el-form-item>
        <el-form-item v-else label="信用额度">
          <el-input v-model="form.creditYuan" placeholder="元" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="form.open = false">取消</el-button>
        <el-button type="primary" @click="openCard">提交</el-button>
      </template>
    </el-dialog>

    <el-dialog :model-value="!!issued" title="开卡成功" width="460px" @close="issued = null">
      <el-alert type="success" :closable="false" show-icon title="卡号仅本次显示，之后只能看到掩码" />
      <div style="margin-top: 12px; font-size: 18px; letter-spacing: 1px">{{ issued?.pan }}</div>
      <div class="sub" style="margin-top: 8px">
        {{ issued?.card.holderName }} · {{ issued?.card.brand }} · {{ issued?.card.orgNo }} ·
        {{ issued?.card.currency }}
      </div>
      <template #footer>
        <el-button type="primary" @click="issued = null">已记录</el-button>
      </template>
    </el-dialog>
  <el-drawer v-model="drawer.open" :title="`卡流水 ${drawer.card?.cardNoMasked || ''}`" size="620px">
      <el-table :data="drawer.rows" size="small">
        <el-table-column prop="txnNo" label="流水号" width="180" />
        <el-table-column label="类型" width="90">
          <template #default="{ row }">
            {{ { AUTH: '授权扣款', REFUND: '退款', TOPUP: '入金', CHARGEBACK: '拒付退款' }[row.bizType] || row.bizType }}
          </template>
        </el-table-column>
        <el-table-column label="方向" width="70">
          <template #default="{ row }">
            <el-tag :type="row.direction === 'DEBIT' ? 'warning' : 'success'" size="small">
              {{ row.direction === 'DEBIT' ? '出' : '入' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="金额" width="110" align="right">
          <template #default="{ row }">{{ money(row.amountMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column label="记账后余额" width="120" align="right">
          <template #default="{ row }">{{ money(row.balanceAfterMinor, row.currency) }}</template>
        </el-table-column>
        <el-table-column label="时间">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>