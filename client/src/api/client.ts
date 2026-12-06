import axios from 'axios'
import type { CreateAxiosDefaults } from 'axios'
import type { Diagnostic } from '../features/current/contracts'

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
  diagnostics?: Diagnostic[]
  mode?: string
  policyRevision?: number
  version?: number
  fieldIds?: string[]
  issues?: { code: string; field?: string }[]
  checkpoint?: string
  checkpoints?: string[]
  edge?: string
  field?: string
  occupantId?: string
  signal?: string
}

export function getApiProblem(error: unknown): ApiProblem {
  if (axios.isAxiosError(error)) {
    const data = error.response?.data
    const status = error.response?.status
    const contentType = String(error.response?.headers?.['content-type'] || '')
    if (data && typeof data === 'object' && !(data instanceof Blob) && contentType.includes('application/problem+json')) {
      const result: ApiProblem = { status }
      for (const key of ['type','title','detail','code','instance','requestId','mode','checkpoint','edge','field','occupantId','signal'] as const) {
        if (typeof data[key] === 'string') result[key] = data[key]
      }
      for (const key of ['policyRevision','version'] as const) if (Number.isSafeInteger(data[key])) result[key] = data[key]
      for (const key of ['fieldIds','checkpoints'] as const) if (Array.isArray(data[key]) && data[key].every((value: unknown) => typeof value === 'string')) result[key] = data[key]
      if (Array.isArray(data.errors)) result.errors = data.errors.filter((issue: ApiIssue) => issue && typeof issue.code === 'string' && typeof issue.detail === 'string' && (issue.field === undefined || typeof issue.field === 'string'))
      if (Array.isArray(data.issues)) result.issues = data.issues.filter((issue: {code?: unknown; field?: unknown}) => issue && typeof issue.code === 'string' && (issue.field === undefined || typeof issue.field === 'string'))
      if (Array.isArray(data.diagnostics)) result.diagnostics = data.diagnostics.filter((item: Diagnostic) => item && typeof item.code === 'string' && typeof item.title === 'string' && typeof item.explanation === 'string' && typeof item.severity === 'string' && Array.isArray(item.targets) && item.targets.every(target => target && typeof target.type === 'string' && [target.key,target.signal,target.occupantId].every(value => value == null || typeof value === 'string')))
      return result
    }
    return { status, detail: error.response ? 'The request could not be completed.' : error.code === 'ECONNABORTED' ? 'The request timed out.' : 'Unable to reach the server.' }
  }
  return { detail: error instanceof LocalError ? error.message : 'An unexpected error occurred.' }
}

export class LocalError extends Error {}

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
