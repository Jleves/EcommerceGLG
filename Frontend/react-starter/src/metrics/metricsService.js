import { apiRequest, readCsrfToken } from '../services/apiClient.js'
import { ApiClientError } from '../services/ApiClientError.js'
import { ENDPOINTS } from '../services/endpoints.js'

export const WINDOW = 300_000
export const ATTEMPT_TIMEOUT = 5_000
const reportLists = ['hours', 'weekdays', 'searches', 'emptySearches', 'products', 'categories', 'subcategories']

function post(endpoint, body, signal, expectedStatus) {
  return apiRequest(endpoint, { method: 'POST', body, signal, expectedStatus, retryAuth: false })
}

export const metricsService = {
  async getSummary({ from, to, categoryId, subcategoryId } = {}, { signal } = {}) {
    const query = new URLSearchParams()
    if (from != null) query.set('from', from)
    if (to != null) query.set('to', to)
    if (categoryId != null) query.set('categoryId', categoryId)
    if (subcategoryId != null) query.set('subcategoryId', subcategoryId)
    const params = query.toString()
    const endpoint = params ? `${ENDPOINTS.ADMIN.METRICS_SUMMARY}?${params}` : ENDPOINTS.ADMIN.METRICS_SUMMARY
    const summary = await apiRequest(endpoint, { signal, expectedStatus: 200, responseType: 'json' })
    if (!summary?.requestedRange || !summary.totals || !reportLists.every((key) => Array.isArray(summary[key]))) {
      throw new ApiClientError({ fallbackMessage: 'No se pudo leer el reporte de métricas.' })
    }
    return summary
  },
  resolve: (body, signal) => post(ENDPOINTS.PUBLIC.METRICS_SESSION, body, signal, 200),
  confirm: (body, signal) => post(ENDPOINTS.PUBLIC.METRICS_CONFIRM, body, signal, 200),
  touch: (body, signal) => post(ENDPOINTS.PUBLIC.METRICS_ACTIVITY, body, signal, 204),
  sendEvent: (event, { signal }) => post(ENDPOINTS.PUBLIC.METRICS_EVENTS, event, signal, 204),
  keepalive(body) {
    const token = readCsrfToken()
    if (!token) return
    return fetch(ENDPOINTS.PUBLIC.METRICS_ACTIVITY, {
      method: 'POST',
      body: JSON.stringify(body),
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
      credentials: 'include',
      keepalive: true,
    })
  },
}

export function isTransient(error) {
  const status = error?.status
  return error?.name === 'TimeoutError' || status === 0 || status === 408 || status === 429 || status >= 500
}

export function withAttempt(operation, timeout, signal) {
  if (signal?.aborted) return Promise.reject(signal.reason)
  const controller = new AbortController()
  let timer
  let cancel
  const interrupted = new Promise((_, reject) => {
    cancel = () => {
      const reason = signal?.aborted ? signal.reason : new DOMException('Tiempo de espera agotado.', 'TimeoutError')
      reject(reason)
      controller.abort()
    }
    signal?.addEventListener('abort', cancel, { once: true })
    timer = setTimeout(cancel, timeout)
  })
  const request = Promise.resolve().then(() => {
    controller.signal.throwIfAborted()
    return operation(controller.signal)
  })
  return Promise.race([request, interrupted]).finally(() => {
    clearTimeout(timer)
    signal?.removeEventListener('abort', cancel)
  })
}

export async function deliver(operation, { deadline, timeout = ATTEMPT_TIMEOUT, signal }) {
  for (let retry = 0; ; retry += 1) {
    signal?.throwIfAborted()
    const remaining = deadline - performance.now()
    if (remaining <= 0) throw new DOMException('Ventana de entrega agotada.', 'TimeoutError')
    try {
      return await withAttempt(operation, Math.min(timeout, remaining), signal)
    } catch (error) {
      if (signal?.aborted || !isTransient(error)) throw error
      const backoff = Math.min(30_000, 1_000 * 2 ** retry) * (1 + Math.random() * 0.2)
      const delay = Math.max(backoff, (error.retryAfter ?? 0) * 1_000)
      if (performance.now() + delay >= deadline) throw error
      await new Promise((resolve, reject) => {
        const timer = setTimeout(() => {
          signal?.removeEventListener('abort', abort)
          resolve()
        }, delay)
        function abort() {
          clearTimeout(timer)
          reject(signal.reason)
        }
        signal?.addEventListener('abort', abort, { once: true })
      })
    }
  }
}
