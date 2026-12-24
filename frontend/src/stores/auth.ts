import { ref } from 'vue'
import { defineStore } from 'pinia'
import * as api from '@/api/auth'

export const useAuthStore = defineStore('auth', () => {
  /** null: nobody is logged in; undefined: not known, the next navigation asks the server */
  const user = ref<api.CurrentUser | null>()
  /** Until the login page is shown */
  const loggingOut = ref(false)

  async function load() {
    user.value = null // stays like this if the request fails
    user.value = await api.fetchCurrentUser()
  }

  async function login(username: string, password: string) {
    user.value = await api.login(username, password)
  }

  async function logout() {
    await api.logout()
    clear()
  }

  function clear() {
    user.value = undefined
  }

  return { user, loggingOut, load, login, logout, clear }
})
