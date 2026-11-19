import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createMetricsQueue } from './metricsQueue.js'
import { deliver, WINDOW } from './metricsService.js'
import { ApiClientError } from '../services/ApiClientError.js'

const item = (eventId, sessionRef = 'original') => ({
  session: Promise.resolve(sessionRef),
  deadline: performance.now() + WINDOW,
  payload: { eventId, occurredAt: '2026-11-18T13:00:00.100Z', type: 'PRODUCT_VIEW', productId: 12 },
})

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['performance', 'setTimeout', 'clearTimeout'] })
  vi.spyOn(Math, 'random').mockReturnValue(0)
})
afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

it('reintenta la misma carga, respeta Retry-After y descarta 409 sin reasignar sesión', async () => {
  const send = vi.fn().mockRejectedValueOnce(new ApiClientError({ status: 429, retryAfter: 3 }))
    .mockRejectedValueOnce(new ApiClientError({ status: 503 }))
    .mockRejectedValueOnce(new ApiClientError({ status: 409 }))
    .mockResolvedValue(null)
  const queue = createMetricsQueue(send)
  queue.enqueue(item('anterior'))
  queue.enqueue(item('nueva', 'sucesora'))
  await vi.advanceTimersByTimeAsync(2_999)
  expect(send).toHaveBeenCalledTimes(1)
  await vi.advanceTimersByTimeAsync(1)
  expect(send).toHaveBeenCalledTimes(2)
  await vi.advanceTimersByTimeAsync(2_000)
  expect(send).toHaveBeenCalledTimes(4)
  expect(send.mock.calls.slice(0, 3).map(([body]) => body)).toEqual(Array(3).fill(send.mock.calls[0][0]))
  expect(send.mock.lastCall[0]).toMatchObject({ eventId: 'nueva', sessionRef: 'sucesora' })
})

it('acota cola, concurrencia, timeout y ventana de entrega', async () => {
  const times = []
  const send = vi.fn(() => {
    times.push(performance.now())
    return new Promise(() => {})
  })
  const queue = createMetricsQueue(send)
  for (let index = 0; index < 100; index += 1) expect(queue.enqueue(item(index))).toBe(true)
  expect(queue.enqueue(item('sobra'))).toBe(false)
  await vi.advanceTimersByTimeAsync(5_000)
  expect(send).toHaveBeenCalledTimes(1)
  expect(send.mock.calls[0][1].signal.aborted).toBe(true)
  await vi.advanceTimersByTimeAsync(WINDOW)
  const executed = send.mock.calls.length
  expect(executed).toBeGreaterThan(1)
  expect(times.every((time) => time < WINDOW)).toBe(true)
  expect(send.mock.calls.every(([, { signal }]) => signal.aborted)).toBe(true)
  await vi.advanceTimersByTimeAsync(10 * WINDOW)
  expect(send).toHaveBeenCalledTimes(executed)
  expect(queue.enqueue(item('libre'))).toBe(true)
  queue.clear()
})

it('pierde los eventos pendientes al cerrar y cancela una búsqueda reemplazada', async () => {
  const send = vi.fn().mockRejectedValue(new ApiClientError({ status: 503 }))
  const queue = createMetricsQueue(send)
  queue.enqueue(item('cierre'))
  await vi.advanceTimersByTimeAsync(0)
  queue.clear()
  await vi.advanceTimersByTimeAsync(WINDOW)
  expect(send).toHaveBeenCalledTimes(1)
  const controller = new AbortController()
  const search = vi.fn().mockRejectedValue(new ApiClientError({ status: 408 }))
  const pending = deliver(search, { deadline: performance.now() + WINDOW, timeout: 15_000, signal: controller.signal }).catch((error) => error)
  await vi.advanceTimersByTimeAsync(500)
  controller.abort()
  await vi.advanceTimersByTimeAsync(15_000)
  expect((await pending).name).toBe('AbortError')
  expect(search).toHaveBeenCalledTimes(1)
})
