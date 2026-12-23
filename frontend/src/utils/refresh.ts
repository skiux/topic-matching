import { onMounted, onUnmounted } from 'vue'
import { showError } from '@/api/errors'

/** rule-parameters.md, section 5 */
const POLLING_INTERVAL = 20_000

/**
 * Loads the data of a page when it is opened and when the window gets the focus again.
 *
 * @param polling whether to load at intervals too, as long as the tab is visible; never if it is left out
 */
export function useRefresh(load: () => Promise<void>, polling?: () => boolean) {
  // Vue does not see the errors of these calls
  const refresh = () => load().catch(showError)
  let timer: ReturnType<typeof setInterval> | undefined

  onMounted(() => {
    window.addEventListener('focus', refresh)
    if (polling) {
      timer = setInterval(() => {
        if (polling() && !document.hidden) refresh()
      }, POLLING_INTERVAL)
    }
    return load()
  })

  onUnmounted(() => {
    window.removeEventListener('focus', refresh)
    clearInterval(timer)
  })
}
