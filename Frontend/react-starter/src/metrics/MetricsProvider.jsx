import { useEffect, useRef } from 'react'
import { useLocation } from 'react-router-dom'
import { createMetricsQueue } from './metricsQueue.js'
import { createMetricsSession } from './metricsSession.js'
import { metricsService, WINDOW } from './metricsService.js'
import { MetricsContext } from './useMetrics.js'

const session = createMetricsSession()
const queue = createMetricsQueue(metricsService.sendEvent)
const activityListeners = new Set()
const activityEvents = ['pointerdown', 'keydown', 'scroll', 'touchstart']

function activity(event) {
  if (document.visibilityState !== 'visible' || (event && !event.isTrusted)) return
  void session.touchActivity()
  for (const listener of activityListeners) listener()
}

function track(payload) {
  const action = session.sample()
  if (!action) return false
  const originalSession = session.viewSession(action)
  if (!originalSession) return false
  return queue.enqueue({
    payload: { ...payload, eventId: crypto.randomUUID(), occurredAt: new Date(action.at).toISOString() },
    session: originalSession,
    deadline: action.deadline,
  })
}

const metrics = {
  trackProductView: (productId) => track({ type: 'PRODUCT_VIEW', productId }),
  trackCategoryView: (categoryId, subcategoryId) => track({ type: 'CATEGORY_VIEW', categoryId, subcategoryId }),
  onActivity(listener) {
    activityListeners.add(listener)
    return () => activityListeners.delete(listener)
  },
  startSearch(search) {
    const action = document.visibilityState === 'visible' ? session.sample() : null
    const id = action && crypto.randomUUID()
    let searchAction
    let dispatched = false
    return {
      search,
      deadline: action?.deadline ?? performance.now() + WINDOW,
      headers() {
        if (!dispatched) {
          dispatched = true
          const sessionRef = action && session.confirmedAt(action.at)
          if (sessionRef) searchAction = { id, sessionRef, occurredAt: new Date(action.at).toISOString() }
        }
        return searchAction
      },
    }
  },
}

export function MetricsProvider({ children }) {
  const { key } = useLocation()
  const lastNavigation = useRef(null)
  useEffect(() => {
    if (lastNavigation.current === key) return
    lastNavigation.current = key
    activity()
  }, [key])

  useEffect(() => {
    function pagehide() {
      session.pagehide()
      queue.clear()
    }
    function pageshow(event) {
      if (event.persisted) activity()
    }
    const options = { passive: true, capture: true }
    for (const type of activityEvents) window.addEventListener(type, activity, options)
    window.addEventListener('pagehide', pagehide)
    window.addEventListener('pageshow', pageshow)
    return () => {
      for (const type of activityEvents) window.removeEventListener(type, activity, options)
      window.removeEventListener('pagehide', pagehide)
      window.removeEventListener('pageshow', pageshow)
    }
  }, [])
  return <MetricsContext.Provider value={metrics}>{children}</MetricsContext.Provider>
}
