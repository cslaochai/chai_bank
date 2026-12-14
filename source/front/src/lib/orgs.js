import { reactive } from 'vue'
import portalApi from '@/api/portal'

/** 法人（机构）缓存：境内 / 境外两家，页面只读一次。 */
export const orgState = reactive({ list: [], loaded: false })

/** 拉一次法人列表，失败不抛，页面照常渲染。 */
export async function loadOrgs() {
  if (orgState.loaded) return orgState.list
  try {
    orgState.list = await portalApi.orgs()
    orgState.loaded = true
  } catch (e) {
    orgState.list = []
  }
  return orgState.list
}

/** 机构号转名称。 */
export function orgName(orgNo) {
  const hit = orgState.list.find(o => o.orgNo === orgNo)
  return hit ? hit.orgName : orgNo || '-'
}

/** 区域文案。 */
export function regionText(region) {
  return region === 'OVERSEAS' ? '境外' : '境内'
}