import axios from 'axios'
import type { CreateAxiosDefaults } from 'axios'

const baseURL = import.meta.env.VITE_API_BASE_URL || '/api/v1'
// The former offline tree/HR preview is incompatible with the current API.
export const isMockMode: boolean = false
const config: CreateAxiosDefaults = {
  baseURL, timeout: 30_000, withCredentials: !isMockMode,
  // The auth flow sends Spring's masked JSON token explicitly.
  withXSRFToken: false,
  headers: { Accept: 'application/json, application/problem+json' },
}
export const api = axios.create(config)
export const authTransport = axios.create(config)

for (const transport of [api, authTransport]) {
  transport.interceptors.response.use(response => response, async error => {
    const data = error?.response?.data
    const contentType = error?.response?.headers?.['content-type'] || ''
    if (data instanceof Blob && data.size <= 65536 && contentType.includes('application/problem+json')) {
      try { error.response.data = JSON.parse(await data.text()) } catch { /* Keep the generic fallback. */ }
    }
    return Promise.reject(error)
  })
}

export interface ApiIssue { field?: string; code: string; detail: string }

export interface ApiProblem {
  type?: string
  title?: string
  status?: number
  detail?: string
  code?: string
  instance?: string
  requestId?: string
  errors?: ApiIssue[]
  diagnostics?: unknown
}

export function getApiProblem(error: unknown): ApiProblem {
  if (axios.isAxiosError<ApiProblem>(error)) {
    const data = error.response?.data
    if (data && typeof data === 'object' && !(data instanceof Blob)) return { ...data, status: error.response?.status }
    return { status: error.response?.status, detail: error.response ? 'The request could not be completed.' : 'Unable to reach the server.' }
  }
  return { detail: error instanceof Error ? error.message : 'An unexpected error occurred.' }
}

export function errorMessage(error: unknown): string {
  const problem = getApiProblem(error)
  const message = problem.detail || problem.title || 'The request could not be completed.'
  if (problem.code && ['STALE_VERSION', 'STALE_WORKFLOW', 'STALE_REVISION', 'TASK_ALREADY_COMPLETED'].includes(problem.code))
    return `${message} Reload and review before retrying.`
  return (problem.status || 0) >= 500 && problem.requestId
    ? `${message} Reference ID: ${problem.requestId}`
    : message
}

export function fieldProblem(error: unknown, field: string): string | undefined {
  const issues = getApiProblem(error).errors
  if (!Array.isArray(issues)) return undefined
  const messages = issues.filter(issue => issue && issue.field === field && typeof issue.detail === 'string').map(issue => issue.detail)
  return messages.length ? messages.join(' ') : undefined
}
