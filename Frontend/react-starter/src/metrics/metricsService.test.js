import { afterEach, describe, expect, it, vi } from 'vitest'
import { metricsService } from './metricsService.js'

const summary = {
  requestedRange: { from: '2026-10-21', to: '2026-11-19' },
  totals: { sessions: 4, searches: 8, emptySearches: 2 },
  hours: [], weekdays: [], searches: [], emptySearches: [], products: [], categories: [], subcategories: [],
}

afterEach(() => vi.unstubAllGlobals())

describe('consulta administrativa de métricas', () => {
  it('delega los 30 días predeterminados al servidor y transmite credenciales y señal', async () => {
    const fetch = vi.fn().mockResolvedValue(Response.json(summary))
    vi.stubGlobal('fetch', fetch)
    const { signal } = new AbortController()

    await expect(metricsService.getSummary({}, { signal })).resolves.toEqual(summary)
    expect(fetch).toHaveBeenCalledWith('/api/admin/metrics/summary', expect.objectContaining({
      method: 'GET', credentials: 'include', signal,
    }))
  })

  it('envía solamente fechas y los IDs de la ruta seleccionada', async () => {
    const fetch = vi.fn().mockImplementation(() => Promise.resolve(Response.json(summary)))
    vi.stubGlobal('fetch', fetch)
    const range = { from: '2026-11-01', to: '2026-11-15' }

    await metricsService.getSummary({ ...range, categoryId: 42, subcategoryId: 77, unused: 'ignorado' })
    await metricsService.getSummary({ ...range, categoryId: 42 })
    expect(fetch.mock.calls.map(([url]) => url)).toEqual([
      '/api/admin/metrics/summary?from=2026-11-01&to=2026-11-15&categoryId=42&subcategoryId=77',
      '/api/admin/metrics/summary?from=2026-11-01&to=2026-11-15&categoryId=42',
    ])
  })

  it('propaga un rechazo de permisos y distingue un cuerpo inválido de un reporte vacío', async () => {
    const fetch = vi.fn()
      .mockResolvedValueOnce(Response.json({ code: 'FORBIDDEN' }, { status: 403 }))
      .mockResolvedValueOnce(new Response('<html/>'))
      .mockResolvedValueOnce(Response.json({ ...summary, subcategories: null }))
    vi.stubGlobal('fetch', fetch)

    await expect(metricsService.getSummary()).rejects.toMatchObject({ status: 403, code: 'FORBIDDEN' })
    await expect(metricsService.getSummary()).rejects.toThrow('No se pudo leer el reporte de métricas.')
    await expect(metricsService.getSummary()).rejects.toThrow('No se pudo leer el reporte de métricas.')
    expect(fetch).toHaveBeenCalledTimes(3)
  })
})
