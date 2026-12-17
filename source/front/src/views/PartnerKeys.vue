<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { time } from '@/lib/format'

const rows = ref([])
const logs = ref([])
const logPartner = ref('')
const loading = ref(false)
const bankKey = ref(null)
const trust = ref(null)
const anchors = ref([])
const certs = ref([])

const anchorForm = reactive({ open: false, anchorName: '', anchorType: 'ROOT', certPem: '' })
const certForm = reactive({ open: false, partnerCode: 'CHAIPAY', keyId: 'K1', certPem: '' })

const form = reactive({
  open: false,
  partnerCode: 'CHAIPAY',
  partnerName: 'ChaiPay 跨境收单平台',
  keyId: 'K2',
  publicKey: '',
  effectiveFrom: '',
  expiresAt: '',
  allowedIps: '',
  qps: null,
  requireSignature: true
})

function token() {
  return localStorage.getItem('chaibank.token') || ''
}

function headers(json) {
  const h = { Authorization: `Bearer ${token()}` }
  if (json) h['Content-Type'] = 'application/json'
  return h
}

async function load() {
  loading.value = true
  try {
    const res = await fetch('/api/portal/partner-keys', { headers: headers() })
    const data = await res.json()
    if (data.code === 200) rows.value = data.data || []
  } finally {
    loading.value = false
  }
}

async function loadLogs() {
  const query = logPartner.value ? `?partnerCode=${encodeURIComponent(logPartner.value)}&limit=50` : '?limit=50'
  const res = await fetch(`/api/portal/api-call-logs${query}`, { headers: headers() })
  const data = await res.json()
  if (data.code === 200) logs.value = data.data || []
}

/** 登记或轮换：按 合作方 + 密钥标识 定位，同一 kid 重复提交就是换公钥。 */
async function submit() {
  if (!form.partnerCode || !form.publicKey) {
    ElMessage.warning('合作方编码与公钥都要填')
    return
  }
  const res = await fetch('/api/portal/partner-keys', {
    method: 'POST',
    headers: headers(true),
    body: JSON.stringify({
      partnerCode: form.partnerCode.trim(),
      partnerName: form.partnerName,
      keyId: form.keyId,
      keyAlg: 'SHA256withECDSA',
      publicKey: form.publicKey.trim(),
      effectiveFrom: form.effectiveFrom || null,
      expiresAt: form.expiresAt || null,
      allowedIps: form.allowedIps.trim() || null,
      qps: form.qps || null,
      requireSignature: form.requireSignature
    })
  })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '登记失败')
    return
  }
  ElMessage.success(`已登记 ${data.data.partnerCode}/${data.data.keyId}，指纹 ${data.data.fingerprint}`)
  form.open = false
  form.publicKey = ''
  await load()
}

/** 轮换：把当前这把的公钥复制进新 kid 的弹框，对方切完再停旧钥。 */
function rotate(row) {
  form.partnerCode = row.partnerCode
  form.partnerName = row.partnerName
  form.keyId = nextKeyId(row.partnerCode)
  form.publicKey = ''
  form.effectiveFrom = ''
  form.expiresAt = ''
  form.allowedIps = row.allowedIps || ''
  form.qps = row.qps
  form.requireSignature = row.requireSignature !== false
  form.open = true
}

function nextKeyId(partnerCode) {
  const used = rows.value.filter((r) => r.partnerCode === partnerCode).map((r) => r.keyId)
  let n = 1
  while (used.includes(`K${n}`)) n++
  return `K${n}`
}

async function disable(row) {
  await ElMessageBox.confirm(`停用 ${row.partnerCode}/${row.keyId} 后，用这把钥签的报文一律 401`, '停用公钥', { type: 'warning' })
  const res = await fetch(`/api/portal/partner-keys/${row.partnerCode}/${row.keyId}/disable`, {
    method: 'POST',
    headers: headers()
  })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '停用失败')
    return
  }
  ElMessage.success('已停用')
  await load()
}

onMounted(load)
onMounted(loadLogs)
onMounted(loadPki)

