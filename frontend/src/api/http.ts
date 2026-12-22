import axios, { isAxiosError } from 'axios'

declare module 'axios' {
  // The type parameters have to repeat those of the original declaration
  interface AxiosRequestConfig<D, P> {
    /** Called when the server answers 409, to reload the data shown on the page */
    onConflict?: () => void
  }
}

/**
 * Same origin as the pages, so axios sends the XSRF-TOKEN cookie back as X-XSRF-TOKEN by itself.
 * What happens after a 401 is defined in router/index.ts.
 */
const http = axios.create({ baseURL: '/api' })

http.interceptors.response.use(undefined, (error: unknown) => {
  if (isAxiosError(error) && error.response?.status === 409) error.config?.onConflict?.()
  return Promise.reject(error)
})

export default http
