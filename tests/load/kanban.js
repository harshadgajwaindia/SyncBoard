import http from 'k6/http'
import { check, sleep } from 'k6'

const baseUrl = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '')
const token = __ENV.JWT_TOKEN
const boardId = __ENV.BOARD_ID

export const options = {
  stages: [
    { duration: '30s', target: 10 },
    { duration: '1m', target: 10 },
    { duration: '30s', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.02'],
    http_req_duration: ['p(95)<1000'],
  },
}

export default function () {
  const headers = token ? { Authorization: `Bearer ${token}` } : {}
  const health = http.get(`${baseUrl}/actuator/health`, { headers })
  check(health, { 'health endpoint responds successfully': (response) => response.status === 200 })

  if (token && boardId) {
    const board = http.get(`${baseUrl}/api/boards/${boardId}/kanban`, { headers })
    check(board, { 'Kanban board is readable': (response) => response.status === 200 })
  }
  sleep(1)
}
