<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText } from '@/lib/dict'
import { money } from '@/lib/format'

const dicts = useDicts()

const rows = ref([])
const summary = ref({})
const loading = ref(false)
const filter = reactive({ keyword: '', type: '', status: '' })
const drawer = ref(false)
const detail = ref(null)

/* ---------- 建档与维护弹框 ---------- */

const editing = ref('')
const formVisible = ref(false)
const saving = ref(false)

const form = reactive(blank())

const dialogTitle = computed(() => (editing.value ? `维护客户 ${editing.value}` : '新建客户'))

function blank() {
  return {
    customerName: '',
    shortName: '',
    customerType: 'ENTERPRISE',
    certType: 'USCC',
    certNo: '',
    country: 'CN',
    industry: '',
    legalPerson: '',
    contactName: '',
    contactPhone: '',
    address: '',
    riskLevel: 'LOW',
    kycStatus: 'PENDING',
    kycExpireDate: '',
    remark: ''
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.customers({
      keyword: filter.keyword || undefined,
      type: filter.type || undefined,
      status: filter.status || undefined
    })
    summary.value = await portalApi.customerSummary()
  } finally {
    loading.value = false
  }
}

function statusTag(code) {
  if (code === 'ACTIVE') return 'success'
  if (code === 'FROZEN') return 'warning'
  return 'info'
}

function kycTag(code) {
  if (code === 'PASSED') return 'success'
  if (code === 'PENDING') return 'warning'
  return 'danger'
}

function riskTag(code) {
  if (code === 'LOW') return 'success'
  if (code === 'MEDIUM') return 'warning'
  return 'danger'
}

/** 新建：清空表单再开弹框，证件号在新建时可填。 */
function startCreate() {
  editing.value = ''
  Object.assign(form, blank())
  formVisible.value = true
}

/** 维护：把行数据回填进弹框，证件号置灰不可改。 */
function startEdit(row) {
  editing.value = row.customerNo
  Object.assign(form, {
    customerName: row.customerName,
    shortName: row.shortName || '',
    customerType: row.customerType,
    certType: row.certType,
    certNo: row.certNo,
    country: row.country,
    industry: row.industry || '',
    legalPerson: row.legalPerson || '',
    contactName: row.contactName || '',
    contactPhone: row.contactPhone || '',
    address: row.address || '',
    riskLevel: row.riskLevel,
    kycStatus: row.kycStatus,
    kycExpireDate: row.kycExpireDate || '',
    remark: row.remark || ''
  })
  formVisible.value = true
}

async function submit() {
  const f = form
  if (!f.customerName.trim()) {
    ElMessage.warning('填客户名称')
    return
  }
  if (!f.certNo.trim()) {
    ElMessage.warning('填证件号码')
    return
  }
  const body = {
    customerName: f.customerName,
    shortName: f.shortName,
    customerType: f.customerType,
    certType: f.certType,
    certNo: f.certNo,
    country: f.country,
    industry: f.industry,
    legalPerson: f.legalPerson,
    contactName: f.contactName,
    contactPhone: f.contactPhone,
    address: f.address,
    riskLevel: f.riskLevel,
    kycStatus: f.kycStatus,
    kycExpireDate: f.kycExpireDate || undefined,
    operator: localStorage.getItem('chaibank.maker') || 'chen',
    remark: f.remark
  }
  saving.value = true
  try {
    if (editing.value) {
      await portalApi.customerUpdate(editing.value, body)
      ElMessage.success('客户资料已更新')
    } else {
      await portalApi.customerCreate(body)
      ElMessage.success('客户已建档')
    }
    closeForm()
    await load()
  } finally {
    saving.value = false
  }
}

function closeForm() {
  formVisible.value = false
  editing.value = ''
  Object.assign(form, blank())
}

async function openDetail(row) {
  detail.value = await portalApi.customerDetail(row.customerNo)
  drawer.value = true
}

async function changeStatus(row, status) {
  await ElMessageBox.confirm(
    `把 ${row.customerName} 置为「${dictText(dicts, 'CustomerStatus', status)}」？`,
    '确认变更',
    { type: 'warning' }
  )
  await portalApi.customerStatus(row.customerNo, status)
  ElMessage.success('状态已变更')
  await load()
}