/** 证书链：信任锚、合作方证书、当前口径。 */
async function loadPki() {
  const [t, a, c] = await Promise.all([
    fetch('/api/portal/pki/trust', { headers: headers() }),
    fetch('/api/portal/pki/anchors', { headers: headers() }),
    fetch('/api/portal/pki/certs', { headers: headers() })
  ])
  const tj = await t.json()
  const aj = await a.json()
  const cj = await c.json()
  if (tj.code === 200) trust.value = tj.data
  if (aj.code === 200) anchors.value = aj.data || []
  if (cj.code === 200) certs.value = cj.data || []
}

async function pullAnchors() {
  const res = await fetch('/api/portal/pki/anchors/pull', { method: 'POST', headers: headers() })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '拉取失败')
    return
  }
  ElMessage.success(`已从 CA 拉取 ${data.data.length} 个信任锚`)
  await loadPki()
}

async function addAnchor() {
  if (!anchorForm.certPem) {
    ElMessage.warning('请粘贴 CA 证书 PEM')
    return
  }
  const res = await fetch('/api/portal/pki/anchors', {
    method: 'POST',
    headers: headers(true),
    body: JSON.stringify({
      anchorName: anchorForm.anchorName,
      anchorType: anchorForm.anchorType,
      certPem: anchorForm.certPem
    })
  })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '登记失败')
    return
  }
  ElMessage.success(`已登记信任锚 ${data.data.subjectCn}`)
  anchorForm.open = false
  anchorForm.certPem = ''
  await loadPki()
}

async function disableAnchor(row) {
  await ElMessageBox.confirm(`停用信任锚 ${row.subjectCn} 后，它签出的证书链一律验不过`, '停用信任锚', { type: 'warning' })
  const res = await fetch(`/api/portal/pki/anchors/${row.id}/disable`, { method: 'POST', headers: headers() })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '停用失败')
    return
  }
  ElMessage.success('已停用')
  await loadPki()
}

async function addCert() {
  if (!certForm.partnerCode || !certForm.certPem) {
    ElMessage.warning('合作方编码与证书都要填')
    return
  }
  const res = await fetch('/api/portal/pki/certs', {
    method: 'POST',
    headers: headers(true),
    body: JSON.stringify({
      partnerCode: certForm.partnerCode.trim(),
      keyId: certForm.keyId,
      certPem: certForm.certPem
    })
  })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '登记失败')
    return
  }
  ElMessage.success(`已登记证书 ${data.data.serialHex}`)
  certForm.open = false
  certForm.certPem = ''
  await loadPki()
}

async function disableCert(row) {
  await ElMessageBox.confirm(`停用 ${row.partnerCode} 的证书 ${row.serialHex} 后，它签的报文一律 401`, '停用证书', { type: 'warning' })
  const res = await fetch(`/api/portal/pki/certs/${row.id}/disable`, {
    method: 'POST',
    headers: headers(true),
    body: JSON.stringify({ reason: '网银手工停用' })
  })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '停用失败')
    return
  }
  ElMessage.success('已停用')
  await loadPki()
}

onMounted(loadPki)

/** 本行对外公布的响应签名公钥，收单方钉在配置里用来验银行的回复。 */
async function loadBankKey() {
  const res = await fetch('/api/bank/signing-key', { headers: headers() })
  const data = await res.json()
  if (data.code === 200) bankKey.value = data.data
}

async function copyKey() {
  await navigator.clipboard.writeText(bankKey.value.publicKey)
  ElMessage.success('公钥已复制')
}

onMounted(loadBankKey)

function validity(row) {
  const from = row.validFrom || row.effectiveFrom
  const to = row.validTo || row.expiresAt
  return `${from ? time(from) : '即时'} ~ ${to ? time(to) : '长期'}`
}

