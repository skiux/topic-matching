import axios, { isAxiosError } from 'axios'
import { showError } from './errors'

declare module 'axios' {
  // The type parameters have to repeat those of the original declaration
  interface AxiosRequestConfig<D, P> {
    /** Called when the server answers 409, to reload the data shown on the page */
    onConflict?: () => void | Promise<void>
  }
}

/**
 * Same origin as the pages, so axios sends the XSRF-TOKEN cookie back as X-XSRF-TOKEN by itself.
 * What happens after a 401 is defined in router/index.ts.
 */
const http = axios.create({ baseURL: '/api' })

http.interceptors.response.use(undefined, (error: unknown) => {
  if (isAxiosError(error) && error.response?.status === 409) {
    // Nobody else waits for the reload, so its error has to be shown here
    Promise.resolve(error.config?.onConflict?.()).catch(showError)
  }
  return Promise.reject(error)
})

http.interceptors.response.use(undefined, async (error: unknown) => {
  // The error body of a request for a file comes as a file, too
  if (isAxiosError(error) && error.response?.data instanceof Blob) {
    const text: Promise<string> = error.response.data.text()
    error.response.data = await text.then(JSON.parse).catch(() => null)
  }
  throw error
})

/** The body of a request that uploads a file */
export function fileForm(file: File): FormData {
  const form = new FormData()
  form.append('file', file)
  return form
}

export default http
