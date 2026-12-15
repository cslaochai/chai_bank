<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import portalApi from '@/api/portal'
import { money, time } from '@/lib/format'

/** 网络管理码：链路自检、密钥交换这类报文，收单方上线第一件事就是打 0800。 */
const MANAGE_CODES = [
  { code: '001301', label: '回声测试（30）' },
  { code: '001001', label: '签约登录（01）' },
  { code: '001161', label: '密钥交换（16）' },
  { code: '001201', label: '签退（20）' }
]

const echo = reactive({ manageCode: '001301', loading: false, result: null })
const logs = ref([])
const macForm = reactive({ data: '', mac: '', result: null })

const orgs = ref([])
const settleForm = reactive({ orgNo: '', currency: 'CNY' })
const settleFiles = ref([])
const fileView = reactive({ open: false, title: '', content: '', checksum: '' })

/** 8583 域字典：组包与解析的唯一口径，改表即改行为。 */
const fieldScope = ref('')
const fields = ref([])
const fieldSummary = ref(null)

async function loadFields() {
  fields.value = await portalApi.isoFields(fieldScope.value || undefined)
  fieldSummary.value = await portalApi.isoFieldSummary()
}

async function runEcho() {
  echo.loading = true
  try {
    echo.result = await portalApi.networkEcho({ manageCode: echo.manageCode })
    ElMessage.success(`0810 应答 ${echo.result.responseCode}，MAC ${echo.result.macValid ? '通过' : '不通过'}`)
    await loadLogs()
  } finally {
    echo.loading = false
  }
}

async function loadLogs() {
  logs.value = await portalApi.networkLogs(20)
}

async function verifyMac() {
  if (!macForm.data.trim()) {
    ElMessage.warning('把报文或待签串贴进来')
    return
  }
  macForm.result = await portalApi.macVerify({ data: macForm.data.trim(), mac: macForm.mac.trim() })
}

async function loadSettleFiles() {
  settleFiles.value = await portalApi.settleFiles({ orgNo: settleForm.orgNo || undefined, limit: 30 })
}

async function generateSettleFile() {
  if (!settleForm.orgNo) {
    ElMessage.warning('先选法人机构')
    return
  }
  const f = await portalApi.generateSettleFile({ orgNo: settleForm.orgNo, currency: settleForm.currency })
  ElMessage.success(`清算文件 ${f.fileNo}：${f.recordCount} 笔，净额 ${money(f.netMinor)}`)
  await loadSettleFiles()
}

/** 当日发现明细有误，重出更正版：版本号 +1，旧版置 SUPERSEDED。 */
async function regenerateSettleFile() {
  if (!settleForm.orgNo) {
    ElMessage.warning('先选法人机构')
    return
  }
  const f = await portalApi.generateSettleFile({
    orgNo: settleForm.orgNo,
    currency: settleForm.currency,
    force: true
  })
  ElMessage.success(`已重出更正版 ${f.fileNo}（v${f.revision}，批次 ${f.batchNo}）`)
  await loadSettleFiles()
}

async function viewFile(row) {
  const d = await portalApi.settleFileContent(row.fileNo)
  fileView.title = row.fileNo
  fileView.content = d.content
  fileView.checksum = d.checksum
  fileView.open = true
}

function copy(text) {
  navigator.clipboard?.writeText(text || '')
  ElMessage.success('已复制')
}

