import { ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { fieldErrors } from '@/api/errors'

/**
 * Resolves to false if the user cancels
 * @param destructive for a red button, if something is removed or ended
 */
export function confirm(text: string, destructive = false): Promise<boolean> {
  const confirmButtonType = destructive ? 'danger' : 'primary'
  return ElMessageBox.confirm(text, '请确认', { type: 'warning', confirmButtonType }).then(
    () => true,
    () => false,
  )
}

/** The state of a form while its request is under way and after it has been rejected */
export function useSubmit() {
  const submitting = ref(false)
  /** By the names of the fields in the request */
  const errors = ref<Record<string, string>>({})

  /** Passes errors on, so that showError also shows the message */
  async function submit(request: () => Promise<void>) {
    submitting.value = true
    errors.value = {}
    try {
      await request()
    } catch (error) {
      errors.value = fieldErrors(error)
      throw error
    } finally {
      submitting.value = false
    }
  }

  return { submitting, errors, submit }
}