function resultTag(result) {
  return result === 'PASS' ? 'success' : result === 'UNSIGNED' ? 'warning' : 'danger'
}
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>接口密钥</h2>
        <div class="sub">合作方公钥登记、轮换与调用审计；改钥入口在网银面，机机面 /api/bank/** 只验签</div>
      </div>
      <div>
        <el-button type="primary" @click="rotate({ partnerCode: 'CHAIPAY', partnerName: 'ChaiPay 跨境收单平台' })">登记 / 轮换</el-button>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div v-if="bankKey" class="card" style="margin-bottom: 12px">
      <div class="title">本行响应签名公钥</div>
      <div class="rule">
        <div>密钥标识：<span class="mono">{{ bankKey.keyId }}</span>　算法：<span class="mono">{{ bankKey.alg }}</span>　指纹：<span class="mono">{{ bankKey.fingerprint }}</span></div>
        <div class="keyline">
          <span class="mono wrap">{{ bankKey.publicKey }}</span>
          <el-button link type="primary" @click="copyKey">复制</el-button>
        </div>
        <div>收单方把这把公钥钉在本地配置，逐笔校验银行回复；对不上就整笔失败，不拿被改过的应答码入账</div>
      </div>
    </div>

    <div class="card" style="margin-bottom: 12px">
      <el-table v-loading="loading" :data="rows" size="small">
        <el-table-column prop="partnerCode" label="合作方" width="110" />
        <el-table-column prop="keyId" label="密钥标识" width="90">
          <template #default="{ row }"><span class="mono">{{ row.keyId }}</span></template>
        </el-table-column>
        <el-table-column prop="partnerName" label="名称" min-width="170" />
        <el-table-column prop="fingerprint" label="公钥指纹" width="270">
          <template #default="{ row }"><span class="mono">{{ row.fingerprint }}</span></template>
        </el-table-column>
        <el-table-column label="白名单" width="130">
          <template #default="{ row }">
            <span v-if="row.allowedIps" class="mono">{{ row.allowedIps }}</span>
            <span v-else class="hint">不限</span>
          </template>
        </el-table-column>
        <el-table-column label="配额" width="80">
          <template #default="{ row }">{{ row.qps ? `${row.qps} 次/秒` : '默认' }}</template>
        </el-table-column>
        <el-table-column label="有效期" width="250">
          <template #default="{ row }">{{ validity(row) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最近使用" width="150">
          <template #default="{ row }">{{ row.lastUsedAt ? time(row.lastUsedAt) : '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <template v-if="row.status === 'ACTIVE'">
              <el-button link type="primary" @click="rotate(row)">轮换</el-button>
              <el-button link type="danger" @click="disable(row)">停用</el-button>
            </template>
            <span v-else class="hint">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card" style="margin-bottom: 12px">
      <div class="head-row">
        <div class="title">证书链接入</div>
        <div class="tools">
          <span v-if="trust" class="hint">
            CA：<span class="mono">{{ trust.caBaseUrl }}</span>　公司域 <span class="mono">{{ trust.companyUscc }}</span>　
            强制证书 {{ trust.requireCert ? '是' : '否' }}　在线复核 {{ trust.verifyOnline ? '是' : '否' }}　
            锚 {{ trust.anchorCount }} 个
          </span>
          <el-button size="small" @click="pullAnchors">从 CA 拉取信任锚</el-button>
          <el-button size="small" type="primary" @click="anchorForm.open = true">登记信任锚</el-button>
        </div>
      </div>
      <el-table :data="anchors" size="small" max-height="220">
        <el-table-column prop="anchorName" label="名称" width="140" />
        <el-table-column prop="anchorType" label="类型" width="90" />
        <el-table-column prop="subjectCn" label="主体" min-width="200" show-overflow-tooltip />
        <el-table-column prop="serialHex" label="序列号" width="150">
          <template #default="{ row }"><span class="mono">{{ row.serialHex }}</span></template>
        </el-table-column>
        <el-table-column label="有效期" width="230">
          <template #default="{ row }">{{ validity(row) }}</template>
        </el-table-column>
        <el-table-column prop="source" label="来源" width="90" />
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'ACTIVE'" link type="danger" @click="disableAnchor(row)">停用</el-button>
            <span v-else class="hint">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card" style="margin-bottom: 12px">
      <div class="head-row">
        <div class="title">合作方证书</div>
        <div class="tools">
          <el-button size="small" type="primary" @click="certForm.open = true">登记证书</el-button>
        </div>
      </div>
      <el-table :data="certs" size="small" max-height="220">
        <el-table-column prop="partnerCode" label="合作方" width="110" />
        <el-table-column prop="keyId" label="密钥标识" width="90" />
        <el-table-column prop="serialHex" label="序列号" width="150">
          <template #default="{ row }"><span class="mono">{{ row.serialHex }}</span></template>
        </el-table-column>
        <el-table-column prop="subjectCn" label="主体" min-width="180" show-overflow-tooltip />
        <el-table-column prop="issuerCn" label="签发者" min-width="160" show-overflow-tooltip />
        <el-table-column label="有效期" width="230">
          <template #default="{ row }">{{ validity(row) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'ACTIVE'" link type="danger" @click="disableCert(row)">停用</el-button>
            <span v-else class="hint">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card" style="margin-bottom: 12px">
      <div class="head-row">
        <div class="title">最近调用审计</div>
        <div class="tools">
          <el-input v-model="logPartner" size="small" placeholder="合作方编码" style="width: 150px" clearable />
          <el-button size="small" @click="loadLogs">查询</el-button>
        </div>
      </div>
      <el-table :data="logs" size="small" max-height="300">
        <el-table-column label="时间" width="150">
          <template #default="{ row }">{{ time(row.occurredAt) }}</template>
        </el-table-column>
        <el-table-column prop="partnerCode" label="合作方" width="100">
          <template #default="{ row }">{{ row.partnerCode || '-' }}</template>
        </el-table-column>
        <el-table-column prop="keyId" label="密钥" width="80">
          <template #default="{ row }">{{ row.keyId || '-' }}</template>
        </el-table-column>
        <el-table-column label="证书" width="120">
          <template #default="{ row }"><span class="mono">{{ row.certSerial || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="请求" min-width="260">
          <template #default="{ row }"><span class="mono">{{ row.method }} {{ row.path }}</span></template>
        </el-table-column>
        <el-table-column prop="ip" label="来源 IP" width="120" />
        <el-table-column label="结果" width="130">
          <template #default="{ row }">
            <el-tag size="small" :type="resultTag(row.result)">{{ row.result }}</el-tag>
            <span class="mono code">{{ row.statusCode }}</span>
          </template>
        </el-table-column>
        <el-table-column label="原因" min-width="180">
          <template #default="{ row }">{{ row.reason || '-' }}</template>
        </el-table-column>
        <el-table-column label="耗时" width="80">
          <template #default="{ row }">{{ row.tookMs }} ms</template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="title">验签规则</div>
      <div class="rule">
        <div>1. 待签串：<span class="mono">method + "\n" + path(含 query) + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(body)</span></div>
        <div>2. 签名：<span class="mono">Base64(ECDSA-SHA256(待签串, 合作方私钥))</span>，放 <span class="mono">X-Signature</span></div>
        <div>3. 必需头：<span class="mono">X-Partner-Id</span>、<span class="mono">X-Key-Id</span>、<span class="mono">X-Timestamp</span>（秒）、<span class="mono">X-Nonce</span>（一次性）、<span class="mono">X-Signature</span></div>
        <div>4. 防线：合作方与密钥标识已登记且启用、有效期覆盖当前时刻、来源 IP 命中白名单、时间戳 5 分钟内、nonce 不重复、签名正确；任一不满足返回 401</div>
        <div>5. 配额：按合作方计，超过密钥上配的 qps（未配取全局默认）返回 429</div>
        <div>6. 轮换：同一合作方允许多把启用钥并行，先登新 kid、双方切完再停旧 kid，中间不出现验签空窗</div>
        <div>7. 证书模式：请求带 <span class="mono">X-Client-Cert</span>（单行 PEM），银行先用信任锚验证书链、核对序列号在册，再用证书公钥验签；未带证书仍走公钥模式，除非开了强制证书</div>
        <div>8. 演示环境不做 CA，公钥直接登记在这里；生产换 CA 证书时把签发者与序列号一起入库即可</div>
        <div>9. 反向：银行用私钥对响应体签名，放 <span class="mono">X-Bank-Signature</span>，并带 <span class="mono">X-Bank-Key-Id</span> / <span class="mono">X-Bank-Timestamp</span>；收单方按本行公布公钥验</div>
      </div>
    </div>

    <el-dialog v-model="anchorForm.open" title="登记信任锚" width="680px" class="form-dialog">
      <el-form label-width="100px">
        <el-form-item label="名称">
          <el-input v-model="anchorForm.anchorName" placeholder="如 省级 CA 认证中心根证书" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="anchorForm.anchorType" style="width: 180px">
            <el-option label="根 CA" value="ROOT" />
            <el-option label="二级 CA" value="SUB_CA" />
          </el-select>
        </el-form-item>
        <el-form-item label="证书 PEM" required>
          <el-input v-model="anchorForm.certPem" type="textarea" :rows="8" placeholder="-----BEGIN CERTIFICATE----- 开始整段粘贴" />
        </el-form-item>
      </el-form>
      <div class="hint">锚决定「认谁的证书」：只登记 CA 根或二级 CA，别把合作方叶子证书当锚</div>
      <template #footer>
        <el-button @click="anchorForm.open = false">取消</el-button>
        <el-button type="primary" @click="addAnchor">提交</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="certForm.open" title="登记合作方证书" width="680px" class="form-dialog">
      <el-form label-width="100px">
        <el-form-item label="合作方编码" required>
          <el-input v-model="certForm.partnerCode" placeholder="如 CHAIPAY" />
        </el-form-item>
        <el-form-item label="密钥标识" required>
          <el-input v-model="certForm.keyId" placeholder="与 X-Key-Id 一致" style="width: 180px" />
        </el-form-item>
        <el-form-item label="证书 PEM" required>
          <el-input v-model="certForm.certPem" type="textarea" :rows="8" placeholder="CA 签发的客户端证书，整段粘贴" />
        </el-form-item>
      </el-form>
      <div class="hint">序列号自此绑定该合作方；CA 只证明「是我签的」，「是谁的」靠这张台账</div>
      <template #footer>
        <el-button @click="certForm.open = false">取消</el-button>
        <el-button type="primary" @click="addCert">提交</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="form.open" title="登记 / 轮换公钥" width="640px" class="form-dialog">
      <el-form label-width="100px">
        <el-form-item label="合作方编码" required>
          <el-input v-model="form.partnerCode" placeholder="如 CHAIPAY" />
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="form.partnerName" />
        </el-form-item>
        <el-form-item label="密钥标识" required>
          <el-input v-model="form.keyId" placeholder="K1 / K2，轮换时用新标识" style="width: 180px" />
          <span class="hint inline">同一合作方多把钥并行时，报文头 X-Key-Id 指定用哪把</span>
        </el-form-item>
        <el-form-item label="公钥" required>
          <el-input v-model="form.publicKey" type="textarea" :rows="5" placeholder="X.509 DER 的 Base64，以 MFkw 开头（P-256 公钥）" />
        </el-form-item>
        <el-form-item label="IP 白名单">
          <el-input v-model="form.allowedIps" placeholder="逗号分隔，支持 CIDR，如 10.0.0.0/8,192.168.88.20；留空不限" />
        </el-form-item>
        <el-form-item label="配额">
          <el-input v-model.number="form.qps" placeholder="次/秒，留空取全局默认" style="width: 180px" />
        </el-form-item>
        <el-form-item label="生效时间">
          <el-date-picker v-model="form.effectiveFrom" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" placeholder="留空立即生效" style="width: 220px" />
        </el-form-item>
        <el-form-item label="失效时间">
          <el-date-picker v-model="form.expiresAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" placeholder="留空长期有效" style="width: 220px" />
        </el-form-item>
        <el-form-item label="强制签名">
          <el-switch v-model="form.requireSignature" />
        </el-form-item>
      </el-form>
      <div class="hint">指纹由公钥现算，便于双方核对；同一 合作方 + 密钥标识 重复提交即覆盖公钥</div>
      <template #footer>
        <el-button @click="form.open = false">取消</el-button>
        <el-button type="primary" @click="submit">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.title {
  font-weight: 600;
  color: #0b4f8a;
  margin-bottom: 8px;
}
.head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.head-row .title {
  margin-bottom: 0;
}
.tools {
  display: flex;
  gap: 8px;
}
.rule {
  font-size: 13px;
  line-height: 2;
  color: #33414f;
}
.mono {
  font-family: Consolas, 'Courier New', monospace;
  background: #f2f7fb;
  padding: 1px 4px;
  border-radius: 3px;
}
.code {
  margin-left: 6px;
}
.keyline {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 4px 0;
}
.wrap {
  word-break: break-all;
  line-height: 1.7;
}
.hint.inline {
  margin-left: 10px;
  white-space: nowrap;
}
</style>
