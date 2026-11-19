import { expect, it, vi } from 'vitest'
import { apiRequest } from '../services/apiClient.js'
import { getPublicOffers, getPublicProducts } from './publicService.js'

vi.mock('../services/apiClient.js', () => ({ apiRequest: vi.fn() }))

it('consulta la página pública de ofertas sin autenticación y admite cancelación', async () => {
  const signal = new AbortController().signal
  const page = { content: [], page: 2, size: 20, totalElements: 0, totalPages: 0 }
  apiRequest.mockResolvedValueOnce(page)
  await expect(getPublicOffers(2, 20, { signal })).resolves.toEqual(page)
  expect(apiRequest).toHaveBeenCalledWith('/api/public/offers?page=2&size=20', { retryAuth: false, signal })
})

it('envía juntas las tres cabeceras solo para una acción de búsqueda', () => {
  const signal = new AbortController().signal
  const action = { id: 'acción', occurredAt: '2026-11-18T13:00:00.123Z', sessionRef: 'sesión' }
  getPublicProducts({ q: 'cemento blanco' }, { signal, searchAction: action })
  expect(apiRequest).toHaveBeenLastCalledWith('/api/public/products?page=0&size=20&q=cemento+blanco', {
    retryAuth: false, signal,
    headers: { 'X-Metrics-Search-Id': action.id, 'X-Metrics-Occurred-At': action.occurredAt, 'X-Metrics-Session': action.sessionRef },
  })
  getPublicProducts({ q: 'cemento blanco', page: 1 }, { signal })
  expect(apiRequest).toHaveBeenLastCalledWith('/api/public/products?page=1&size=20&q=cemento+blanco', { retryAuth: false, signal })
})
