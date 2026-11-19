import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMetricsSession } from './metricsSession.js'
import { ApiClientError } from '../services/ApiClientError.js'

const cut = 30 * 60_000
const at = (time = Date.now()) => new Date(time).toISOString()
const rejected = (code, status = 409) => new ApiClientError({ status, data: { code } })

function locks() {
  let tail = Promise.resolve()
  return {
    request: vi.fn((name, { signal }, work) => {
      expect(name).toBe('glg-metrics-session')
      const next = tail.then(() => {
        signal?.throwIfAborted()
        return work({})
      })
      tail = next.catch(() => {})
      return next
    }),
  }
}

function backend() {
  const bootstraps = new Map()
  let session
  let cookieAllowed = true
  let starts = 0
  const response = () => ({
    sessionRef: session.ref, status: session.active ? 'ACTIVE' : 'PENDING',
    serverNow: at(), lastActivityAt: at(session.lastAt), expiresAt: at(session.lastAt + cut),
  })
  const resolve = vi.fn(async ({ bootstrapId, activityAt }) => {
    const time = Date.parse(activityAt)
    if (session?.active && time < session.lastAt + cut) session.lastAt = Math.max(session.lastAt, time)
    else {
      if (!bootstraps.has(bootstrapId)) bootstraps.set(bootstrapId, { ref: crypto.randomUUID(), lastAt: time, active: false })
      session = bootstraps.get(bootstrapId)
    }
    return response()
  })
  const confirm = vi.fn(async ({ sessionRef, activityAt }) => {
    if (!cookieAllowed || sessionRef !== session?.ref) throw rejected('METRICS_COOKIE_UNAVAILABLE')
    if (Date.parse(activityAt) >= session.lastAt + cut) throw rejected('METRICS_SESSION_EXPIRED')
    if (!session.active) {
      starts += 1
      session.active = true
    }
    return response()
  })
  const touch = vi.fn(async ({ sessionRef, activityAt }) => {
    expect(sessionRef).toBe(session.ref)
    session.lastAt = Math.max(session.lastAt, Date.parse(activityAt))
  })
  return {
    resolve, confirm, touch, keepalive: vi.fn(),
    blockCookie() { cookieAllowed = false },
    starts: () => starts,
  }
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date', 'performance', 'setTimeout', 'clearTimeout'] })
  vi.setSystemTime(new Date('2026-11-18T13:00:00.000Z'))
  vi.stubGlobal('isSecureContext', true)
  Object.defineProperty(navigator, 'locks', { configurable: true, value: locks() })
  localStorage.clear()
})

