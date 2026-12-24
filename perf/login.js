// 300 students log in within 10 seconds. There is no threshold (decision 0016, item 2): the time is mostly that of
// BCrypt, which is slow on purpose.
//   k6 run perf/login.js
import { sleep } from 'k6'
import exec from 'k6/execution'
import { Counter, Trend } from 'k6/metrics'
import { login, username } from './session.js'

const loginTime = new Trend('login_time', true)
const failed = new Counter('failed')

export const options = {
  insecureSkipTLSVerify: true,
  scenarios: { students: { executor: 'per-vu-iterations', vus: 300, iterations: 1 } },
}

export default function () {
  sleep(Math.random() * 10)
  const response = login(username(exec.vu.idInTest))
  loginTime.add(response.timings.duration)
  if (response.status !== 200) {
    failed.add(1)
    console.error(`${response.status} ${response.body}`)
  }
}
