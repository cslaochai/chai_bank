<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import portalApi from '@/api/portal'
import { accountTypeText, amount, money, time } from '@/lib/format'

const accounts = ref([])
const rows = ref([])
const loading = ref(false)
const form = reactive({ accountNo: '', date: '' })

const orgs = ref([])
const orgNo = ref('')
const files = ref([])
const fileView = reactive({ open: false, title: '', content: '' })

async function loadFiles() {
  files.value = await portalApi.reconFiles({ orgNo: orgNo.value || undefined, limit: 30 })
}

async function generateFile() {
  if (!orgNo.value || !form.date) {
    ElMessage.warning('先选法人机构与业务日期')
    return
  }
  const f = await portalApi.generateReconFile({ orgNo: orgNo.value, date: form.date })
  ElMessage.success(`对账文件 ${f.fileNo} 已生成：${f.lineCount} 笔，贷记 ${money(f.creditMinor)}，借记 ${money(f.debitMinor)}`)
  await loadFiles()
}

async function viewFile(row) {
  fileView.content = await portalApi.reconFileContent(row.fileNo)
  fileView.title = row.fileName
  fileView.open = true
}

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.statements({ accountNo: form.accountNo || undefined, limit: 60 })
  } finally {
    loading.value = false
  }
}

async function generate() {
  if (!form.accountNo || !form.date) {
    ElMessage.warning('先选账户与对账日期')
    return
  }
  const vo = await portalApi.generateStatement({ accountNo: form.accountNo, date: form.date })
  ElMessage.success(`对账单 ${vo.statementNo} 已生成，期末余额 ${money(vo.closingMinor)}，共 ${vo.txnCount} 笔`)
  await load()
}

async function download(row) {
  const blob = await portalApi.statementCsv(row.statementNo)
  const url = URL.createObjectURL(new Blob([blob], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url
  a.download = `${row.statementNo}.csv`
  a.click()
  URL.revokeObjectURL(url)
}

/** 打印：后端渲 A4 横向对账单，新窗口直接打。 */
function printStatement(row) {
  window.open(portalApi.statementPrintUrl(row.statementNo), '_blank')
}

onMounted(async () => {
  accounts.value = await portalApi.accounts()
  const pia = accounts.value.find(a => a.accountType === 'PIA_CNY')
  form.accountNo = pia ? pia.accountNo : accounts.value[0]?.accountNo || ''
  const today = new Date()
  form.date = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
  await load()
  orgs.value = await portalApi.orgs()
  orgNo.value = orgs.value[0]?.orgNo || ''
  await loadFiles()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>对账单</h2>
        <div class="sub">按期初 + 当日借贷重算期末，可与平台侧逐笔勾对；同一账户同一日重复生成会覆盖重算</div>
      </div>
    </div>

    <div class="card">
      <div class="row">
        <el-select v-model="form.accountNo" style="width: 330px" @change="load">
          <el-option v-for="a in accounts" :key="a.accountNo" :value="a.accountNo"
                     :label="`${accountTypeText(a.accountType)} · ${a.accountNo}`" />
        </el-select>
        <el-date-picker v-model="form.date" type="date" value-format="YYYY-MM-DD" placeholder="对账日期" style="width: 170px" />
        <el-button type="primary" :loading="loading" @click="generate">生成 / 重算</el-button>
        <div class="spacer" />
        <span class="hint">对账日期不能晚于今天</span>
      </div>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>已生成对账单</strong>
        <span class="hint">共 {{ rows.length }} 条</span>
        <div class="spacer" />
        <el-button size="small" @click="load">刷新</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" size="small" class="mt-3">
        <el-table-column prop="statementNo" label="对账单号" min-width="180" />
        <el-table-column prop="statementDate" label="对账日" width="110" />
        <el-table-column label="期初余额" width="125" align="right">
          <template #default="{ row }"><span class="money">{{ amount(row.openingMinor) }}</span></template>
        </el-table-column>
        <el-table-column label="收入" width="120" align="right">
          <template #default="{ row }"><span class="money money-in">{{ amount(row.creditMinor) }}</span></template>
        </el-table-column>
        <el-table-column label="支出" width="120" align="right">
          <template #default="{ row }"><span class="money money-out">{{ amount(row.debitMinor) }}</span></template>
        </el-table-column>
        <el-table-column label="期末余额" width="130" align="right">
          <template #default="{ row }"><span class="money">{{ amount(row.closingMinor) }}</span></template>
        </el-table-column>
        <el-table-column prop="txnCount" label="笔数" width="70" align="right" />
        <el-table-column label="生成时间" width="160">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="printStatement(row)">打印</el-button>
            <el-button link type="primary" @click="download(row)">下载 CSV</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card mt-4">
      <div class="row">
        <strong>日终对账文件</strong>
        <span class="hint">HDR / DTL / TRL 三段，收单方按文件勾对</span>
        <div class="spacer" />
        <el-select v-model="orgNo" style="width: 190px" @change="loadFiles">
          <el-option v-for="o in orgs" :key="o.orgNo" :value="o.orgNo" :label="`${o.orgName}（${o.orgNo}）`" />
        </el-select>
        <el-date-picker v-model="form.date" type="date" value-format="YYYY-MM-DD" placeholder="业务日期" style="width: 160px" />
        <el-button type="primary" @click="generateFile">生成 / 重跑</el-button>
      </div>

      <el-table :data="files" size="small" class="mt-3">
        <el-table-column prop="fileNo" label="文件号" min-width="200" />
        <el-table-column prop="orgNo" label="法人" width="90" />
        <el-table-column prop="bizDate" label="业务日" width="110" />
        <el-table-column prop="lineCount" label="笔数" width="80" align="right" />
        <el-table-column label="贷记合计" width="140" align="right">
          <template #default="{ row }"><span class="money money-in">{{ amount(row.creditMinor) }}</span></template>
        </el-table-column>
        <el-table-column label="借记合计" width="140" align="right">
          <template #default="{ row }"><span class="money money-out">{{ amount(row.debitMinor) }}</span></template>
        </el-table-column>
        <el-table-column prop="checksum" label="校验值" width="100" />
        <el-table-column label="生成时间" width="160">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="viewFile(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="fileView.open" :title="fileView.title" width="880px">
      <pre class="file-body">{{ fileView.content }}</pre>
    </el-dialog>
  </div>
</template>

<style scoped>
.file-body {
  max-height: 520px;
  overflow: auto;
  margin: 0;
  padding: 12px;
  background: #f7fafd;
  border: 1px solid var(--line);
  border-radius: 8px;
  font-family: 'SF Mono', Consolas, monospace;
  font-size: 12px;
  line-height: 1.7;
}
</style>
