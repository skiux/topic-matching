import { DOMWrapper, flushPromises } from '@vue/test-utils'
import { vi } from 'vitest'
import type { App } from 'vue'
// Takes long to load; imported here so that it does not count towards the time limit of a test
import 'element-plus'

interface FakeRequest {
  method: string
  url: string
  headers: Record<string, string>
  body: string | null
}

export interface FakeResponse {
  status: number
  body?: unknown
}

/** Returning undefined stands for a network error */
type Handler = (
  request: FakeRequest,
) => FakeResponse | undefined | Promise<FakeResponse | undefined>

/** Loaded by every home page; tests of other things need not know about it */
const DEFAULT_HANDLERS: Record<string, Handler> = {
  'GET /api/batches': () => ({ status: 200, body: [] }),
}

export function problem(status: number, code: string, fields: object = {}): FakeResponse {
  return { status, body: { status, code, traceId: 'trace-1', errors: [], ...fields } }
}

export function csrfCookie() {
  return /XSRF-TOKEN=([^;]*)/.exec(document.cookie)?.[1]
}

export function deleteCsrfCookie() {
  document.cookie = 'XSRF-TOKEN=; path=/; max-age=0'
}

/**
 * Stands in for the server by replacing XMLHttpRequest, so that the tests include axios. Like the
 * server, it sets the CSRF cookie if there is none and rejects a write without the matching header.
 *
 * @param handlers by method and path, for example 'GET /api/auth/me'; the query is left out
 * @returns the requests received so far
 */
export function fakeServer(handlers: Record<string, Handler>) {
  const requests: FakeRequest[] = []

  class FakeXMLHttpRequest {
    onloadend?: () => void
    onerror?: () => void
    status = 0
    responseText = ''
    private request: FakeRequest = { method: '', url: '', headers: {}, body: null }

    open(method: string, url: string) {
      Object.assign(this.request, { method, url })
    }

    setRequestHeader(name: string, value: string) {
      this.request.headers[name] = value
    }

    getAllResponseHeaders() {
      return ''
    }

    /** What axios reads instead of the text if it has asked for a file */
    get response() {
      return new Blob([this.responseText])
    }

    async send(body: string | null) {
      const { method, url, headers } = this.request
      this.request.body = body
      requests.push(this.request)

      const path = url.replace(/\?.*/, '')
      const handler = { ...DEFAULT_HANDLERS, ...handlers }[`${method} ${path}`]
      if (!handler) throw new Error(`Unexpected request: ${method} ${url}`)
      // A redirect loop would otherwise block the test run for ever
      if (requests.length > 20) throw new Error('Too many requests')
      const token = csrfCookie()
      const forbidden = method !== 'GET' && (!token || headers['X-XSRF-TOKEN'] !== token)
      const response = forbidden ? problem(403, 'ACCESS_DENIED') : await handler(this.request)

      if (!response) return this.onerror?.()
      if (!token) document.cookie = `XSRF-TOKEN=token-${requests.length}; path=/`
      this.status = response.status
      this.responseText = response.body === undefined ? '' : JSON.stringify(response.body)
      this.onloadend?.()
    }
  }

  vi.stubGlobal('XMLHttpRequest', FakeXMLHttpRequest)
  return requests
}

/** A part of the page, as get() returns it */
type Part = Omit<DOMWrapper<Element>, 'exists'>

/** Finds a button by its text, also in a dialog */
export function button(page: Part, text: string) {
  const found = page.findAll<HTMLButtonElement>('button').find((other) => other.text() === text)
  if (!found) throw new Error(`No button: ${text}`)
  return found
}

/** Finds the input that belongs to a label */
export function field(page: Part, label: string) {
  const found = page.findAll('label').find((other) => other.text() === label)
  if (!found) throw new Error(`No label: ${label}`)
  return page.get<HTMLInputElement>(`[id="${found.attributes('for')}"]`)
}

export async function click(found: Pick<Part, 'trigger'>) {
  await found.trigger('click')
  await flushPromises()
}

/** Chooses an option of a select by their texts */
export async function choose(page: DOMWrapper<Element>, label: string, option: string) {
  const select = field(page, label)
  await click(select)
  const list = page.get(`[id="${select.attributes('aria-controls')}"]`)
  await click(list.findAll('[role="option"]').find((other) => other.text() === option)!)
}

/** Loads the whole application anew, as if the address had been entered in the browser */
export async function openApp(path: string) {
  // Otherwise the application of the previous test still reacts to events of the window
  document.querySelector<Element & { __vue_app__?: App }>('#app')?.__vue_app__?.unmount()
  vi.resetModules()
  window.history.replaceState(null, '', path)
  document.body.innerHTML = '<div id="app"></div>'
  await import('@/main')
  await flushPromises()
  return new DOMWrapper(document.body)
}
