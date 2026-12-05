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

export interface ApiProblem {
  type?: string
  title?: string
  status?: number
  detail?: string
  code?: string
  instance?: string
  requestId?: string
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
  const message = problem.detail || problem.title || 'The request could not be completed.'
  return problem.code === 'INTERNAL_ERROR' && problem.requestId
    ? `${message} Reference ID: ${problem.requestId}`
    : message
}
