import { MutationCache, QueryClient } from '@tanstack/react-query'
import { toast } from '../components/toastStore'
import { getApiProblem } from './client'

export const queryClient = new QueryClient({
  mutationCache: new MutationCache({
    onSuccess: (_data, _variables, _context, mutation) => {
      const message = mutation.meta?.successMessage
      if (typeof message === 'string') toast.success(message)
    },
    onError: (_error, _variables, _context, mutation) => {
      if (mutation.meta?.successMessage) toast.error('Action not completed', 'Review the error in the current form.')
    },
  }),
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      // Explicit invalidation after writes remains enabled; avoid refetch bursts on tab focus.
      refetchOnWindowFocus: false,
      retry: (failureCount, error) => {
        const status = getApiProblem(error).status
        return failureCount < 1 && (status === undefined || status >= 500)
      },
    },
    mutations: { retry: false },
  },
})
