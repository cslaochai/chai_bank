import { ref } from 'vue'
import request from '@/api/request'

/**
 * 数据字典：码值与中文名都来自后端枚举，前端只负责渲染。
 *
 * 以前每个页面各写一份 `STATUS_TEXT = { OPEN: '待处理' ... }`，加一个状态要改五处；
 * 现在统一从 `/bank/meta/dicts` 取，后端枚举是唯一口径。
 */
const dicts = ref({})
let started = null

/** 触发一次字典加载（全局只发一次请求），返回响应式字典。 */
export function useDicts() {
  if (!started) {
    started = request
      .get('/bank/meta/dicts')
      .then(data => {
        dicts.value = data || {}
      })
      .catch(() => {
        started = null
      })
  }
  return dicts
}

/**
 * 取中文名。
 *
 * @param {object} dict 字典对象（也接受 useDicts() 返回的 ref）
 * @param {string} group 枚举名，如 TicketStatus
 * @param {string} code 码值
 * @returns {string} 中文名，字典里没有就退回码值
 */
export function dictText(dict, group, code) {
  if (!code) return '-'
  const d = dict?.value ?? dict
  const items = d?.[group]?.items || []
  const hit = items.find(i => i.code === code)
  return hit ? hit.label : code
}

/** 取下拉选项：`[{ code, label }]`。 */
export function dictOptions(dict, group) {
  const d = dict?.value ?? dict
  return d?.[group]?.items || []
}