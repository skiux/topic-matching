import { nextTick, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { fieldErrors } from '@/api/errors'

let cancel: (() => void) | undefined

/**
 * Resolves to false if the user cancels, and to undefined if the page changes meanwhile
 * @param destructive for a red button, if something is removed or ended
 */
export function confirm(text: string, destructive = false): Promise<boolean | undefined> {
  return new Promise((resolve) => {
    cancel = () => resolve(undefined)
    ElMessageBox.confirm(text, '请确认', {
      type: 'warning',
      confirmButtonType: destructive ? 'danger' : 'primary',
      // The second click of a double click lands beside the question that the first one has opened
      closeOnClickModal: false,
      // Otherwise a dialog that opens just after the question leaves the page narrower than the window
      lockScroll: false,
    }).then(
      () => resolve(true),
      () => resolve(false),
    )
  })
}

/** Before a change of the page: a question must not act on behalf of a page that is gone */
export function cancelQuestion() {
  cancel?.()
  ElMessageBox.close()
}

/** The state of a form while its request is under way and after it has been rejected */
export function useSubmit() {
  const submitting = ref(false)
  /** By the names of the fields in the request */
  const errors = ref<Record<string, string>>({})

  /** Passes errors on, so that showError also shows the message */
  async function submit(request: () => Promise<void>) {
    const focused = document.activeElement as HTMLElement | null
    submitting.value = true
    errors.value = {}
    try {
      await request()
    } catch (error) {
      errors.value = fieldErrors(error)
      throw error
    } finally {
      submitting.value = false
      await nextTick()
      // The browser has taken the focus off the button while it could not be used
      if (document.activeElement === document.body) focused?.focus({ preventScroll: true })
    }
  }

  return { submitting, errors, submit }
}
