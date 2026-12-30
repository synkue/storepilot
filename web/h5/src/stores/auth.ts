import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { authApi } from '@/api'

const TOKEN_KEY = 'h5_token'
const USER_KEY = 'h5_user'
const STORE_KEY = 'h5_store'

function readUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) || '')
  const user = ref<any>(readUser())
  const storeId = ref<number | null>(Number(localStorage.getItem(STORE_KEY) || 0) || null)

  const permissions = computed<string[]>(() => user.value?.permissions || [])
  const stores = computed<any[]>(() => user.value?.stores || [])
  const currentStore = computed(() => stores.value.find((s) => s.id === storeId.value) || null)
  const isPlatformAdmin = computed<boolean>(() => !!user.value?.platformAdmin)

  function persist() {
    if (token.value) localStorage.setItem(TOKEN_KEY, token.value)
    else localStorage.removeItem(TOKEN_KEY)
    if (user.value) localStorage.setItem(USER_KEY, JSON.stringify(user.value))
    else localStorage.removeItem(USER_KEY)
  }

  function hasPerm(code?: string | string[] | null): boolean {
    if (!code) return true
    if (isPlatformAdmin.value) return true
    const list = Array.isArray(code) ? code : [code]
    return list.some((c) => permissions.value.includes(c))
  }

  function applyUser(u: any) {
    user.value = u
    persist()
    if (u?.platformAdmin) {
      storeId.value = null
      return
    }
    const ids: number[] = (u?.stores || []).map((s: any) => s.id)
    if (storeId.value && !ids.includes(storeId.value)) storeId.value = null
    if (!storeId.value) storeId.value = u?.defaultStoreId && ids.includes(u.defaultStoreId) ? u.defaultStoreId : ids[0] ?? null
    localStorage.setItem(STORE_KEY, storeId.value ? String(storeId.value) : '')
  }

  async function login(username: string, password: string) {
    const data = await authApi.login(username, password)
    if (data?.user?.platformAdmin) {
      try {
        await authApi.logout()
      } catch {
        /* ignore */
      }
      throw new Error('平台管理员账号请使用 PC 管理端登录')
    }
    token.value = data.token
    persist()
    applyUser(data.user)
    return data.user
  }

  async function fetchMe() {
    const u = await authApi.me()
    if (u?.platformAdmin) throw new Error('平台管理员账号请使用 PC 管理端登录')
    applyUser(u)
    return u
  }

  function setStore(id: number | null) {
    storeId.value = id
    localStorage.setItem(STORE_KEY, id ? String(id) : '')
  }

  function reset() {
    token.value = ''
    user.value = null
    storeId.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
    localStorage.removeItem(STORE_KEY)
  }

  return { token, user, storeId, permissions, stores, currentStore, isPlatformAdmin, hasPerm, login, fetchMe, setStore, reset, applyUser }
})
