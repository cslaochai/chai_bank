<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { authResultText, authResultType, money, time } from '@/lib/format'
import { loadOrgs, orgName } from '@/lib/orgs'

const rows = ref([])
const loading = ref(false)
const orgFilter = ref('')
let timer = null

const preForm = reactive({ open: false, cardNo: '4242420000000001', amountYuan: '1200', currency: 'CNY', merchantName: '演示商户', channel: 'ECOM' })

const TYPE_TEXT = { AUTH: '直接授权', PRE_AUTH: '预授权', CAPTURE: '请款' }
const LIFECYCLE_TEXT = { NONE: '-', OPEN: '冻结中', PARTIAL: '部分请款', CLOSED: '已结清', VOIDED: '已撤销' }
const LIFECYCLE_TYPE = { NONE: 'info', OPEN: 'warning', PARTIAL: 'warning', CLOSED: 'success', VOIDED: 'danger' }

/** 按法人过滤后的授权流水（客户端过滤，数据量小）。 */
const visible = computed(() => (orgFilter.value ? rows.value.filter(r => r.orgNo === orgFilter.value) : rows.value))

/** silent=true 用于轮询，不整表遮罩。 */
async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    rows.value = await portalApi.auths(100)
  } finally {
    if (!silent) loading.value = false
  }
}

/**
 * 3DS2 两段认证：先 AReq 判断 frictionless 还是 challenge，
 * challenge 时再让人输短信码（演示固定 123456）。
 */
const threeDs = reactive({ open: false, loading: false, row: null, session: null, otp: '' })

function token() {
  return localStorage.getItem('chaibank.token') || ''
}

async function postBank(url) {
  const res = await fetch(url, { method: 'POST', headers: { Authorization: `Bearer ${token()}` } })
  return res.json()
}

async function openThreeDs(row) {
  threeDs.open = true
  threeDs.loading = true
  threeDs.row = row
  threeDs.session = null
  threeDs.otp = ''
  try {
    const data = await postBank(`/api/portal/3ds/authenticate?authNo=${row.authNo}&deviceChannel=02`)
    if (data.code !== 200) {
      ElMessage.error(data.message || '3DS 认证失败')
      threeDs.open = false
      return
    }
    threeDs.session = data.data
    if (data.data.status === 'AUTHENTICATED') {
      ElMessage.success('免挑战通过（frictionless）')
      await load()
    }
  } finally {
    threeDs.loading = false
  }
}

async function submitOtp() {
  if (!/^\d{6}$/.test(threeDs.otp)) {
    ElMessage.warning('请输入 6 位短信验证码')
    return
  }
  threeDs.loading = true
  try {
    const data = await postBank(`/api/portal/3ds/challenge?transId=${threeDs.session.transId}&otp=${threeDs.otp}`)
    if (data.code !== 200) {
      ElMessage.error(data.message || '验证码校验失败')
      return
    }
    threeDs.session = data.data
    ElMessage[data.data.status === 'AUTHENTICATED' ? 'success' : 'error'](
      data.data.status === 'AUTHENTICATED' ? '验证码正确，授权批准' : '验证码错误，授权拒绝'
    )
    await load()
  } finally {
    threeDs.loading = false
  }
}

/** 报文详情：请求/响应原文与逐域解析，排障时对着卡组织报文核对。 */
const isoView = reactive({ open: false, loading: false, authNo: '', mti: '', request: '', response: '', reqFields: [], respFields: [] })

/** 响应报文类型 = 请求 MTI 末两位 +10：0100→0110、0200→0210、0420→0430。 */
const isoRespMti = computed(() => {
  const m = isoView.mti || '0100'
  return m.slice(0, 2) + String(Number(m.slice(2)) + 10).padStart(2, '0')
})

async function openIso(row) {
  isoView.open = true
  isoView.loading = true
  isoView.authNo = row.authNo
  try {
    const res = await fetch(`/api/bank/cards/auth/${row.authNo}/iso`, {
      headers: { Authorization: `Bearer ${localStorage.getItem('chaibank.token') || ''}` }
    })
    const data = await res.json()
    if (data.code !== 200) {
      ElMessage.error(data.message || '报文读取失败')
      isoView.open = false
      return
    }
    const d = data.data
    isoView.mti = d.mti || '0100'
    isoView.request = d.request || ''
    isoView.response = d.response || ''
    isoView.reqFields = toRows(d.requestFields)
    isoView.respFields = toRows(d.responseFields)
  } catch (e) {
    ElMessage.error('报文读取失败')
    isoView.open = false
  } finally {
    isoView.loading = false
  }
}

