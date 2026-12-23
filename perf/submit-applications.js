// 300 students log in and wait for each other. Then each of them loads the list of topics, submits three
// applications for 20 popular topics and, like the page, loads the list again every 20 seconds.
//   k6 run -e BATCH_ID=... -e ROUND_ID=... -e FIRST_TOPIC_ID=... perf/submit-applications.js
// perf/README.md describes the preparation and the check afterwards.
import http from 'k6/http'
import { sleep } from 'k6'
import exec from 'k6/execution'
import { Counter, Trend } from 'k6/metrics'

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080'
const BATCH_ID = Number(__ENV.BATCH_ID)
const ROUND_ID = Number(__ENV.ROUND_ID)
const FIRST_TOPIC_ID = Number(__ENV.FIRST_TOPIC_ID)
const POPULAR_TOPICS = 20
const LOGIN_SECONDS = 20
const POLLS = 2
const POLLING_SECONDS = 20
// Refusals that the rules demand; everything else but 201 is a failure
const REFUSALS = ['APPLICATION_LIMIT_REACHED']

const submitTime = new Trend('submit_time', true)
const listTime = new Trend('list_time', true)
const accepted = new Counter('submit_accepted')
const refused = new Counter('submit_refused')
const failed = new Counter('failed')

http.setResponseCallback(http.expectedStatuses(200, 201, 401, 409))

export const options = {
  scenarios: {
    students: { executor: 'per-vu-iterations', vus: 300, iterations: 1, maxDuration: '3m' },
  },
  thresholds: {
    failed: ['count==0'],
    submit_time: ['p(95)<2000'],
    list_time: ['p(95)<2000'],
  },
}

export default function () {
  // Not all at once: logins are measured separately (decision 0016), and 300 new connections in the same
  // moment do not fit into the server's accept queue
  sleep((Math.random() * LOGIN_SECONDS) / 2)
  login(String(20230000 + exec.vu.idInTest))
  const start = exec.scenario.startTime + LOGIN_SECONDS * 1000
  sleep(Math.max(0, start - Date.now()) / 1000)

  listTopics()
  const first = Math.floor(Math.random() * POPULAR_TOPICS)
  for (let i = 0; i < 3; i++) {
    submit(FIRST_TOPIC_ID + ((first + 7 * i) % POPULAR_TOPICS))
  }
  for (let i = 0; i < POLLS; i++) {
    sleep(POLLING_SECONDS)
    listTopics()
  }
}

function login(username) {
  http.get(`${BASE_URL}/api/auth/me`)
  const response = http.post(
    `${BASE_URL}/api/auth/login`,
    { username, password: 'demo-password' },
    { headers: csrfHeader() },
  )
  if (response.status !== 200) {
    exec.test.abort(`Login of ${username} failed with ${response.status}`)
  }
  // The token changes with the login
  http.get(`${BASE_URL}/api/auth/me`)
}

function listTopics() {
  const response = http.get(`${BASE_URL}/api/student/topics?batchId=${BATCH_ID}`)
  listTime.add(response.timings.duration)
  if (response.status !== 200) fail(response)
}

function submit(topicId) {
  const response = http.post(
    `${BASE_URL}/api/student/applications`,
    JSON.stringify({ roundId: ROUND_ID, topicId }),
    { headers: { 'Content-Type': 'application/json', ...csrfHeader() } },
  )
  submitTime.add(response.timings.duration)
  if (response.status === 201) {
    accepted.add(1)
  } else if (response.status === 409 && REFUSALS.includes(response.json('code'))) {
    refused.add(1)
  } else {
    fail(response)
  }
}

function fail(response) {
  failed.add(1)
  console.error(`${response.status} ${response.body}`)
}

function csrfHeader() {
  return { 'X-XSRF-TOKEN': http.cookieJar().cookiesForURL(BASE_URL)['XSRF-TOKEN'][0] }
}
