import axios from 'axios'
import type { CreateAxiosDefaults } from 'axios'

const baseURL = import.meta.env.VITE_API_BASE_URL || '/api/v1'
// Development defaults to an offline preview; production can never select it.
export const isMockMode = import.meta.env.DEV && import.meta.env.VITE_DEV_PREVIEW !== 'false'
const config: CreateAxiosDefaults = {
  baseURL, timeout: 30_000, withCredentials: !isMockMode,
  headers: { Accept: 'application/json, application/problem+json' },
  adapter: import.meta.env.DEV && import.meta.env.VITE_DEV_PREVIEW !== 'false'
    ? async request => (await import('../dev/mockApi')).mockAdapter(request)
    : undefined,
}
export const api = axios.create(config)
export const authTransport = axios.create(config)

export interface ApiProblem {
  type?: string
  title?: string
  status?: number
  detail?: string
  code?: string
  instance?: string
  errors?: Record<string, string | string[]>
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
  if (problem.status === 409) return (problem.detail || 'The record has changed.') + ' Reload and review before retrying.'
  return problem.detail || problem.title || 'The request could not be completed.'
}
