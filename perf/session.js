// What the scripts share: the demo students and their login, which is done as the page does it.
import http from 'k6/http'

export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080'

// Answers that are expected: 401 before the login, 409 for what the rules refuse
http.setResponseCallback(http.expectedStatuses(200, 201, 401, 409))

/** The first 900 students, every third of them, so that the four majors are represented as in the data. */
export function username(vu) {
  return String(20230001 + 3 * (vu - 1))
}

/** Returns the response to the login. */
export function login(name) {
  http.get(`${BASE_URL}/api/auth/me`)
  const response = http.post(
    `${BASE_URL}/api/auth/login`,
    { username: name, password: 'demo-password' },
    { headers: csrfHeader() },
  )
  // The token changes with the login
  http.get(`${BASE_URL}/api/auth/me`)
  return response
}

export function csrfHeader() {
  return { 'X-XSRF-TOKEN': http.cookieJar().cookiesForURL(BASE_URL)['XSRF-TOKEN'][0] }
}
