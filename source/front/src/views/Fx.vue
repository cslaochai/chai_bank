<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText } from '@/lib/dict'
import { amount, money, time } from '@/lib/format'

const dicts = useDicts()

const accounts = ref([])
const rates = ref([])
const deals = ref([])
const summary = ref({})
const config = ref({})
const loading = ref(false)
const filter = reactive({ dealType: '' })

const form = reactive(blank())

function blank() {
  return {
    dealType: 'SETTLE',
    pairCode: 'USD/CNY',
    fxAccountNo: '',
    cnyAccountNo: '',
    fxAmountYuan: 0,
    remark: ''
  }
}

const fxAccounts = computed(() => accounts.value.filter(a => a.currency !== 'CNY'))
const cnyAccounts = computed(() => accounts.value.filter(a => a.currency === 'CNY'))
const pair = computed(() => rates.value.find(r => r.pairCode === form.pairCode))
const price = computed(() => {
  if (!pair.value) return 0
  return Number(form.dealType === 'SETTLE' ? pair.value.spotBuy : pair.value.spotSell)
})
/** 预估折算：外币金额 × 牌价，手续费按万分比从人民币腿扣加。 */
const estimate = computed(() => {
  const fx = Math.round((Number(form.fxAmountYuan) || 0) * 100)
  const cny = Math.round(fx * price.value)
  const fee = Math.round(cny * (Number(config.value.feeBps) || 0) / 10000)
  return {
    fxMinor: fx,
    cnyMinor: cny,
    feeMinor: fee,
    settleMinor: form.dealType === 'SETTLE' ? cny - fee : cny + fee
  }
})

async function load() {
  loading.value = true
  try {
    deals.value = await portalApi.fxDeals({ dealType: filter.dealType || undefined })
    summary.value = await portalApi.fxSummary()
    rates.value = await portalApi.fxRates()
  } finally {
    loading.value = false
  }
}

function accLabel(a) {
  return `${a.accountNo}・${a.currency}・${a.accountName || a.accountType}`
}

function typeTag(code) {
  return code === 'SETTLE' ? 'success' : 'warning'
}

async function submit() {
  const f = form
  if (!f.fxAccountNo || !f.cnyAccountNo) {
    ElMessage.warning('先选外币户与人民币户')
    return
  }
  if (!f.fxAmountYuan || Number(f.fxAmountYuan) <= 0) {
    ElMessage.warning('填一下金额')
    return
  }
  await portalApi.fxDeal({
    dealType: f.dealType,
    pairCode: f.pairCode,
    fxAccountNo: f.fxAccountNo,
    cnyAccountNo: f.cnyAccountNo,
    fxAmountMinor: Math.round(Number(f.fxAmountYuan) * 100),
    operator: localStorage.getItem('chaibank.maker') || 'chen',
    remark: f.remark
  })
  ElMessage.success(f.dealType === 'SETTLE' ? '结汇已完成' : '购汇已完成')
  form.fxAmountYuan = 0
  form.remark = ''
  accounts.value = await portalApi.accounts()
  await load()
}

