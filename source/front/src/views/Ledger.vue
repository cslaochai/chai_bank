<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import portalApi from '@/api/portal'
import { accountTypeText, amount, money, time } from '@/lib/format'

const accounts = ref([])
const accountNo = ref('')
const entries = ref([])
const tb = ref([])
const totals = ref({})
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    entries.value = await portalApi.ledgerEntries({ accountNo: accountNo.value || undefined, limit: 200 })
    tb.value = await portalApi.trialBalance()
    totals.value = await portalApi.ledgerTotals()
  } finally {
    loading.value = false
  }
}

async function postNow() {
  const n = await portalApi.ledgerPost()
  ElMessage.success(n ? `已补记 ${n} 笔流水的分录` : '没有待补记的流水')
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
        <h2>记账分录</h2>
        <div class="sub">一条流水拆借贷两腿：进钱借存放同业、贷单位活期存款，出钱反向；日终按科目出试算平衡</div>
      </div>
      <div>
        <el-button @click="postNow">立即补记</el-button>
        <el-button type="primary" :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="card" style="margin-bottom: 12px">
      <div class="row">
        <strong>试算平衡</strong>
        <el-tag v-if="totals.debitTotal !== undefined" size="small" :type="totals.debitTotal === totals.creditTotal ? 'success' : 'danger'">
          {{ totals.debitTotal === totals.creditTotal ? '借贷平衡' : '不平衡' }}
        </el-tag>
        <span class="hint">借方合计 {{ amount(totals.debitTotal || 0) }} / 贷方合计 {{ amount(totals.creditTotal || 0) }}</span>
      </div>

      <el-table :data="tb" size="small" class="mt-3">
        <el-table-column prop="code" label="科目号" width="90" />
        <el-table-column prop="name" label="科目名称" min-width="150" />
        <el-table-column prop="type" label="类型" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.type === 'ASSET' ? 'info' : 'warning'">
              {{ row.type === 'ASSET' ? '资产' : '负债' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="借方发生额" width="160" align="right">
          <template #default="{ row }"><span class="money">{{ amount(row.debit) }}</span></template>
        </el-table-column>
        <el-table-column label="贷方发生额" width="160" align="right">
          <template #default="{ row }"><span class="money">{{ amount(row.credit) }}</span></template>
        </el-table-column>
        <el-table-column label="余额（借正贷负）" width="180" align="right">
          <template #default="{ row }"><span class="money">{{ amount(row.net) }}</span></template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="row">
        <strong>分录明细</strong>
        <div class="spacer" />
        <el-select v-model="accountNo" clearable placeholder="全部账户" style="width: 320px" @change="load">
          <el-option v-for="a in accounts" :key="a.accountNo" :value="a.accountNo"
                     :label="`${accountTypeText(a.accountType)} · ${a.accountNo}`" />
        </el-select>
      </div>

      <el-table v-loading="loading" :data="entries" size="small" class="mt-3" max-height="560">
        <el-table-column prop="voucherNo" label="凭证号" min-width="200" show-overflow-tooltip />
        <el-table-column prop="entryNo" label="序号" width="65" />
        <el-table-column label="借贷" width="70">
          <template #default="{ row }">
            <el-tag size="small" :type="row.direction === 'D' ? 'info' : 'success'">{{ row.direction === 'D' ? '借' : '贷' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="ledgerCode" label="科目" width="80" />
        <el-table-column prop="ledgerName" label="科目名称" width="140" />
        <el-table-column label="金额" width="150" align="right">
          <template #default="{ row }"><span class="money">{{ money(row.amountMinor, row.currency) }}</span></template>
        </el-table-column>
        <el-table-column prop="accountNo" label="账户" width="170" />
        <el-table-column prop="bizType" label="业务类型" width="150" />
        <el-table-column prop="refNo" label="业务单号" min-width="190" show-overflow-tooltip />
        <el-table-column label="发生时间" width="160">
          <template #default="{ row }">{{ time(row.occurredAt) }}</template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>