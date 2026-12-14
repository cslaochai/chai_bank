import axios from 'axios'
import { ElMessage } from 'element-plus'
import { auth, clearAuth } from '@/lib/auth'

/** 统一请求：带令牌、拆 ApiResult、401 回登录页。 */
const request = axios.create({ baseURL: '/api', timeout: 20000 })

request.interceptors.request.use(config => {
  if (auth.token) config.headers.Authorization = `Bearer ${auth.token}`
  return config
})

request.interceptors.response.use(
  response => {
    const data = response.data
    if (data && typeof data === 'object' && 'code' in data && data.code !== 200) {
      ElMessage.error(data.message || '请求失败')
      return Promise.reject(new Error(data.message || '请求失败'))
    }
    return data && 'data' in data ? data.data : data
  },
  error => {
    if (error.response?.status === 401) {
      clearAuth()
      ElMessage.warning('登录已过期，请重新登录')
      window.location.hash = '#/login'
    } else {
      const msg = error.response?.data?.message || error.message || '网络异常'
      ElMessage.error(msg)
    }
    return Promise.reject(error)
  }
)

export default request