afterEach(() => {
  delete navigator.locks
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('sesión pública coordinada', () => {
  it('confirma una sola sesión para dos pestañas y verifica la cookie al reabrir', async () => {
    const transport = backend()
    const [first, second] = await Promise.all([
      createMetricsSession(transport).resolveSession(),
      createMetricsSession(transport).resolveSession(),
    ])
    expect(second.ref).toBe(first.ref)
    const reopened = createMetricsSession(transport)
    expect(reopened.confirmedAt(Date.now())).toBeNull()
    expect((await reopened.resolveSession()).ref).toBe(first.ref)
    expect(transport.resolve).toHaveBeenCalledTimes(1)
    expect(transport.confirm).toHaveBeenCalledTimes(3)
    expect(transport.starts()).toBe(1)
  })

  it('recupera bootstrap y confirmación con la identidad original después de perder respuestas', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0)
    const transport = backend()
    const resolve = transport.resolve.getMockImplementation()
    const confirm = transport.confirm.getMockImplementation()
    transport.resolve.mockImplementationOnce(async (...args) => {
      await resolve(...args)
      throw new ApiClientError()
    })
    transport.confirm.mockImplementationOnce(async (...args) => {
      await confirm(...args)
      throw new ApiClientError()
    })
    const initial = createMetricsSession(transport).resolveSession()
    await vi.advanceTimersByTimeAsync(3_005)
    expect((await initial).ref).toBeTruthy()
    expect(transport.resolve.mock.calls[0][0]).toEqual(transport.resolve.mock.calls[1][0])
    expect(transport.confirm.mock.calls[0][0]).toEqual(transport.confirm.mock.calls[1][0])
    expect(transport.starts()).toBe(1)
    expect(JSON.parse(localStorage.getItem('glg-metrics-session')).pending).toBeUndefined()
    vi.restoreAllMocks()
  })

  it.each([[cut - 1, 1], [cut, 2]])('aplica el corte exacto en %i ms sin renovar por temporizador', async (elapsed, starts) => {
    const transport = backend()
    const client = createMetricsSession(transport)
    const first = await client.resolveSession()
    await vi.advanceTimersByTimeAsync(elapsed)
    expect(transport.resolve).toHaveBeenCalledTimes(1)
    expect(transport.touch).not.toHaveBeenCalled()
    const next = await client.resolveSession()
    expect(next.ref === first.ref).toBe(starts === 1)
    expect(transport.starts()).toBe(starts)
  })

  it('entrega la actividad real anterior al corte cuando se recupera la conexión', async () => {
    const transport = backend()
    const client = createMetricsSession(transport)
    const first = await client.resolveSession()
    const start = Date.now()
    const resolve = transport.resolve.getMockImplementation()
    transport.resolve.mockImplementation(async (body) => {
      if (Date.now() < start + cut + 5_000) throw new ApiClientError()
      return resolve(body)
    })
    await vi.advanceTimersByTimeAsync(cut - 5_000)
    const earlier = client.touchActivity()
    await vi.advanceTimersByTimeAsync(15_000)
    expect((await client.resolveSession()).ref).toBe(first.ref)
    await vi.advanceTimersByTimeAsync(30_000)
    await earlier
    expect(transport.starts()).toBe(1)
    expect(transport.resolve.mock.calls.slice(1).every(([body]) => body.activityAt === at(start + cut - 5_000))).toBe(true)
  })

  it('agrupa actividad de dos pestañas y usa el instante de interacción al vaciar', async () => {
    const transport = backend()
    const first = createMetricsSession(transport)
    const second = createMetricsSession(transport)
    await first.resolveSession()
    await vi.advanceTimersByTimeAsync(1_000)
    await second.resolveSession()
    await vi.advanceTimersByTimeAsync(1_000)
    await first.touchActivity()
    await vi.advanceTimersByTimeAsync(1_000)
    const latest = at()
    await second.touchActivity()
    await vi.advanceTimersByTimeAsync(20_000)
    expect(transport.touch.mock.calls.map(([body]) => body.activityAt)).toEqual([
      at(Date.now() - 22_000), latest,
    ])
  })

  it('descarta la acción de tiempo incierto y recalibra la siguiente sin renovar la cookie', async () => {
    const transport = backend()
    const client = createMetricsSession(transport)
    const original = await client.resolveSession()
    vi.setSystemTime(Date.now() + 3_600_000)
    expect(await client.touchActivity()).toBeNull()
    await vi.advanceTimersByTimeAsync(1)
    // The fake server clock is independent of the client wall-clock jump.
    const confirm = transport.confirm.getMockImplementation()
    transport.confirm.mockImplementation(async (body) => ({
      ...await confirm(body), serverNow: at(Date.now() - 3_600_000),
    }))
    expect((await client.touchActivity()).ref).toBe(original.ref)
    expect(transport.confirm.mock.lastCall[0].activityAt).toBe(at(Date.now() - 3_600_000))
    expect(transport.resolve).toHaveBeenCalledTimes(1)
  })

  it('calibra futuros instantes con el timestamp del 400 sin repetir la acción rechazada', async () => {
    const transport = backend()
    const resolve = transport.resolve.getMockImplementation()
    transport.resolve.mockImplementationOnce(async () => {
      throw new ApiClientError({ status: 400, data: { timestamp: at(Date.now() - 60_000) } })
    })
    const session = createMetricsSession(transport)
    expect(await session.resolveSession()).toBeNull()
    expect(transport.resolve).toHaveBeenCalledTimes(1)
    transport.resolve.mockImplementation(async (body) => {
      expect(body.activityAt).toBe(at(Date.now() - 60_000))
      return { ...await resolve(body), serverNow: at(Date.now() - 60_000) }
    })
    expect(await session.resolveSession()).toBeTruthy()
    expect(transport.resolve.mock.calls[0][0].bootstrapId).not.toBe(transport.resolve.mock.calls[1][0].bootstrapId)
  })

  it('se inhabilita en esa carga cuando falla la confirmación de cookie', async () => {
    const transport = backend()
    transport.blockCookie()
    const session = createMetricsSession(transport)
    expect(await session.resolveSession()).toBeNull()
    expect(await session.resolveSession()).toBeNull()
    expect(transport.resolve).toHaveBeenCalledTimes(1)
    expect(transport.starts()).toBe(0)
  })

  it('omite la captura sin Web Locks o con almacenamiento no escribible', async () => {
    const transport = backend()
    delete navigator.locks
    expect(await createMetricsSession(transport).resolveSession()).toBeNull()
    Object.defineProperty(navigator, 'locks', { configurable: true, value: locks() })
    const blocked = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('Bloqueado') })
    try {
      expect(await createMetricsSession(transport).resolveSession()).toBeNull()
      expect(transport.resolve).not.toHaveBeenCalled()
    } finally {
      blocked.mockRestore()
    }
  })

  it('abandona el bloqueo ocupado a los dos segundos sin iniciar otro bootstrap', async () => {
    navigator.locks.request.mockImplementation((_name, { signal }) => new Promise((_, reject) => {
      signal.addEventListener('abort', () => reject(signal.reason), { once: true })
    }))
    const transport = backend()
    const pending = createMetricsSession(transport).resolveSession()
    await vi.advanceTimersByTimeAsync(2_000)
    expect(await pending).toBeNull()
    expect(transport.resolve).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(10_000)
    expect(navigator.locks.request).toHaveBeenCalledTimes(1)
  })
})
