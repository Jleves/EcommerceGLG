import { chromium, expect } from '@playwright/test'
import { createServer } from 'vite'

const longTerm = 'cemento ' + 'revestimiento'.repeat(11)
const range = { from: '2026-10-22', to: '2026-11-20' }
const report = {
  zone: 'America/Buenos_Aires',
  captureStartedAt: '2026-01-01T15:00:00Z',
  retainedFrom: '2026-01-01',
  requestedRange: range,
  effectiveRange: range,
  totals: { sessions: 4, searches: 9, emptySearches: 0 },
  hours: Array.from({ length: 24 }, (_, hour) => ({ hour, count: hour === 8 ? 4 : 0 })),
  weekdays: Array.from({ length: 7 }, (_, index) => ({ isoDay: index + 1, count: index === 4 ? 4 : 0 })),
  searches: [{ term: longTerm, count: 9 }],
  emptySearches: [],
  products: [{ id: 10, name: 'Cemento 50 kg', deleted: false, count: 4 }],
  categories: [{ id: 1, name: 'Construcción', deleted: false, count: 4 }],
}
const server = await createServer({ server: { host: '127.0.0.1', port: 0 } })
await server.listen()
let browser

async function mockApi(route) {
  const url = new URL(route.request().url())
  switch (url.pathname) {
    case '/api/auth/csrf':
      return route.fulfill({ status: 204 })
    case '/api/auth/me':
      return route.fulfill({ json: { email: 'metrics@example.com', role: 'ADMIN' } })
    case '/api/admin/metrics/summary': {
      const subcategories = url.searchParams.has('subcategoryId')
        ? [{ id: 3, parentId: 2, level: 2, name: 'Cemento blanco', deleted: false, count: 1 }]
        : url.searchParams.has('categoryId')
          ? [{ id: 2, parentId: 1, level: 1, name: 'Cementos', deleted: false, count: 2 }]
          : []
      return route.fulfill({ json: { ...report, subcategories } })
    }
    default:
      return route.abort('blockedbyclient')
  }
}

try {
  const channel = process.env.METRICS_DASHBOARD_BROWSER_CHANNEL
  browser = await chromium.launch(channel ? { channel } : {})
  const base = server.resolvedUrls.local[0]

  for (const width of [360, 1280]) {
    const page = await browser.newPage({ viewport: { width, height: 800 } })
    await page.route('**/api/**', mockApi)
    await page.goto(new URL('/app/admin/metrics', base).href)
    const searches = page.getByRole('table', { name: 'Términos más buscados' })
    await expect(searches.getByRole('rowheader', { name: longTerm })).toBeVisible()
    await expect(searches.getByRole('cell', { name: '9' })).toBeVisible()
    const hours = page.getByRole('list', { name: 'Sesiones iniciadas por hora' }).getByRole('listitem')
    await expect(hours).toHaveCount(24)
    await expect(hours.first().getByText('0', { exact: true })).toBeVisible()

    await expect.poll(() => page.locator('.metrics-dashboard').evaluate((element) => {
      const { ownerDocument } = element
      const view = ownerDocument.defaultView
      return {
        columns: view.getComputedStyle(element.querySelector('.metrics-columns')).gridTemplateColumns.split(' ').length,
        fits: ownerDocument.documentElement.scrollWidth <= view.innerWidth,
        contentFits: [...element.querySelectorAll('.metrics-cloud li, .metrics-ranking tbody th')]
          .every((cell) => cell.scrollWidth <= cell.clientWidth + 1),
      }
    })).toEqual({ columns: width === 360 ? 1 : 2, fits: true, contentFits: true })

    await page.getByRole('button', { name: 'Construcción' }).focus()
    await page.keyboard.press('Enter')
    const firstLevel = page.getByRole('table', { name: 'Subcategorías de nivel 1' })
    await expect(firstLevel).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Subcategorías de nivel 1' })).toBeFocused()
    await page.keyboard.press('Tab')
    await expect(page.getByRole('button', { name: 'Todas las categorías' })).toBeFocused()
    await page.keyboard.press('Tab')
    await expect(firstLevel.getByRole('button', { name: 'Cementos' })).toBeFocused()
    await page.keyboard.press('Enter')
    const secondLevel = page.getByRole('table', { name: 'Subcategorías de nivel 2' })
    await expect(secondLevel.getByRole('rowheader', { name: 'Cemento blanco' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Subcategorías de nivel 2' })).toBeFocused()

    await page.close()
    console.log(`Panel de métricas: revisión de ${width} px exitosa.`)
  }
} finally {
  await browser?.close()
  await server.close()
}
