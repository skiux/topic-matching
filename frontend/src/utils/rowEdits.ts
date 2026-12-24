import { computed, ref } from 'vue'
import { useSubmit } from './submit'

/**
 * One number in each row of a table, of which the changed ones are saved in one request. The edits
 * outlive a reload of the rows, so that they can be corrected after the server has rejected them.
 *
 * @param field the place of the number in the request, for example ['quotas', 'capacity']
 */
export function useRowEdits<Row>(
  rows: () => Row[],
  idOf: (row: Row) => number,
  savedValue: (row: Row) => number | null,
  [list, field]: [string, string],
) {
  const { submitting, errors, submit } = useSubmit()
  const edits = ref<Record<number, number | null>>({})
  /** The ids in the order of the last request; the errors name the rows by their positions in it */
  const sent = ref<number[]>([])

  const valueOf = (row: Row) => {
    const edit = edits.value[idOf(row)]
    return edit === undefined ? savedValue(row) : edit
  }
  const changed = computed(() => rows().filter((row) => valueOf(row) !== savedValue(row)))
  const errorKey = (row: Row) => `${list}[${sent.value.indexOf(idOf(row))}].${field}`
  const errorOf = (row: Row) => errors.value[errorKey(row)]

  /** @param value nothing if the input is empty */
  function edit(row: Row, value: number | null | undefined) {
    edits.value[idOf(row)] = value ?? null
    // It was about the former value
    delete errors.value[errorKey(row)]
  }

  function discard() {
    edits.value = {}
    errors.value = {}
  }

  async function save(request: () => Promise<void>) {
    // The Enter key submits a form that has only one field, also without a button
    if (!changed.value.length) return
    sent.value = changed.value.map(idOf)
    await submit(async () => {
      await request()
      edits.value = {}
    })
  }

  return { submitting, errors, changed, valueOf, errorOf, edit, discard, save }
}
