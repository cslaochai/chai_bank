<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import portalApi from '@/api/portal'
import { saveAuth } from '@/lib/auth'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const form = reactive({ username: '', password: '' })

function fillDemo() {
  form.username = 'admin'
  form.password = 'bank123'
}

async function submit() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入登录名与口令')
    return
  }
  loading.value = true
  try {
    const data = await portalApi.login({ ...form })
    saveAuth(data.token, data.user)
    ElMessage.success(`欢迎回来，${data.user.realName}`)
    router.push(route.query.redirect || '/dashboard')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-wrap">
    <div class="login-card">
      <div class="login-brand">
        <div>
          <h1>ChaiBank</h1>
          <p>
            企业网银 · 资金作业<br />
            备付金账户、出款指令、日终对账单与卡授权，一处处理。
          </p>
        </div>
        <div class="seal">资金清算与账户服务 · 7×24</div>
      </div>

      <div class="login-form">
        <h2>登录企业网银</h2>
        <div class="sub">请使用资金作业岗账号登录</div>

        <el-form label-position="top" @submit.prevent="submit">
          <el-form-item label="登录名">
            <el-input v-model="form.username" placeholder="登录名" size="large" :prefix-icon="User" />
          </el-form-item>
          <el-form-item label="登录口令">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="登录口令"
              size="large"
              show-password
              :prefix-icon="Lock"
              @keyup.enter="submit"
            />
          </el-form-item>
          <el-button type="primary" size="large" style="width: 100%" :loading="loading" @click="submit">
            登录
          </el-button>
          <el-button text style="width: 100%; margin-top: 8px" @click="fillDemo">
            使用演示凭据（admin / bank123）
          </el-button>
        </el-form>

        <div class="login-tip">
          本系统仅向授权岗位开放。账户余额、出款指令与对账单均留痕，操作请遵循双人复核要求。
        </div>
      </div>
    </div>
  </div>
</template>