/** {域号: 值} → 表格行，0 号位是 MTI。 */
function toRows(obj) {
  if (!obj) return []
  return Object.keys(obj).map(k => ({ de: k === '0' ? 'MTI' : `DE${k}`, value: obj[k] }))
}

/** 发起预授权，金额按元填，提交转分。 */
async function submitPreAuth() {
  const yuan = Number(preForm.amountYuan)
  if (!preForm.cardNo || !(yuan > 0)) {
    ElMessage.warning('卡号与金额都要填')
    return
  }
  const vo = await portalApi.preAuth({
    requestId: `PRE-${Date.now()}`,
    cardNo: preForm.cardNo,
    amountMinor: Math.round(yuan * 100),
    currency: preForm.currency,
    merchantName: preForm.merchantName,
    mcc: '5411',
    channel: preForm.channel
  })
  ElMessage.success(`预授权 ${vo.authNo}：${authResultText(vo.result)}（${vo.responseMsg}）`)
  preForm.open = false
  await load()
}

/** 请款：默认请剩余全额，可改。 */
async function capture(row) {
  const remaining = (row.amountMinor - (row.capturedMinor || 0)) / 100
  const { value } = await ElMessageBox.prompt(`可请款金额 ${remaining} ${row.currency}`, '请款', {
    confirmButtonText: '确认请款',
    cancelButtonText: '取消',
    inputValue: String(remaining)
  })
  const vo = await portalApi.capture(row.authNo, Math.round(Number(value) * 100))
  ElMessage.success(`请款成功：${money(vo.amountMinor, vo.currency)}`)
  await load()
}

/** 撤销：释放预授权剩余额度或冲正直接授权。 */
async function voidAuth(row) {
  await ElMessageBox.confirm(`确认撤销 ${row.authNo}？撤销后不可再请款`, '撤销授权', { type: 'warning' })
  const vo = await portalApi.voidAuth(row.authNo)
  ElMessage.success(vo.responseMsg)
  await load()
}

const dsRows = ref([])

async function loadDs() {
  try {
    const res = await fetch('/api/portal/3ds/sessions?limit=50', {
      headers: { Authorization: `Bearer ${localStorage.getItem('chaibank.token') || ''}` }
    })
    const data = await res.json()
    if (data.code === 200) dsRows.value = data.data || []
  } catch (e) {
    // 认证记录是辅助信息，拉失败不打断主表
  }
}

onMounted(async () => {
  await loadOrgs()
  await load()
  await loadDs()
  timer = setInterval(() => { load(true); loadDs() }, 5000)
})

onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>卡授权监控</h2>
        <div class="sub">每 5 秒拉取最新授权；3DS 待验证的单子在这里裁决，预授权可请款或撤销</div>
      </div>
      <div>
        <el-button type="primary" @click="preForm.open = true">发起预授权</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="card" style="margin-bottom: 12px">
      <el-radio-group v-model="orgFilter" size="small">
        <el-radio-button value="">全部发卡行</el-radio-button>
        <el-radio-button value="CHB-CN">境内行</el-radio-button>
        <el-radio-button value="CHB-SG">境外行</el-radio-button>
      </el-radio-group>
      <span class="hint" style="margin-left: 10px">BIN 424242 → 境内行，BIN 535353 → 境外行；境外行 ECOM 强制 3DS</span>
    </div>

    <div class="card">
      <el-table v-loading="loading" :data="visible" size="small">
        <el-table-column prop="authNo" label="授权号" min-width="195" show-overflow-tooltip />
        <el-table-column label="类型" width="95">
          <template #default="{ row }">
            <el-tag size="small" :type="row.authType === 'PRE_AUTH' ? 'warning' : row.authType === 'CAPTURE' ? 'success' : 'info'">
              {{ TYPE_TEXT[row.authType] || '直接授权' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="cardNoMasked" label="卡号" width="145" />
        <el-table-column label="发卡行" width="95">
          <template #default="{ row }">
            <el-tooltip :content="orgName(row.orgNo)" placement="top">
              <el-tag size="small" :type="row.orgNo === 'CHB-SG' ? 'warning' : 'info'">
                {{ row.orgNo === 'CHB-SG' ? '境外行' : row.orgNo === 'CHB-CN' ? '境内行' : '-' }}
              </el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="金额" width="105" align="right">
          <template #default="{ row }"><span class="money">{{ money(row.amountMinor, row.currency) }}</span></template>
        </el-table-column>
        <el-table-column prop="merchantName" label="商户" min-width="100" show-overflow-tooltip />
        <el-table-column prop="channel" label="渠道" width="70" />
        <el-table-column label="结果" width="85">
          <template #default="{ row }">
            <el-tag size="small" :type="authResultType(row.result)">{{ authResultText(row.result) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="responseCode" label="应答码" width="75" />
        <el-table-column label="生命周期" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.lifecycle && row.lifecycle !== 'NONE'" size="small" :type="LIFECYCLE_TYPE[row.lifecycle]">
              {{ LIFECYCLE_TEXT[row.lifecycle] }}
            </el-tag>
            <span v-else class="hint">-</span>
          </template>
        </el-table-column>
        <el-table-column label="已请款" width="100" align="right">
          <template #default="{ row }">
            <span v-if="row.authType === 'PRE_AUTH' && row.capturedMinor" class="money">{{ money(row.capturedMinor, row.currency) }}</span>
            <span v-else class="hint">-</span>
          </template>
        </el-table-column>
        <el-table-column label="时间" width="155">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <template v-if="row.result === 'THREE_DS'">
              <el-button link type="primary" @click="openThreeDs(row)">3DS 认证</el-button>
            </template>
            <template v-else-if="row.result === 'APPROVED'">
              <el-button
                v-if="row.authType === 'PRE_AUTH' && row.lifecycle !== 'VOIDED' && row.lifecycle !== 'CLOSED'"
                link type="primary" @click="capture(row)">请款</el-button>
              <el-button
                v-if="row.authType !== 'CAPTURE' && row.lifecycle !== 'VOIDED' && row.lifecycle !== 'CLOSED'"
                link type="danger" @click="voidAuth(row)">撤销</el-button>
              <el-button v-if="row.channel === 'ECOM'" link @click="openThreeDs(row)">3DS 留痕</el-button>
            </template>
            <el-button link @click="openIso(row)">报文</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card" style="margin-top: 12px">
      <div class="iso-title" style="margin-top: 0">3DS 认证记录</div>
      <el-table :data="dsRows" size="small" max-height="260">
        <el-table-column prop="transId" label="会话号" width="210">
          <template #default="{ row }"><span class="mono">{{ row.transId }}</span></template>
        </el-table-column>
        <el-table-column prop="authNo" label="授权号" width="210">
          <template #default="{ row }"><span class="mono">{{ row.authNo }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'AUTHENTICATED' ? 'success' : row.status === 'FAILED' ? 'danger' : 'warning'">
              {{ row.status === 'AUTHENTICATED' ? '通过' : row.status === 'FAILED' ? '失败' : '待挑战' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="挑战" width="80">
          <template #default="{ row }">{{ row.challengeRequired ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column prop="eci" label="ECI" width="70" />
        <el-table-column prop="cavv" label="CAVV" show-overflow-tooltip>
          <template #default="{ row }"><span class="mono">{{ row.cavv || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="时间" width="155">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
      <div class="hint" style="margin-top: 6px">frictionless 直接回 ECI=05；挑战链路 OTP 错误会落 FAILED 并把授权打成拒绝</div>
    </div>

    <el-dialog v-model="preForm.open" title="发起预授权" width="440px">
      <el-form label-width="90px">
        <el-form-item label="卡号">
          <el-input v-model="preForm.cardNo" placeholder="4242420000000001 境内 / 5353530000000001 境外" />
        </el-form-item>
        <el-form-item label="冻结金额">
          <el-input v-model="preForm.amountYuan" placeholder="按元填，如 1200">
            <template #append>{{ preForm.currency }}</template>
          </el-input>
        </el-form-item>
        <el-form-item label="商户">
          <el-input v-model="preForm.merchantName" />
        </el-form-item>
        <el-form-item label="渠道">
          <el-radio-group v-model="preForm.channel">
            <el-radio-button value="ECOM">ECOM</el-radio-button>
            <el-radio-button value="POS">POS</el-radio-button>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <div class="hint">预授权只冻结额度，实际扣款在请款时发生；撤销释放剩余冻结额</div>
      <template #footer>
        <el-button @click="preForm.open = false">取消</el-button>
        <el-button type="primary" @click="submitPreAuth">提交</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="threeDs.open" title="3DS 2.2 认证" width="560px">
      <div v-loading="threeDs.loading">
        <div class="iso-head">
          <span class="hint">授权号</span>
          <span class="mono">{{ threeDs.row?.authNo }}</span>
          <el-tag size="small" type="info">2.2.0</el-tag>
          <el-tag size="small" type="warning">Browser</el-tag>
        </div>
        <el-descriptions v-if="threeDs.session" :column="2" size="small" border>
          <el-descriptions-item label="会话号"><span class="mono">{{ threeDs.session.transId }}</span></el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="threeDs.session.status === 'AUTHENTICATED' ? 'success' : threeDs.session.status === 'FAILED' ? 'danger' : 'warning'">
              {{ threeDs.session.status === 'AUTHENTICATED' ? '认证通过' : threeDs.session.status === 'FAILED' ? '认证失败' : '待挑战' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="是否挑战">{{ threeDs.session.challengeRequired ? '是（大额）' : '否（免挑战）' }}</el-descriptions-item>
          <el-descriptions-item label="ECI">{{ threeDs.session.eci || '-' }}</el-descriptions-item>
          <el-descriptions-item label="CAVV" :span="2"><span class="mono">{{ threeDs.session.cavv || '-' }}</span></el-descriptions-item>
        </el-descriptions>
        <div v-if="threeDs.session?.status === 'CHALLENGED'" class="challenge-box">
          <div class="iso-title">发卡行短信验证码</div>
          <el-input v-model="threeDs.otp" placeholder="演示短信码 123456" maxlength="6" style="width: 220px" />
          <el-button type="primary" style="margin-left: 12px" @click="submitOtp">提交验证</el-button>
        </div>
        <div v-else-if="threeDs.session" class="hint">
          免挑战链路已直接回填 ECI/CAVV，商户侧凭此完成授权；无需用户输入。
        </div>
      </div>
      <template #footer>
        <el-button @click="threeDs.open = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="isoView.open" title="ISO 8583 授权报文" width="760px">
      <div v-loading="isoView.loading">
        <div class="iso-head">
          <span class="hint">授权号</span>
          <span class="mono">{{ isoView.authNo }}</span>
          <el-tag size="small" type="info">请求 {{ isoView.mti || '0100' }}</el-tag>
          <el-tag size="small" type="success">响应 {{ isoRespMti }}</el-tag>
        </div>
        <el-row :gutter="16">
          <el-col :span="12">
            <div class="iso-title">请求域</div>
            <el-table :data="isoView.reqFields" size="small" max-height="300">
              <el-table-column prop="de" label="域" width="70" />
              <el-table-column prop="value" label="值" show-overflow-tooltip />
            </el-table>
          </el-col>
          <el-col :span="12">
            <div class="iso-title">响应域</div>
            <el-table :data="isoView.respFields" size="small" max-height="300">
              <el-table-column prop="de" label="域" width="70" />
              <el-table-column prop="value" label="值" show-overflow-tooltip />
            </el-table>
          </el-col>
        </el-row>
        <div class="iso-title">报文原文（十六进制）</div>
        <div class="iso-body">{{ isoView.request }}</div>
        <div class="iso-body">{{ isoView.response }}</div>
      </div>
      <template #footer>
        <el-button @click="isoView.open = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<style scoped>
.iso-head {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-bottom: 12px;
}
.iso-title {
  margin: 12px 0 6px;
  font-weight: 600;
  color: #0b4f8a;
}
.iso-body {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.5;
  word-break: break-all;
  background: #f2f7fb;
  border: 1px solid #dbe7f3;
  border-radius: 4px;
  padding: 8px 10px;
  margin-bottom: 8px;
}
.mono {
  font-family: Consolas, 'Courier New', monospace;
}
.challenge-box {
  margin-top: 14px;
  padding: 12px 14px;
  background: #f2f7fb;
  border: 1px solid #dbe7f3;
  border-radius: 4px;
}
</style>