onMounted(async () => {
  config.value = await portalApi.fxConfig()
  form.pairCode = config.value.defaultPair || 'USD/CNY'
  form.fxAccountNo = config.value.defaultFxAccount || ''
  form.cnyAccountNo = config.value.defaultCnyAccount || ''
  accounts.value = await portalApi.accounts()
  await load()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>结售汇</h2>
        <div class="sub">结汇按买入价把外币换成人民币，购汇按卖出价用人民币换外币，手续费随人民币腿一次性收付</div>
      </div>
      <div class="row">
        <el-button @click="load()">刷新</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">今日结汇</div>
        <div class="stat-value">{{ money(summary.settleCnyMinor || 0) }}</div>
        <div class="stat-foot">客户卖出外币所得人民币</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日购汇</div>
        <div class="stat-value">{{ money(summary.purchaseCnyMinor || 0) }}</div>
        <div class="stat-foot">客户买入外币付出人民币</div>
      </div>
      <div class="stat">
        <div class="stat-label">今日手续费</div>
        <div class="stat-value">{{ money(summary.feeMinor || 0) }}</div>
        <div class="stat-foot">按成交金额 {{ config.feeBps || 0 }} 万分比计收</div>
      </div>
      <div class="stat">
        <div class="stat-label">成交笔数</div>
        <div class="stat-value">{{ summary.count || 0 }}<small>笔</small></div>
        <div class="stat-foot">结汇与购汇合计</div>
      </div>
    </div>

    <div class="row" style="align-items: flex-start; gap: 16px">
      <div class="card" style="flex: 1; min-width: 420px">
        <div style="font-weight: 600; margin-bottom: 10px">下单</div>
        <el-form label-width="88px" size="small">
          <el-form-item label="方向">
            <el-radio-group v-model="form.dealType">
              <el-radio-button value="SETTLE">结汇</el-radio-button>
              <el-radio-button value="PURCHASE">购汇</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="币对">
            <el-select v-model="form.pairCode" style="width: 100%">
              <el-option v-for="r in rates" :key="r.pairCode" :label="r.pairCode" :value="r.pairCode" />
            </el-select>
          </el-form-item>
          <el-form-item label="外币账户">
            <el-select v-model="form.fxAccountNo" filterable style="width: 100%">
              <el-option v-for="a in fxAccounts" :key="a.accountNo" :label="accLabel(a)" :value="a.accountNo" />
            </el-select>
          </el-form-item>
          <el-form-item label="人民币账户">
            <el-select v-model="form.cnyAccountNo" filterable style="width: 100%">
              <el-option v-for="a in cnyAccounts" :key="a.accountNo" :label="accLabel(a)" :value="a.accountNo" />
            </el-select>
          </el-form-item>
          <el-form-item label="外币金额">
            <el-input v-model="form.fxAmountYuan" type="number">
              <template #append>{{ pair?.baseCcy || 'USD' }}</template>
            </el-input>
          </el-form-item>
          <el-form-item label="成交价">
            <span>{{ price || '-' }}</span>
            <span class="hint" style="margin-left: 8px">
              {{ form.dealType === 'SETTLE' ? '现汇买入价' : '现汇卖出价' }}
            </span>
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="form.remark" placeholder="选填" />
          </el-form-item>
          <el-form-item label="预估">
            <div style="line-height: 1.7">
              <div>折算人民币 {{ money(estimate.cnyMinor) }}</div>
              <div>手续费 {{ money(estimate.feeMinor) }}</div>
              <div>
                {{ form.dealType === 'SETTLE' ? '到手人民币' : '共付人民币' }}
                <b>{{ money(estimate.settleMinor) }}</b>
              </div>
            </div>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="submit">确认成交</el-button>
          </el-form-item>
        </el-form>
      </div>

      <div class="card" style="width: 380px">
        <div style="font-weight: 600; margin-bottom: 10px">牌价</div>
        <el-table :data="rates" size="small">
          <el-table-column prop="pairCode" label="币对" width="96" />
          <el-table-column label="买入价" width="92" align="right">
            <template #default="{ row }">{{ Number(row.spotBuy).toFixed(4) }}</template>
          </el-table-column>
          <el-table-column label="卖出价" width="92" align="right">
            <template #default="{ row }">{{ Number(row.spotSell).toFixed(4) }}</template>
          </el-table-column>
          <el-table-column label="生效" min-width="130">
            <template #default="{ row }">{{ time(row.effectiveAt) }}</template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <div class="card" style="margin-top: 16px">
      <div class="row" style="margin-bottom: 12px">
        <el-select v-model="filter.dealType" placeholder="全部方向" clearable style="width: 150px"
                   @change="load()">
          <el-option label="结汇" value="SETTLE" />
          <el-option label="购汇" value="PURCHASE" />
        </el-select>
      </div>
      <el-table v-loading="loading" :data="deals" size="small">
        <el-table-column prop="dealNo" label="成交编号" width="200" />
        <el-table-column label="方向" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="typeTag(row.dealType)">{{ dictText(dicts, 'FxDealType', row.dealType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="pairCode" label="币对" width="96" />
        <el-table-column label="外币金额" width="130" align="right">
          <template #default="{ row }">{{ amount(row.fxAmountMinor) }}</template>
        </el-table-column>
        <el-table-column label="成交价" width="100" align="right">
          <template #default="{ row }">{{ Number(row.rate).toFixed(4) }}</template>
        </el-table-column>
        <el-table-column label="人民币" width="130" align="right">
          <template #default="{ row }">{{ money(row.cnyAmountMinor) }}</template>
        </el-table-column>
        <el-table-column label="手续费" width="100" align="right">
          <template #default="{ row }">{{ money(row.feeMinor) }}</template>
        </el-table-column>
        <el-table-column label="实际收付" width="130" align="right">
          <template #default="{ row }">{{ money(row.settleMinor) }}</template>
        </el-table-column>
        <el-table-column prop="operator" label="经办" width="90" />
        <el-table-column label="成交时间" width="150">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip />
      </el-table>
    </div>
  </div>
</template>