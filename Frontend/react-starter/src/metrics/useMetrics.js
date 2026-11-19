import { createContext, useContext, useEffect, useRef } from 'react'

export const MetricsContext = createContext(null)

export function useMetrics() {
  return useContext(MetricsContext)
}

export function useMetricsView(key, ready, productId, categoryId, subcategoryId) {
  const metrics = useMetrics()
  const tracked = useRef(null)
  useEffect(() => {
    if (tracked.current !== key) tracked.current = null
    if (!metrics || !key || !ready || tracked.current === key) return
    function capture() {
      if (tracked.current === key || document.visibilityState !== 'visible') return
      const queued = productId != null
        ? metrics.trackProductView(productId)
        : metrics.trackCategoryView(categoryId, subcategoryId)
      if (queued) tracked.current = key
    }
    // A loaded view in a background tab is eligible only once it is shown.
    const unsubscribe = metrics.onActivity(capture)
    document.addEventListener('visibilitychange', capture)
    capture()
    return () => {
      unsubscribe()
      document.removeEventListener('visibilitychange', capture)
    }
  }, [metrics, key, ready, productId, categoryId, subcategoryId])
}
