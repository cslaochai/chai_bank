<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import portalApi from '@/api/portal'
import { useDicts, dictText, dictOptions } from '@/lib/dict'
import { money } from '@/lib/format'

const dicts = useDicts()

const accounts = ref([])
const rows = ref([])
const loading = ref(false)
const summary = ref({})
const filter = reactive({ role: '', status: '' })

const dialog = reactive({ open: false, editing: '', form: blank() })
const grant = reactive({ open: false, opNo: '', opName: '', picked: [], canPay: true, saved: [] })

function blank() {
  return {
    loginName: '',
    opName: '',
    role: 'MAKER',
    orgNo: 'CHB-CN',
    dept: '',
    phone: '',
    singleLimitYuan: 5000000,
    dailyLimitYuan: 20000000,
    status: 'ACTIVE',
    remark: '',
    accountNos: []
  }
}

function yuanOf(minor) {
  return minor == null ? null : Number((minor / 100).toFixed(2))
}

async function load() {
  loading.value = true
  try {
    rows.value = await portalApi.operators({
      role: filter.role || undefined,
      status: filter.status || undefined
    })
    summary.value = await portalApi.operatorSummary()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  dialog.editing = ''
  dialog.form = blank()
  dialog.open = true
}

async function openEdit(row) {
  dialog.editing = row.opNo
  dialog.form = {
    loginName: row.loginName,
    opName: row.opName,
    role: row.role,
    orgNo: row.orgNo,
    dept: row.dept || '',
    phone: row.phone || '',
    singleLimitYuan: yuanOf(row.singleLimitMinor),
    dailyLimitYuan: yuanOf(row.dailyLimitMinor),
    status: row.status,
    remark: row.remark || '',
    accountNos: (await portalApi.operatorAccounts(row.opNo)).map(a => a.accountNo)
  }
  dialog.open = true
}

async function submit() {
  const f = dialog.form
  if (!f.loginName || !f.opName) {
    ElMessage.warning('登录名和姓名都要填')
    return
  }
  const body = {
    loginName: f.loginName,
    opName: f.opName,
    role: f.role,
    orgNo: f.orgNo,
    dept: f.dept,
    phone: f.phone,
    singleLimitMinor: Math.round(Number(f.singleLimitYuan) * 100),
    dailyLimitMinor: Math.round(Number(f.dailyLimitYuan) * 100),
    status: f.status,
    remark: f.remark,
    accountNos: f.accountNos
  }
  if (dialog.editing) {
    await portalApi.operatorUpdate(dialog.editing, body)
    ElMessage.success('已保存')
  } else {
    await portalApi.operatorCreate(body)
    ElMessage.success(`已新增 ${f.loginName}`)
  }
  dialog.open = false
  await load()
}

async function toggle(row) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  await ElMessageBox.confirm(
    `${row.opName}（${row.loginName}）${next === 'DISABLED' ? '停用后不能再录入或复核，' : '恢复后可正常办理业务，'}确定继续？`,
    next === 'DISABLED' ? '停用操作员' : '恢复操作员',
    { type: 'warning' }
  )
  await portalApi.operatorStatus(row.opNo, next)
  ElMessage.success(next === 'DISABLED' ? '已停用' : '已恢复')
  await load()
}

async function remove(row) {
  await ElMessageBox.confirm(
    `删除 ${row.opName}（${row.loginName}）及其全部账户授权？只用于清理测试账号，正式人员请改停用。`,
    '删除操作员',
    { type: 'warning' }
  )
  await portalApi.operatorRemove(row.opNo)
  ElMessage.success('已删除')
  await load()
}

async function openGrant(row) {
  grant.opNo = row.opNo
  grant.opName = `${row.opName}（${row.loginName}）`
  grant.canPay = true
  grant.saved = await portalApi.operatorAccounts(row.opNo)
  grant.picked = grant.saved.filter(a => a.canPay === 1).map(a => a.accountNo)
  grant.open = true
}

async function saveGrant() {
  const res = await portalApi.operatorBind(grant.opNo, grant.picked, grant.canPay)
  ElMessage.success(`已保存 ${res.length} 个户，其中可付款 ${res.filter(a => a.canPay === 1).length} 个`)
  grant.open = false
  await load()
}

function accLabel(no) {
  const a = accounts.value.find(x => x.accountNo === no)
  return a ? `${no}・${a.currency}` : no
}

const checkerCount = computed(() => summary.value.checkerCount || 0)
const roleCount = computed(() => summary.value.roleCount || {})
const statusCount = computed(() => summary.value.statusCount || {})

function roleText(code) {
  return dictText(dicts, 'OperatorRole', code)
}

function statusText(code) {
  return dictText(dicts, 'OperatorStatus', code)
}

