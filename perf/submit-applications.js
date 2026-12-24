// The scenario of decision 0016: the first round is opened, and 300 students begin within 10 seconds. Each of them
// loads the list of topics, submits one to three applications, about 80 % of them for 20 popular topics, and loads
// the list again every 20 seconds, as the page does. It takes 5 minutes after the logins.
//   k6 run -e BATCH_ID=... -e ROUND_ID=... -e FIRST_TOPIC_ID=... perf/submit-applications.js
// Other times: -e SECONDS=... in all, -e START_SECONDS=... in which the students begin.
// perf/README.md describes the preparation and the check afterwards.
import http from 'k6/http'
import { sleep } from 'k6'
import exec from 'k6/execution'
import { Counter, Trend } from 'k6/metrics'
import { BASE_URL, csrfHeader, login, username } from './session.js'

const BATCH_ID = Number(__ENV.BATCH_ID)
const ROUND_ID = Number(__ENV.ROUND_ID)
const LOGIN_SECONDS = 30
const START_SECONDS = Number(__ENV.START_SECONDS || 10)
const SECONDS = Number(__ENV.SECONDS || 300)
const POLLING_SECONDS = 20
// Every fifth of the 300 topics is not open to all majors
const TOPICS = Array.from({ length: 300 }, (_, i) => Number(__ENV.FIRST_TOPIC_ID) + i).filter((id) => id % 5)
const POPULAR = TOPICS.slice(0, 20)
const OTHERS = TOPICS.slice(20)
// The refusal that the rules demand; everything else but 201 is a failure
const REFUSAL = 'APPLICATION_LIMIT_REACHED'

const submitTime = new Trend('submit_time', true)
const listTime = new Trend('list_time', true)
const accepted = new Counter('submit_accepted')
const refused = new Counter('submit_refused')
const failed = new Counter('failed')

export const options = {
  insecureSkipTLSVerify: true,
  scenarios: {
    students: {
      executor: 'per-vu-iterations',
      vus: 300,
      iterations: 1,
      maxDuration: `${SECONDS + 120}s`,
    },
  },
  thresholds: {
    failed: ['count==0'],
    submit_time: ['p(95)<2000'],
  },
}

export default function () {
  sleep((Math.random() * LOGIN_SECONDS) / 2)
  const name = username(exec.vu.idInTest)
  const response = login(name)
  if (response.status !== 200) {
    exec.test.abort(`Login of ${name} failed with ${response.status}`)
  }

  const opening = exec.scenario.startTime + LOGIN_SECONDS * 1000
  sleepUntil(opening + Math.random() * START_SECONDS * 1000)
  let nextList = Date.now()
  listTopics()
  const chosen = new Set()
  const count = 1 + Math.floor(Math.random() * 3)
  while (chosen.size < count) {
    const topics = Math.random() < 0.8 ? POPULAR : OTHERS
    chosen.add(topics[Math.floor(Math.random() * topics.length)])
  }
  chosen.forEach(submit)

  nextList += POLLING_SECONDS * 1000
  while (nextList < opening + SECONDS * 1000) {
    sleepUntil(nextList)
    listTopics()
    nextList += POLLING_SECONDS * 1000
  }
}

function sleepUntil(time) {
  sleep(Math.max(0, time - Date.now()) / 1000)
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
  } else if (response.status === 409 && response.json('code') === REFUSAL) {
    refused.add(1)
  } else {
    fail(response)
  }
}

function fail(response) {
  failed.add(1)
  console.error(`${response.status} ${response.body}`)
}
