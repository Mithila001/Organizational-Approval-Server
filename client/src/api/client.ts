import axios from 'axios'

export const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api/v1',
  timeout: 20_000,
  withCredentials: true,
  headers: { Accept: 'application/json, application/problem+json' },
})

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
    if (data && typeof data === 'object') {
      return { ...data, status: error.response?.status }
    }
    return {
      status: error.response?.status,
      detail: error.response ? 'The request could not be completed.' : 'Unable to reach the server.',
    }
  }
  return { detail: 'An unexpected error occurred.' }
}

// Auth interceptors are intentionally deferred. The development preview never calls this client.
