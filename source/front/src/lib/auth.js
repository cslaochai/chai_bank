/** 登录态：令牌与用户信息放本地，刷新页面不掉线。 */
import { reactive } from 'vue'

const KEY = 'chaibank.auth'

export const auth = reactive({
  token: '',
  user: null
})

export function loadAuth() {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return false
    const saved = JSON.parse(raw)
    auth.token = saved.token || ''
    auth.user = saved.user || null
    return Boolean(auth.token)
  } catch {
    return false
  }
}

export function saveAuth(token, user) {
  auth.token = token
  auth.user = user
  localStorage.setItem(KEY, JSON.stringify({ token, user }))
}

export function clearAuth() {
  auth.token = ''
  auth.user = null
  localStorage.removeItem(KEY)
}