onMounted(async () => {
  await loadLogs()
  orgs.value = await portalApi.orgs()
  settleForm.orgNo = orgs.value[0]?.orgNo || 'CHB-CN'
  await loadSettleFiles()
  await loadFields()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>网络与清算</h2>
        <div class="sub">0800 管链路、VSS 管钱：链路不通金融报文直接被拒，清算文件决定该给收单行多少</div>
      </div>
    </div>

    <div class="card">
      <div class="row">
        <el-select v-model="echo.manageCode" style="width: 240px">
          <el-option v-for="c in MANAGE_CODES" :key="c.code" :label="c.label" :value="c.code" />
        </el-select>
        <el-button type="primary" :loading="echo.loading" @click="runEcho">打一次 0800</el-button>
        <span v-if="echo.result" class="muted">
          应答码 <b>{{ echo.result.responseCode }}</b> ·
          MAC {{ echo.result.macValid ? '一致' : '不一致' }} · {{ echo.result.rttMs }}ms · {{ echo.result.traceNo }}
        </span>
      </div>

      <div v-if="echo.result" class="hexbox">
        <div class="hexline">
          <span class="tag">0800 请求</span>
          <code>{{ echo.result.request }}</code>
          <el-button link type="primary" @click="copy(echo.result.request)">复制</el-button>
        </div>
        <div class="hexline">
          <span class="tag resp">0810 应答</span>
          <code>{{ echo.result.response }}</code>
          <el-button link type="primary" @click="copy(echo.result.response)">复制</el-button>
        </div>
        <div class="hexline">
          <span class="tag mac">DE64 MAC</span>
          <code>{{ echo.result.requestMac }}</code>
        </div>
      </div>

      <div class="maccheck">
        <div class="muted">MAC 复算：贴整份报文或待签串，验证与对端 MAC 是否配对（改一位即失败）</div>
        <el-input v-model="macForm.data" type="textarea" :rows="3" placeholder="报文十六进制 / 待签串" />
        <div class="row">
          <el-input v-model="macForm.mac" style="width: 240px" placeholder="对端 MAC，如 E9BD0D4634C3A8B3" />
          <el-button @click="verifyMac">复算</el-button>
          <span v-if="macForm.result" class="muted">
            期望 <b class="mono">{{ macForm.result.expected }}</b> ·
            <b :class="macForm.result.valid ? 'ok' : 'bad'">{{ macForm.result.valid ? '一致' : '不一致' }}</b>
          </span>
        </div>
      </div>

      <el-table :data="logs" size="small" style="margin-top: 14px">
        <el-table-column prop="mti" label="MTI" width="80" />
        <el-table-column prop="manageCode" label="管理码" width="110" />
        <el-table-column prop="stan" label="STAN" width="90" />
        <el-table-column prop="requestMac" label="MAC" width="180" />
        <el-table-column label="MAC 校验" width="100">
          <template #default="{ row }">
            <span :class="row.macValid ? 'ok' : 'bad'">{{ row.macValid ? '通过' : '不通过' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="responseCode" label="应答码" width="90" />
        <el-table-column prop="rttMs" label="耗时" width="80">
          <template #default="{ row }">{{ row.rttMs }}ms</template>
        </el-table-column>
        <el-table-column label="时间" min-width="160">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="row">
        <el-select v-model="settleForm.orgNo" style="width: 200px" @change="loadSettleFiles">
          <el-option v-for="o in orgs" :key="o.orgNo" :label="`${o.orgName}（${o.orgNo}）`" :value="o.orgNo" />
        </el-select>
        <el-select v-model="settleForm.currency" style="width: 130px" @change="loadSettleFiles">
          <el-option v-for="c in ['CNY', 'USD', 'SGD', 'HKD']" :key="c" :label="c" :value="c" />
        </el-select>
        <el-button type="primary" @click="generateSettleFile">生成清算文件</el-button>
        <el-button @click="regenerateSettleFile">重出更正版</el-button>
        <span class="muted">重复生成覆盖重算；重出更正版版本号 +1，旧版置 SUPERSEDED</span>
      </div>

      <el-table :data="settleFiles" size="small">
        <el-table-column prop="fileNo" label="文件号" width="230" />
        <el-table-column label="版本" width="80">
          <template #default="{ row }">v{{ row.revision || 1 }}</template>
        </el-table-column>
        <el-table-column prop="bizDate" label="业务日" width="120" />
        <el-table-column prop="batchNo" label="批次号" width="240" />
        <el-table-column prop="cardBrand" label="卡品牌" width="110" />
        <el-table-column prop="currency" label="币种" width="80" />
        <el-table-column prop="recordCount" label="笔数" width="80" />
        <el-table-column label="净额" width="160">
          <template #default="{ row }">{{ money(row.netMinor) }}</template>
        </el-table-column>
        <el-table-column prop="checksum" label="校验值" width="170" />
        <el-table-column prop="status" label="状态" width="110" />
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="primary" @click="viewFile(row)">全文</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="row">
        <div class="sub" style="flex: 1">
          ISO 8583 域字典
          <span v-if="fieldSummary">
            · 共 {{ fieldSummary.total }} 个域，其中必填 {{ fieldSummary.required }} 个，最大域号 {{ fieldSummary.maxFieldNo }}
          </span>
        </div>
        <el-select v-model="fieldScope" clearable placeholder="全部场景" style="width: 150px" @change="loadFields">
          <el-option label="授权 AUTH" value="AUTH" />
          <el-option label="清算 SETTLE" value="SETTLE" />
          <el-option label="网管 NETMGMT" value="NETMGMT" />
        </el-select>
      </div>

      <el-table :data="fields" size="small" max-height="360" style="margin-top: 8px">
        <el-table-column prop="fieldNo" label="域号" width="70" />
        <el-table-column prop="fieldName" label="名称" width="180" show-overflow-tooltip />
        <el-table-column prop="dataType" label="类型" width="100" />
        <el-table-column prop="maxLen" label="最大长度" width="90" />
        <el-table-column prop="formatDesc" label="格式" width="130" />
        <el-table-column prop="usageScope" label="场景" width="100" />
        <el-table-column label="必填" width="70">
          <template #default="{ row }">
            <el-tag v-if="row.requiredFlag" type="danger" size="small">必填</el-tag>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="说明" min-width="200" show-overflow-tooltip />
      </el-table>
    </div>

    <el-dialog v-model="fileView.open" :title="fileView.title" width="860px">
      <div class="muted" style="margin-bottom: 8px">校验值 {{ fileView.checksum }}</div>
      <pre class="filebox">{{ fileView.content }}</pre>
      <template #footer>
        <el-button @click="copy(fileView.content)">复制全文</el-button>
        <el-button type="primary" @click="fileView.open = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.hexbox {
  margin-top: 12px;
  background: #f6f9fc;
  border: 1px solid #e3ecf5;
  border-radius: 8px;
  padding: 10px 12px;
}

.hexline {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 4px 0;
}

.hexline code {
  flex: 1;
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
  word-break: break-all;
  color: #23405c;
}

.tag {
  flex: none;
  width: 84px;
  font-size: 12px;
  color: #0b4f8a;
  font-weight: 600;
}

.tag.resp {
  color: #1f7a4d;
}

.tag.mac {
  color: #8a5a0b;
}

.maccheck {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed #e3ecf5;
}

.maccheck .row {
  margin-top: 8px;
}

.mono {
  font-family: 'JetBrains Mono', Consolas, monospace;
}

.ok {
  color: #1f7a4d;
}

.bad {
  color: #c0392b;
}

.filebox {
  max-height: 420px;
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