<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { time } from '@/lib/format'

const rows = ref([])
const loading = ref(false)
const bankKey = ref(null)

const form = reactive({ open: false, partnerCode: 'CHAIPAY', partnerName: 'ChaiPay 跨境收单平台', publicKey: '' })

function token() {
  return localStorage.getItem('chaibank.token') || ''
}

async function load() {
  loading.value = true
  try {
    const res = await fetch('/api/bank/partner-keys', { headers: { Authorization: `Bearer ${token()}` } })
    const data = await res.json()
    if (data.code === 200) rows.value = data.data || []
  } finally {
    loading.value = false
  }
}

/** 登记或轮换：同一合作方再次提交即换公钥。 */
async function submit() {
  if (!form.partnerCode || !form.publicKey) {
    ElMessage.warning('合作方编码与公钥都要填')
    return
  }
  const res = await fetch('/api/bank/partner-keys', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token()}` },
    body: JSON.stringify({
      partnerCode: form.partnerCode,
      partnerName: form.partnerName,
      keyAlg: 'SHA256withECDSA',
      publicKey: form.publicKey.trim()
    })
  })
  const data = await res.json()
  if (data.code !== 200) {
    ElMessage.error(data.message || '登记失败')
    return
  }
  ElMessage.success(`已登记 ${data.data.partnerCode}，指纹 ${data.data.fingerprint}`)
  form.open = false
  form.publicKey = ''
  await load()
}

async function disable(row) {
  await ElMessageBox.confirm(`停用 ${row.partnerCode} 的公钥后，它的机机报文一律 401`, '停用公钥', { type: 'warning' })
  const res = await fetch(`/api/bank/partner-keys/${row.partnerCode}/disable`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token()}` }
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

/** 本行对外公布的响应签名公钥，收单方钉在配置里用来验银行的回复。 */
async function loadBankKey() {
  const res = await fetch('/api/bank/signing-key', { headers: { Authorization: `Bearer ${token()}` } })
  const data = await res.json()
  if (data.code === 200) bankKey.value = data.data
}

async function copyKey() {
  await navigator.clipboard.writeText(bankKey.value.publicKey)
  ElMessage.success('公钥已复制')
}

onMounted(loadBankKey)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>接口密钥</h2>
        <div class="sub">合作方公钥登记与停用；机机报文按这里的公钥验签，网银页面走登录令牌不受影响</div>
      </div>
      <div>
        <el-button type="primary" @click="form.open = true">登记 / 轮换</el-button>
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
        <el-table-column prop="partnerCode" label="合作方" width="130" />
        <el-table-column prop="partnerName" label="名称" width="200" />
        <el-table-column prop="keyAlg" label="算法" width="170" />
        <el-table-column prop="fingerprint" label="公钥指纹" width="290">
          <template #default="{ row }"><span class="mono">{{ row.fingerprint }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'info'">
              {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="登记时间" width="160">
          <template #default="{ row }">{{ time(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button v-if="row.status === 'ACTIVE'" link type="danger" @click="disable(row)">停用</el-button>
            <span v-else class="hint">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card">
      <div class="title">验签规则</div>
      <div class="rule">
        <div>1. 待签串：<span class="mono">method + "\n" + path(含 query) + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(body)</span></div>
        <div>2. 签名：<span class="mono">Base64(ECDSA-SHA256(待签串, 合作方私钥))</span>，放 <span class="mono">X-Signature</span></div>
        <div>3. 必需头：<span class="mono">X-Partner-Id</span>、<span class="mono">X-Timestamp</span>（秒）、<span class="mono">X-Nonce</span>（一次性）、<span class="mono">X-Signature</span></div>
        <div>4. 防线：时间戳 5 分钟内、nonce 不重复、公钥状态必须启用；任一不满足返回 401</div>
        <div>5. 演示环境不做 CA，公钥直接登记在这里；生产换 CA 证书时把签发者与序列号一起入库即可</div>
        <div>6. 反向：银行用私钥对响应体签名，放 <span class="mono">X-Bank-Signature</span>，并带 <span class="mono">X-Bank-Key-Id</span> / <span class="mono">X-Bank-Timestamp</span>；收单方按本行公布公钥验</div>
      </div>
    </div>

    <el-dialog v-model="form.open" title="登记 / 轮换公钥" width="620px">
      <el-form label-width="90px">
        <el-form-item label="合作方编码">
          <el-input v-model="form.partnerCode" placeholder="如 CHAIPAY" />
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="form.partnerName" />
        </el-form-item>
        <el-form-item label="公钥">
          <el-input v-model="form.publicKey" type="textarea" :rows="5" placeholder="X.509 DER 的 Base64，以 MFkw 开头（P-256 公钥）" />
        </el-form-item>
      </el-form>
      <div class="hint">同一编码重复提交就是换钥；指纹由公钥现算，便于双方核对</div>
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
</style>