function statusType(code) {
  if (code === 'ACTIVE') return 'success'
  if (code === 'LOCKED') return 'danger'
  return 'info'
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
        <h2>操作员与权限</h2>
        <div class="sub">录入、复核挂到在册人员上；按人限单笔与单日额度，按人授权可付款账户</div>
      </div>
      <div class="row">
        <el-button type="primary" @click="openCreate">新增操作员</el-button>
        <el-button @click="load()">刷新</el-button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="stat">
        <div class="stat-label">在册操作员</div>
        <div class="stat-value">{{ summary.total || 0 }}<small>人</small></div>
        <div class="stat-foot">含停用与锁定</div>
      </div>
      <div class="stat">
        <div class="stat-label">可复核人数</div>
        <div class="stat-value">{{ checkerCount }}<small>人</small></div>
        <div class="stat-foot">复核员与管理员，状态为正常</div>
      </div>
      <div class="stat">
        <div class="stat-label">角色分布</div>
        <div class="stat-value">{{ roleCount.MAKER || 0 }}<small>制单</small></div>
        <div class="stat-foot">复核 {{ roleCount.CHECKER || 0 }}・管理 {{ roleCount.ADMIN || 0 }}</div>
      </div>
      <div class="stat">
        <div class="stat-label">非正常状态</div>
        <div class="stat-value">{{ (statusCount.DISABLED || 0) + (statusCount.LOCKED || 0) }}<small>人</small></div>
        <div class="stat-foot">停用 {{ statusCount.DISABLED || 0 }}・锁定 {{ statusCount.LOCKED || 0 }}</div>
      </div>
    </div>

    <div class="card">
      <div class="row" style="margin-bottom: 12px">
        <el-select v-model="filter.role" placeholder="全部角色" clearable style="width: 140px"
                   @change="load()">
          <el-option v-for="o in dictOptions(dicts, 'OperatorRole')" :key="o.code"
                     :label="o.label" :value="o.code" />
        </el-select>
        <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 140px"
                   @change="load()">
          <el-option v-for="o in dictOptions(dicts, 'OperatorStatus')" :key="o.code"
                     :label="o.label" :value="o.code" />
        </el-select>
      </div>

      <el-table v-loading="loading" :data="rows" size="small">
        <el-table-column prop="loginName" label="登录名" width="110" />
        <el-table-column prop="opName" label="姓名" width="110" />
        <el-table-column label="角色" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.role === 'CHECKER' ? 'warning' : row.role === 'ADMIN' ? 'danger' : undefined">
              {{ roleText(row.role) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="orgNo" label="法人" width="90" />
        <el-table-column label="部门" width="110">
          <template #default="{ row }">
            <span :class="row.dept ? '' : 'hint'">{{ row.dept || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="单笔限额" width="120" align="right">
          <template #default="{ row }">{{ money(row.singleLimitMinor) }}</template>
        </el-table-column>
        <el-table-column label="单日限额" width="130" align="right">
          <template #default="{ row }">{{ money(row.dailyLimitMinor) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="270" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" size="small" @click="openGrant(row)">账户授权</el-button>
            <el-button link :type="row.status === 'ACTIVE' ? 'danger' : 'success'" size="small" @click="toggle(row)">
              {{ row.status === 'ACTIVE' ? '停用' : '恢复' }}
            </el-button>
            <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="dialog.open" :title="dialog.editing ? '编辑操作员' : '新增操作员'" width="620px">
      <el-form label-width="90px" size="small">
        <div class="row">
          <el-form-item label="登录名" style="width: 48%">
            <el-input v-model="dialog.form.loginName" :disabled="!!dialog.editing" placeholder="转账单上的录入人" />
          </el-form-item>
          <el-form-item label="姓名" style="width: 48%">
            <el-input v-model="dialog.form.opName" />
          </el-form-item>
        </div>
        <div class="row">
          <el-form-item label="角色" style="width: 48%">
            <el-select v-model="dialog.form.role" style="width: 100%">
              <el-option v-for="o in dictOptions(dicts, 'OperatorRole')" :key="o.code"
                         :label="o.label" :value="o.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="法人" style="width: 48%">
            <el-select v-model="dialog.form.orgNo" style="width: 100%">
              <el-option label="CHB-CN（境内）" value="CHB-CN" />
              <el-option label="CHB-SG（境外）" value="CHB-SG" />
            </el-select>
          </el-form-item>
        </div>
        <div class="row">
          <el-form-item label="部门" style="width: 48%">
            <el-input v-model="dialog.form.dept" />
          </el-form-item>
          <el-form-item label="手机号" style="width: 48%">
            <el-input v-model="dialog.form.phone" />
          </el-form-item>
        </div>
        <div class="row">
          <el-form-item label="单笔限额" style="width: 48%">
            <el-input v-model="dialog.form.singleLimitYuan" type="number"><template #append>元</template></el-input>
          </el-form-item>
          <el-form-item label="单日限额" style="width: 48%">
            <el-input v-model="dialog.form.dailyLimitYuan" type="number"><template #append>元</template></el-input>
          </el-form-item>
        </div>
        <el-form-item label="状态">
          <el-select v-model="dialog.form.status" style="width: 180px">
            <el-option v-for="o in dictOptions(dicts, 'OperatorStatus')" :key="o.code"
                       :label="o.label" :value="o.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="授权账户">
          <el-select v-model="dialog.form.accountNos" multiple filterable style="width: 100%"
                     placeholder="不选则只能看不能付">
            <el-option v-for="a in accounts" :key="a.accountNo" :label="accLabel(a.accountNo)" :value="a.accountNo" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="dialog.form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <span class="hint" style="float: left">限额按人算，与账户维度日累计同时生效</span>
        <el-button @click="dialog.open = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="grant.open" title="账户授权" width="640px">
      <div class="hint" style="margin-bottom: 12px">
        {{ grant.opName }}・勾选的账户才能付款，未勾选的只能查询；保存时整体替换
      </div>
      <el-checkbox v-model="grant.canPay" style="margin-bottom: 8px">勾选账户具备付款权</el-checkbox>
      <el-checkbox-group v-model="grant.picked" style="display: block">
        <div v-for="a in accounts" :key="a.accountNo" style="padding: 4px 0">
          <el-checkbox :value="a.accountNo">
            {{ a.accountNo }}・{{ a.currency }}・{{ a.accountName || a.accountType }}
          </el-checkbox>
        </div>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="grant.open = false">取消</el-button>
        <el-button type="primary" @click="saveGrant">保存授权</el-button>
      </template>
    </el-dialog>
  </div>
</template>