import { onMounted, onUnmounted } from 'vue'
import { confirm } from './submit'

/** What the components on the page would lose if it were left now, in the words of a question */
const risks = new Set<() => string | undefined>()

/** Asks before something is lost that is kept nowhere else; resolves to false if the user wants to stay */
export async function mayLeave(): Promise<boolean> {
  const texts = [...risks].flatMap((risk) => risk() ?? [])
  // Another change of the page while the question is open is not a wish to stay
  return !texts.length || (await confirm(`${texts.join('')}确定离开吗？`)) !== false
}

/** For a component whose content is lost with it; the router and the logout ask mayLeave */
export function useRisk(risk: () => string | undefined) {
  function warn(event: BeforeUnloadEvent) {
    if (risk()) event.preventDefault()
  }

  onMounted(() => {
    risks.add(risk)
    window.addEventListener('beforeunload', warn)
  })
  onUnmounted(() => {
    risks.delete(risk)
    window.removeEventListener('beforeunload', warn)
  })
}
