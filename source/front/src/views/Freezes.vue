<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText, dictOptions } from '@/lib/dict'
import { money, time } from '@/lib/format'

const dicts = useDicts()

const accounts = ref([])
const rows = ref([])
const loading = ref(false)
const summary = ref({})
const filter = reactive({ accountNo: '', status: '', freezeType: '' })

const dialog = reactive({ open: false, form: blank() })
const release = reactive({ open: false, row: null, operator: '', reason: '' })

function blank() {
  return {
    accountNo: '',
    freezeType: 'PARTIAL',
    reasonCode: 'RISK',
    reason: '',
    amountYuan: 0,
    operator: localStorage.getItem('chaibank.maker') || 'chen',
    expireDays: 0
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.freezes({
      accountNo: filter.accountNo || undefined,
      status: filter.status || undefined,
      freezeType: filter.freezeType || undefined
    })
    summary.value = await portalApi.freezeSummary()
  } finally {
    loading.value = false
  }
}

function openDialog() {
  dialog.form = blank()
  dialog.open = true
}

const needAmount = () => dialog.form.freezeType === 'PARTIAL'

async function submit() {
  const f = dialog.form
  if (!f.accountNo) {
    ElMessage.warning('先选账户')
    return
  }
  if (needAmount() && (!f.amountYuan || Number(f.amountYuan) <= 0)) {
    ElMessage.warning('部分冻结要填冻结金额')
    return
  }
  await portalApi.freezeCreate({
    accountNo: f.accountNo,
    freezeType: f.freezeType,
    reasonCode: f.reasonCode,
    reason: f.reason,
    amountMinor: needAmount() ? Math.round(Number(f.amountYuan) * 100) : 0,
    operator: f.operator,
    expireDays: f.expireDays || null
  })
  ElMessage.success('已登记冻结')
  dialog.open = false
  await load()
}

function openRelease(row) {
  release.row = row
  release.operator = localStorage.getItem('chaibank.maker') || 'li'
  release.reason = ''
  release.open = true
}

async function doRelease() {
  if (!release.operator) {
    ElMessage.warning('填一下解冻经办人')
    return
  }
  await portalApi.freezeRelease(release.row.freezeNo, release.operator, release.reason || '人工解除')
  ElMessage.success('已解冻')
  release.open = false
  await load()
}

async function runExpire() {
  const n = await portalApi.freezeExpire()
  ElMessage.success(n > 0 ? `已自动解冻 ${n} 笔到期登记` : '没有到期的登记')
  await load()
}

function typeText(code) {
  return dictText(dicts, 'FreezeType', code)
}

function typeTag(code) {
  if (code === 'FULL') return 'danger'
  if (code === 'STOP_PAY') return 'warning'
  return undefined
}

function reasonText(code) {
  return dictText(dicts, 'FreezeReason', code)
}

function statusText(code) {
  return dictText(dicts, 'FreezeStatus', code)
}

function statusTag(code) {
  if (code === 'ACTIVE') return 'danger'
  if (code === 'EXPIRED') return 'info'
  return 'success'
}

