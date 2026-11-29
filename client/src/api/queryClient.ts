import { QueryClient } from '@tanstack/react-query'
import { getApiProblem } from './client'

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 15_000,
      retry: (failureCount, error) => {
        const status = getApiProblem(error).status
        return failureCount < 1 && (status === undefined || status >= 500)
      },
    },
    mutations: { retry: false },
  },
})