onMounted(load)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h2>客户管理</h2>
        <div class="sub">一户一档，证件号唯一；账户、授信、定期都挂客户号</div>
      </div>
      <div class="row">
        <el-button @click="load()">刷新</el-button>
        <el-button type="primary" @click="startCreate">新建客户</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">存量客户</div>
        <div class="stat-value">{{ summary.total || 0 }}<small>户</small></div>
        <div class="stat-foot">对公 {{ summary.enterprise || 0 }}・对私 {{ summary.individual || 0 }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">KYC 待补</div>
        <div class="stat-value">{{ summary.kycPending || 0 }}<small>户</small></div>
        <div class="stat-foot">资料未齐，业务受限</div>
      </div>
      <div class="stat">
        <div class="stat-label">尽调临期</div>
        <div class="stat-value">{{ summary.kycExpiring || 0 }}<small>户</small></div>
        <div class="stat-foot">{{ summary.kycWarnDays || 60 }} 天内到期</div>
      </div>
      <div class="stat">
        <div class="stat-label">高风险客户</div>
        <div class="stat-value">{{ summary.highRisk || 0 }}<small>户</small></div>
        <div class="stat-foot">需强化尽调</div>
      </div>
    </div>

    <div class="card">
      <div class="row" style="margin-bottom: 12px">
        <el-input v-model="filter.keyword" placeholder="名称 / 客户号 / 证件号" clearable
                  style="width: 260px" @change="load()" />
        <el-select v-model="filter.type" placeholder="全部类型" clearable style="width: 140px" @change="load()">
          <el-option label="对公" value="ENTERPRISE" />
          <el-option label="对私" value="INDIVIDUAL" />
        </el-select>
        <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 140px" @change="load()">
          <el-option label="正常" value="ACTIVE" />
          <el-option label="冻结" value="FROZEN" />
          <el-option label="销户" value="CLOSED" />
        </el-select>
      </div>

      <el-table v-loading="loading" :data="rows" size="small">
        <el-table-column prop="customerNo" label="客户号" width="185" />
        <el-table-column label="客户名称" min-width="230" show-overflow-tooltip>
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">{{ row.customerName }}</el-button>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="80">
          <template #default="{ row }">{{ dictText(dicts, 'CustomerType', row.customerType) }}</template>
        </el-table-column>
        <el-table-column prop="certNo" label="证件号" width="200" show-overflow-tooltip />
        <el-table-column label="行业" width="150" show-overflow-tooltip>
          <template #default="{ row }"><span :class="row.industry ? '' : 'hint'">{{ row.industry || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="法人" width="100">
          <template #default="{ row }"><span :class="row.legalPerson ? '' : 'hint'">{{ row.legalPerson || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="风险" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="riskTag(row.riskLevel)">{{ dictText(dicts, 'RiskLevel', row.riskLevel) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="KYC" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="kycTag(row.kycStatus)">{{ dictText(dicts, 'KycStatus', row.kycStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="kycExpireDate" label="尽调到期" width="110" />
        <el-table-column label="法人主体" width="90">
          <template #default="{ row }">{{ row.orgNo }}</template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTag(row.status)">{{ dictText(dicts, 'CustomerStatus', row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">一户视图</el-button>
            <el-button link size="small" @click="startEdit(row)">维护</el-button>
            <el-button v-if="row.status === 'ACTIVE'" link size="small" @click="changeStatus(row, 'FROZEN')">冻结</el-button>
            <el-button v-else-if="row.status === 'FROZEN'" link type="primary" size="small" @click="changeStatus(row, 'ACTIVE')">恢复</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="formVisible" :title="dialogTitle" width="780px" :close-on-click-modal="false"
               class="form-dialog">
      <el-form label-width="96px" label-position="right" size="default">
        <div class="row" style="flex-wrap: wrap; gap: 0 16px">
          <el-form-item label="客户名称" style="width: 350px">
            <el-input v-model="form.customerName" placeholder="企业全称或姓名" />
          </el-form-item>
          <el-form-item label="简称" style="width: 250px">
            <el-input v-model="form.shortName" placeholder="选填" />
          </el-form-item>
          <el-form-item label="客户类型" style="width: 190px">
            <el-select v-model="form.customerType" style="width: 100%">
              <el-option v-for="o in [{ code: 'ENTERPRISE', label: '对公' }, { code: 'INDIVIDUAL', label: '对私' }]"
                         :key="o.code" :label="o.label" :value="o.code" />
            </el-select>
          </el-form-item>
        </div>
        <div class="row" style="flex-wrap: wrap; gap: 0 16px">
          <el-form-item label="证件类型" style="width: 250px">
            <el-select v-model="form.certType" style="width: 100%" :disabled="!!editing">
              <el-option v-for="o in [{ code: 'USCC', label: '统一社会信用代码' }, { code: 'ID_CARD', label: '身份证' }, { code: 'PASSPORT', label: '护照' }]"
                         :key="o.code" :label="o.label" :value="o.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="证件号码" style="width: 330px">
            <el-input v-model="form.certNo" :disabled="!!editing" placeholder="对公 18 位" />
          </el-form-item>
          <el-form-item label="国别" style="width: 170px">
            <el-input v-model="form.country" placeholder="CN" />
          </el-form-item>
        </div>
        <div class="row" style="flex-wrap: wrap; gap: 0 16px">
          <el-form-item label="行业" style="width: 290px">
            <el-input v-model="form.industry" placeholder="选填" />
          </el-form-item>
          <el-form-item label="法定代表人" style="width: 250px">
            <el-input v-model="form.legalPerson" placeholder="选填" />
          </el-form-item>
          <el-form-item label="联系人" style="width: 210px">
            <el-input v-model="form.contactName" placeholder="选填" />
          </el-form-item>
        </div>
        <div class="row" style="flex-wrap: wrap; gap: 0 16px">
          <el-form-item label="联系电话" style="width: 250px">
            <el-input v-model="form.contactPhone" placeholder="选填" />
          </el-form-item>
          <el-form-item label="风险等级" style="width: 190px">
            <el-select v-model="form.riskLevel" style="width: 100%">
              <el-option v-for="o in [{ code: 'LOW', label: '低' }, { code: 'MEDIUM', label: '中' }, { code: 'HIGH', label: '高' }]"
                         :key="o.code" :label="o.label" :value="o.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="KYC 状态" style="width: 200px">
            <el-select v-model="form.kycStatus" style="width: 100%">
              <el-option v-for="o in [{ code: 'PENDING', label: '待补' }, { code: 'PASSED', label: '已通过' }, { code: 'EXPIRED', label: '已过期' }]"
                         :key="o.code" :label="o.label" :value="o.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="尽调到期" style="width: 250px">
            <el-input v-model="form.kycExpireDate" placeholder="yyyy-MM-dd，不填按两年" />
          </el-form-item>
        </div>
        <el-form-item label="注册地址">
          <el-input v-model="form.address" placeholder="选填" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="closeForm">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">{{ editing ? '保存' : '建档' }}</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="drawer" title="一户视图" size="520px">
      <template v-if="detail">
        <div class="card" style="margin-bottom: 12px">
          <div style="font-weight: 600; margin-bottom: 6px">{{ detail.customer.customerName }}</div>
          <div class="hint">{{ detail.customer.customerNo }}・{{ detail.customer.certNo }}</div>
          <div class="hint" style="margin-top: 6px">
            {{ detail.customer.industry || '行业未填' }}・{{ detail.customer.contactName || '无联系人' }}
            {{ detail.customer.contactPhone || '' }}
          </div>
          <div class="hint" style="margin-top: 6px">
            KYC
            <b :class="detail.kycExpired ? 'danger-text' : ''">
              {{ detail.kycDaysLeft === null ? '未设有效期' : (detail.kycExpired ? '已过期 ' + Math.abs(detail.kycDaysLeft) + ' 天' : '剩余 ' + detail.kycDaysLeft + ' 天') }}
            </b>
          </div>
        </div>

        <div class="stat-grid" style="margin-bottom: 12px">
          <div class="stat">
            <div class="stat-label">存款余额</div>
            <div class="stat-value">{{ money(detail.balanceSumMinor || 0) }}</div>
          </div>
          <div class="stat">
            <div class="stat-label">授信 / 已用</div>
            <div class="stat-value">{{ money(detail.creditTotalMinor || 0) }}</div>
            <div class="stat-foot">{{ money(detail.creditUsedMinor || 0) }}</div>
          </div>
          <div class="stat">
            <div class="stat-label">在贷余额</div>
            <div class="stat-value">{{ money(detail.outstandingMinor || 0) }}</div>
          </div>
        </div>

        <div style="font-weight: 600; margin: 14px 0 8px">名下账户</div>
        <el-table :data="detail.accounts" size="small">
          <el-table-column prop="accountNo" label="账号" width="160" />
          <el-table-column label="余额" align="right" width="120">
            <template #default="{ row }">{{ money(row.balance_minor) }}</template>
          </el-table-column>
          <el-table-column prop="currency" label="币种" width="70" />
          <el-table-column prop="status" label="状态" width="80" />
        </el-table>
        <div v-if="!detail.accounts.length" class="hint" style="margin-top: 6px">该客户暂无账户</div>

        <div style="font-weight: 600; margin: 14px 0 8px">授信额度</div>
        <el-table :data="detail.credits" size="small">
          <el-table-column prop="credit_no" label="授信编号" width="180" />
          <el-table-column label="总额" align="right" width="110">
            <template #default="{ row }">{{ money(row.total_minor) }}</template>
          </el-table-column>
          <el-table-column label="已用" align="right" width="110">
            <template #default="{ row }">{{ money(row.used_minor) }}</template>
          </el-table-column>
          <el-table-column prop="expire_date" label="到期" width="110" />
        </el-table>
        <div v-if="!detail.credits.length" class="hint" style="margin-top: 6px">该客户暂无授信</div>
      </template>
    </el-drawer>
  </div>
</template>
