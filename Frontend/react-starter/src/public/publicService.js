import { apiRequest } from '../services/apiClient.js'
import { ENDPOINTS } from '../services/endpoints.js'

const publicOptions = { retryAuth: false }

export function getPublicCatalog({ signal } = {}) {
  return apiRequest(ENDPOINTS.PUBLIC.CATALOG, { ...publicOptions, signal })
}

export function getPublicProducts(params = {}, { signal, searchAction } = {}) {
  const query = new URLSearchParams()
  query.set('page', String(params.page ?? 0))
  query.set('size', String(params.size ?? 20))
  if (params.q) query.set('q', params.q)
  if (params.categoriaId) query.set('categoriaId', params.categoriaId)
  if (params.subcategoriaId) query.set('subcategoriaId', params.subcategoriaId)
  if (params.marca) query.set('marca', params.marca)
  for (const attribute of params.atributos ?? []) query.append('atributo', attribute)
  const headers = searchAction && {
    'X-Metrics-Search-Id': searchAction.id,
    'X-Metrics-Occurred-At': searchAction.occurredAt,
    'X-Metrics-Session': searchAction.sessionRef,
  }
  return apiRequest(`${ENDPOINTS.PUBLIC.PRODUCTS}?${query}`, { ...publicOptions, signal, ...(headers && { headers }) })
}

export function getPublicOffers(page = 0, size = 20, { signal } = {}) {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  return apiRequest(`${ENDPOINTS.PUBLIC.OFFERS}?${query}`, { ...publicOptions, signal })
}

export function getPublicCombos(page = 0, size = 20, { signal } = {}) {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  return apiRequest(`${ENDPOINTS.PUBLIC.COMBOS}?${query}`, { ...publicOptions, signal })
}

export function getPublicCombo(id, { signal } = {}) {
  return apiRequest(ENDPOINTS.PUBLIC.COMBO(id), { ...publicOptions, signal })
}

export function getPublicProduct(id, { signal } = {}) {
  return apiRequest(ENDPOINTS.PUBLIC.PRODUCT(id), { ...publicOptions, signal })
}

export function getRelatedProducts(id, { signal } = {}) {
  return apiRequest(ENDPOINTS.PUBLIC.RELATED(id), { ...publicOptions, signal })
}

export function subscribe(channel, contact, consent) {
  return apiRequest(ENDPOINTS.PUBLIC.SUBSCRIPTIONS, {
    ...publicOptions,
    method: 'POST',
    body: { channel, contact, consent },
    expectedStatus: 204,
  })
}
