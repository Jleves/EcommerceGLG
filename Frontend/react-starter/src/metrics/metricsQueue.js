import { deliver, withAttempt } from './metricsService.js'

export function createMetricsQueue(sendEvent) {
  const entries = []
  let controller = new AbortController()
  let flushing = false

  async function flush() {
    if (flushing) return
    flushing = true
    try {
      while (entries.length) {
        const entry = entries[0]
        const signal = controller.signal
        try {
          const remaining = entry.deadline - performance.now()
          if (remaining <= 0) continue
          const sessionRef = await withAttempt(() => entry.session, remaining, signal)
          if (sessionRef && !signal.aborted) {
            const event = { ...entry.payload, sessionRef }
            await deliver((attempt) => sendEvent(event, { signal: attempt }), { deadline: entry.deadline, signal })
          }
        } catch {
          // Capture is optional. In particular, a rejected old session is never replaced.
        } finally {
          if (entries[0] === entry) entries.shift()
        }
      }
    } finally {
      flushing = false
    }
  }

  return {
    enqueue(entry) {
      if (entries.length >= 100) return false
      entries.push(entry)
      void flush()
      return true
    },
    clear() {
      entries.length = 0
      controller.abort()
      controller = new AbortController()
    },
  }
}
