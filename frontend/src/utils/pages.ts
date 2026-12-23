import { ref } from 'vue'

export const PAGE_SIZE = 20

/**
 * A list that the server returns page by page.
 *
 * @param entered the conditions entered at present; they apply from the next search on
 */
export function usePages<Filter, Item>(
  fetch: (filter: Filter, page: number, size: number) => Promise<{ items: Item[]; total: number }>,
  entered: () => Filter,
) {
  let filter = entered()
  const page = ref(1)
  const list = ref<{ items: Item[]; total: number }>()
  const loading = ref(false)

  async function load() {
    loading.value = true
    try {
      list.value = await fetch(filter, page.value, PAGE_SIZE)
    } finally {
      loading.value = false
    }
  }

  function search() {
    filter = entered()
    page.value = 1
    return load()
  }

  return { page, list, loading, load, search }
}
