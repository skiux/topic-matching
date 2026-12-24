import { onUnmounted, ref, watch } from 'vue'
import { isNavigationFailure, NavigationFailureType, useRouter } from 'vue-router'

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

type Address = Record<string, string | number | boolean | undefined> & { page: number }

/**
 * A list that the server returns page by page. Its conditions and its page are in the address, so that they
 * survive a visit to another page.
 *
 * @param address the present conditions, as the page gets them from the router
 * @param totalOf the length of the whole list
 */
export function useAddressPages<Conditions extends Address, Loaded>(
  address: () => Conditions,
  fetch: (page: number, size: number) => Promise<Loaded>,
  totalOf: (loaded: Loaded) => number,
) {
  const router = useRouter()
  const loaded = ref<Loaded>()

  let latest = 0
  async function load() {
    const request = ++latest
    const { page } = address()
    const answer = await fetch(page, PAGE_SIZE)
    // A slow answer for earlier conditions must not replace that for the present ones
    if (request !== latest) return
    loaded.value = answer
    // The list can have become shorter since the address was made
    const last = Math.max(1, Math.ceil(totalOf(answer) / PAGE_SIZE))
    if (page > last) await show({ page: last } as Partial<Conditions>, true)
  }
  watch(address, load)
  // A late answer must not change the address of the next page
  onUnmounted(() => latest++)

  /** Changed conditions lead to the first page; with the present ones the list is loaded again */
  async function show(changes: Partial<Conditions>, replace = false) {
    const { page, ...conditions } = { ...address(), page: 1, ...changes }
    const query = Object.entries({ ...conditions, page: page > 1 && page })
      .filter(([, value]) => value)
      .map(([name, value]) => [name, String(value)])
    const failure = await router.push({ query: Object.fromEntries(query), replace })
    if (isNavigationFailure(failure, NavigationFailureType.duplicated)) await load()
  }

  return { loaded, load, show }
}
