import { deliver, isTransient, metricsService, WINDOW, withAttempt, ATTEMPT_TIMEOUT } from './metricsService.js'

const STORAGE_KEY = 'glg-metrics-session'
const INACTIVITY = 30 * 60_000
const RETENTION = 40 * 60_000
const ACTIVITY_INTERVAL = 15_000
const iso = (at) => new Date(at).toISOString()

export function createMetricsSession(transport = metricsService) {
  let storage
  let supported
  let disabled = false
  let verifiedRef
  let currentResolution
  let activityTimer
  let offset = 0
  let clockAnchor
  let resync = false

  function read() {
    return JSON.parse(storage.getItem(STORAGE_KEY)) ?? {}
  }

  function write(state) {
    storage.setItem(STORAGE_KEY, JSON.stringify(state))
  }

  function available() {
    if (disabled) return false
    if (supported != null) return supported
    try {
      if (!globalThis.isSecureContext || !navigator.locks?.request || !crypto.randomUUID) return (supported = false)
      storage = localStorage
      const probe = `${STORAGE_KEY}-probe-${crypto.randomUUID()}`
      storage.setItem(probe, probe)
      const usable = storage.getItem(probe) === probe
      storage.removeItem(probe)
      const state = read()
      offset = Number.isFinite(state.offset) ? state.offset : 0
      return (supported = usable)
    } catch {
      return (supported = false)
    }
  }

  function sample() {
    if (!available()) return null
    const tick = performance.now()
    const wall = Date.now()
    clockAnchor ??= { tick, wall }
    const monotonicWall = clockAnchor.wall + tick - clockAnchor.tick
    if (Math.abs(wall - monotonicWall) > 30_000) {
      offset += monotonicWall - wall
      clockAnchor = { tick, wall }
      resync = true
      return null
    }
    return { at: Math.trunc(monotonicWall + offset), deadline: tick + WINDOW }
  }

  function now() {
    return clockAnchor.wall + performance.now() - clockAnchor.tick + offset
  }

  function calibrate(state, stamp) {
    const server = Date.parse(stamp)
    if (!Number.isFinite(server)) return
    offset += server - now()
    state.offset = Math.round(now() - Date.now())
    resync = false
  }

  async function locked(callback, signal) {
    const controller = new AbortController()
    const cancel = () => controller.abort(signal.reason)
    signal?.throwIfAborted()
    signal?.addEventListener('abort', cancel, { once: true })
    const timer = setTimeout(() => controller.abort(new DOMException('Bloqueo ocupado.', 'AbortError')), 2_000)
    try {
      return await navigator.locks.request(STORAGE_KEY, { signal: controller.signal }, () => {
        clearTimeout(timer)
        signal?.throwIfAborted()
        return callback()
      })
    } finally {
      clearTimeout(timer)
      signal?.removeEventListener('abort', cancel)
    }
  }

  function stop(state) {
    disabled = true
    verifiedRef = null
    clearTimeout(activityTimer)
    delete state.pending
    delete state.active
    delete state.activity
    write(state)
    return null
  }

  function expired(state) {
    verifiedRef = null
    delete state.active
    delete state.activity
    write(state)
  }

  function scheduleActivity(state) {
    clearTimeout(activityTimer)
    if (disabled || !state.activity) return
    const remaining = state.activity.at + WINDOW - now()
    const delay = Math.max(0, (state.nextActivity ?? 0) - now())
    if (delay >= remaining) return
    activityTimer = setTimeout(() => {
      void withAttempt((signal) => locked(async () => {
        if (disabled) return
        const latest = read()
        try { await flushActivity(latest, signal) }
        finally { scheduleActivity(latest) }
      }, signal), ATTEMPT_TIMEOUT).catch(() => {})
    }, delay)
  }

  async function flushActivity(state, signal) {
    const pending = state.activity
    if (!pending) return
    const instant = now()
    if (instant >= pending.at + WINDOW || pending.ref !== state.active?.ref) {
      delete state.activity
      write(state)
      return
    }
    if (instant < state.nextActivity) return
    state.nextActivity = instant + ACTIVITY_INTERVAL
    write(state)
    try {
      await transport.touch({ sessionRef: pending.ref, activityAt: iso(pending.at) }, signal)
      state.active.acceptedAt = Math.max(state.active.acceptedAt, pending.at)
      delete state.activity
    } catch (error) {
      if (error.code === 'METRICS_COOKIE_UNAVAILABLE') return stop(state)
      if (error.code === 'METRICS_SESSION_EXPIRED') return expired(state)
      if (error.retryAfter != null) state.nextActivity = Math.max(state.nextActivity, now() + error.retryAfter * 1_000)
      if (!signal.aborted && !isTransient(error)) delete state.activity
      throw error
    } finally {
      write(state)
    }
  }

  async function completeResolution(state, signal) {
    const pending = state.pending
    let response
    try {
      if (!pending.ref) {
        response = await transport.resolve({ bootstrapId: pending.id, activityAt: iso(pending.at) }, signal)
        signal.throwIfAborted()
        if (response?.status === 'DISABLED') return stop(state)
        if (response?.status === 'PENDING' && response.sessionRef) {
          calibrate(state, response.serverNow)
          pending.ref = response.sessionRef
          write(state)
        }
      }
      if (pending.ref) {
        response = await transport.confirm({ sessionRef: pending.ref, activityAt: iso(pending.at) }, signal)
        signal.throwIfAborted()
        if (response?.status === 'DISABLED') return stop(state)
      }
    } catch (error) {
      if (signal.aborted) throw error
      if (error.code === 'METRICS_COOKIE_UNAVAILABLE' || error.code === 'CSRF_TOKEN_INVALID') return stop(state)
      if (!isTransient(error)) {
        if (error.status === 400) calibrate(state, error.data?.timestamp)
        delete state.pending
        write(state)
      }
      throw error
    }

    const acceptedAt = Date.parse(response?.lastActivityAt)
    if (response?.status !== 'ACTIVE' || !response.sessionRef || !Number.isFinite(acceptedAt)) {
      throw new Error('Respuesta de sesión inválida.')
    }
    calibrate(state, response.serverNow)
    const old = state.active
    const same = old?.ref === response.sessionRef
    state.active = {
      ref: response.sessionRef,
      startedAt: same ? old.startedAt : Math.min(pending.at, acceptedAt),
      acceptedAt,
      lastAt: same ? Math.max(old.lastAt, acceptedAt, pending.at) : Math.max(pending.at, acceptedAt),
      renewedAt: now(),
    }
    if (!same || state.activity?.at <= acceptedAt) delete state.activity
    delete state.pending
    write(state)
    verifiedRef = state.active.ref
    return state.active
  }

  async function verify(state, at, signal) {
    const ref = state.active.ref
    try {
      const response = await transport.confirm({ sessionRef: ref, activityAt: iso(at) }, signal)
      signal.throwIfAborted()
      if (response?.status === 'DISABLED') return stop(state)
      if (response?.status !== 'ACTIVE' || response.sessionRef !== ref) return null
      calibrate(state, response.serverNow)
      const acceptedAt = Date.parse(response.lastActivityAt)
      if (Number.isFinite(acceptedAt)) {
        state.active.acceptedAt = acceptedAt
        state.active.lastAt = Math.max(state.active.lastAt, acceptedAt)
      }
      write(state)
      verifiedRef = ref
      return state.active
    } catch (error) {
      if (error.code === 'METRICS_COOKIE_UNAVAILABLE' || error.code === 'CSRF_TOKEN_INVALID') return stop(state)
      if (error.code === 'METRICS_SESSION_EXPIRED') return expired(state)
      if (error.status === 400) {
        calibrate(state, error.data?.timestamp)
        write(state)
      }
      throw error
    }
  }

  function canUse(active, at) {
    return active && at >= active.startedAt && at < active.lastAt + INACTIVITY
  }

  async function resolveAt({ at }, signal) {
    if (disabled || now() >= at + WINDOW) return null
    const state = read()
    if (state.pending && now() >= state.pending.at + WINDOW) {
      delete state.pending
      write(state)
    }
    if (state.active && now() >= state.active.lastAt + RETENTION) expired(state)
    if (state.pending) {
      await completeResolution(state, signal)
      if (disabled) return null
    }

    if (state.active && at >= state.active.acceptedAt + INACTIVITY && state.activity) {
      await flushActivity(state, signal)
      if (disabled) return null
      // The earlier interaction must get its chance before a request can rotate the cookie.
      if (state.activity) throw { status: 429, retryAfter: Math.max(0, (state.nextActivity - now()) / 1_000) }
    }
    if (state.active && at < state.active.startedAt) return null
    if (!canUse(state.active, at) || at >= state.active.acceptedAt + INACTIVITY
      || now() >= state.active.renewedAt + WINDOW) {
      state.pending = { id: crypto.randomUUID(), at }
      write(state)
      return completeResolution(state, signal)
    }
    if ((verifiedRef !== state.active.ref || resync) && !await verify(state, at, signal)) {
      if (disabled || state.active) return null
      state.pending = { id: crypto.randomUUID(), at }
      write(state)
      return completeResolution(state, signal)
    }

    const active = state.active
    if (at > active.lastAt) {
      active.lastAt = at
      state.activity = { ref: active.ref, at }
      write(state)
    }
    scheduleActivity(state)
    return active
  }

  function resolveSession(action = sample()) {
    if (!action || disabled) return Promise.resolve(null)
    currentResolution = deliver((signal) => locked(() => resolveAt(action, signal), signal), {
      deadline: action.deadline,
    }).catch(() => null)
    return currentResolution
  }

  function confirmedAt(at) {
    if (!available() || !verifiedRef || resync) return null
    try {
      const state = read()
      return !state.pending && state.active?.ref === verifiedRef && canUse(state.active, at)
        && at < state.active.acceptedAt + INACTIVITY ? verifiedRef : null
    } catch {
      disabled = true
      return null
    }
  }

  return {
    sample,
    resolveSession,
    touchActivity: resolveSession,
    confirmedAt,
    viewSession(action) {
      const confirmed = confirmedAt(action.at)
      if (confirmed) return Promise.resolve(confirmed)
      return currentResolution?.then((active) => canUse(active, action.at) ? active.ref : null)
    },
    pagehide() {
      if (!available() || !clockAnchor) return
      clearTimeout(activityTimer)
      void navigator.locks.request(STORAGE_KEY, { ifAvailable: true }, (lock) => {
        if (!lock) return
        const state = read()
        const pending = state.activity
        const instant = now()
        if (!pending || pending.ref !== verifiedRef || instant >= pending.at + WINDOW || instant < state.nextActivity) return
        const request = transport.keepalive({ sessionRef: pending.ref, activityAt: iso(pending.at) })
        if (!request) return
        state.nextActivity = instant + ACTIVITY_INTERVAL
        write(state)
        void request.then((response) => {
          if (!response.ok) return
          return navigator.locks.request(STORAGE_KEY, { ifAvailable: true }, (lock) => {
            if (!lock) return
            const latest = read()
            if (latest.active?.ref !== pending.ref) return
            latest.active.acceptedAt = Math.max(latest.active.acceptedAt, pending.at)
            if (latest.activity?.at === pending.at) delete latest.activity
            write(latest)
          })
        }).catch(() => {})
      }).catch(() => {})
    },
  }
}