function accLabel(no) {
  const a = accounts.value.find(x => x.accountNo === no)
  return a ? `${no}・${a.currency}・${a.accountName || a.accountType}` : no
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
        <h2>冻结与止付</h2>
        <div class="sub">全额冻结压账户状态只收不付，部分冻结只占可用余额，止付只看登记拦出款</div>
      </div>
      <div class="row">
        <el-button type="primary" @click="openDialog">新增冻结</el-button>
        <el-button @click="runExpire">跑到期解冻</el-button>
        <el-button @click="load()">刷新</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">冻结中登记</div>
        <div class="stat-value">{{ summary.activeCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">含全额、部分与止付</div>
      </div>
      <div class="stat">
        <div class="stat-label">已冻结金额</div>
        <div class="stat-value">{{ money(summary.frozenAmountMinor || 0) }}</div>
        <div class="stat-foot">只算部分冻结占用的可用</div>
      </div>
      <div class="stat">
        <div class="stat-label">止付中</div>
        <div class="stat-value">{{ summary.stopPayCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">余额不动，出款入口拦</div>
      </div>
      <div class="stat">
        <div class="stat-label">已解冻</div>
        <div class="stat-value">{{ summary.releasedCount || 0 }}<small>笔</small></div>
        <div class="stat-foot">累计人工与到期解冻</div>
      </div>
    </div>

    <div class="card">
      <div class="row" style="margin-bottom: 12px">
        <el-select v-model="filter.accountNo" placeholder="全部账户" clearable filterable style="width: 210px"
                   @change="load()">
          <el-option v-for="a in accounts" :key="a.accountNo" :label="accLabel(a.accountNo)" :value="a.accountNo" />
        </el-select>
        <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 140px"
                   @change="load()">
          <el-option v-for="o in dictOptions(dicts, 'FreezeStatus')" :key="o.code"
                     :label="o.label" :value="o.code" />
        </el-select>
        <el-select v-model="filter.freezeType" placeholder="全部类型" clearable style="width: 140px"
                   @change="load()">
          <el-option v-for="o in dictOptions(dicts, 'FreezeType')" :key="o.code"
                     :label="o.label" :value="o.code" />
        </el-select>
      </div>

      <el-table v-loading="loading" :data="rows" size="small">
        <el-table-column prop="freezeNo" label="冻结编号" width="190" />
        <el-table-column prop="accountNo" label="账号" width="155" />
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="typeTag(row.freezeType)">{{ typeText(row.freezeType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="原因" width="110">
          <template #default="{ row }">{{ reasonText(row.reasonCode) }}</template>
        </el-table-column>
        <el-table-column label="冻结金额" width="120" align="right">
          <template #default="{ row }">
            <span :class="row.amountMinor ? '' : 'hint'">{{ row.amountMinor ? money(row.amountMinor) : '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="经办" width="90" />
        <el-table-column label="到期" width="150">
          <template #default="{ row }">
            <span :class="row.expireAt ? '' : 'hint'">{{ row.expireAt ? time(row.expireAt) : '长期' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="解冻" width="150">
          <template #default="{ row }">
            <span :class="row.releasedBy ? '' : 'hint'">{{ row.releasedAt ? time(row.releasedAt) : '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="说明" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'ACTIVE'" link type="primary" size="small" @click="openRelease(row)">
              解冻
            </el-button>
            <span v-else class="hint">已结束</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="dialog.open" title="新增冻结" width="600px">
      <el-form label-width="90px" size="small">
        <el-form-item label="账户">
          <el-select v-model="dialog.form.accountNo" filterable style="width: 100%" placeholder="选择要冻结的账户">
            <el-option v-for="a in accounts" :key="a.accountNo" :label="accLabel(a.accountNo)" :value="a.accountNo" />
          </el-select>
        </el-form-item>
        <div class="row">
          <el-form-item label="类型" style="width: 48%">
            <el-select v-model="dialog.form.freezeType" style="width: 100%">
              <el-option v-for="o in dictOptions(dicts, 'FreezeType')" :key="o.code"
                         :label="o.label" :value="o.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="原因" style="width: 48%">
            <el-select v-model="dialog.form.reasonCode" style="width: 100%">
              <el-option v-for="o in dictOptions(dicts, 'FreezeReason')" :key="o.code"
                         :label="o.label" :value="o.code" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item v-if="needAmount()" label="冻结金额">
          <el-input v-model="dialog.form.amountYuan" type="number"><template #append>元</template></el-input>
        </el-form-item>
        <div class="row">
          <el-form-item label="经办人" style="width: 48%">
            <el-input v-model="dialog.form.operator" />
          </el-form-item>
          <el-form-item label="有效天数" style="width: 48%">
            <el-input v-model="dialog.form.expireDays" type="number" placeholder="0 表示长期" />
          </el-form-item>
        </div>
        <el-form-item label="说明">
          <el-input v-model="dialog.form.reason" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <span class="hint" style="float: left">
          全额冻结把账户置为冻结，动账只进不出；部分冻结只占可用余额
        </span>
        <el-button @click="dialog.open = false">取消</el-button>
        <el-button type="primary" @click="submit">登记</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="release.open" title="解冻" width="460px">
      <div class="hint" style="margin-bottom: 12px">
        {{ release.row?.freezeNo }}・{{ release.row?.accountNo }}・{{ typeText(release.row?.freezeType) }}・
        {{ release.row?.amountMinor ? money(release.row.amountMinor) : '全部' }}
      </div>
      <el-form label-width="80px" size="small">
        <el-form-item label="经办人">
          <el-input v-model="release.operator" />
        </el-form-item>
        <el-form-item label="原因">
          <el-input v-model="release.reason" type="textarea" :rows="2" placeholder="如 缴清欠费 / 风控解除" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="release.open = false">取消</el-button>
        <el-button type="primary" @click="doRelease">确认解冻</el-button>
      </template>
    </el-dialog>
  </div>
</template>