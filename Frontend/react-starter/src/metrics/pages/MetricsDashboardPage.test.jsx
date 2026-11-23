import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { metricsService } from '../metricsService.js'
import { MetricsDashboardPage } from './MetricsDashboardPage.jsx'

const defaultRange = { from: '2026-10-21', to: '2026-11-19' }
const category = { id: 1, name: 'Construcción', deleted: true, count: 8 }
const parent = { id: 1, parentId: 1, level: 1, name: 'Cementos', deleted: false, count: 6 }
const child = { id: 2, parentId: 1, level: 2, name: 'Cemento blanco', deleted: false, count: 4 }

function reportFor({ from, to, categoryId, subcategoryId } = {}, overrides = {}) {
  const range = from && to ? { from, to } : defaultRange
  return {
    zone: 'America/Buenos_Aires',
    captureStartedAt: '2026-01-01T15:00:00Z',
    retainedFrom: '2026-01-01',
    requestedRange: range,
    effectiveRange: range,
    totals: { sessions: 4, searches: 600, emptySearches: 3 },
    hours: Array.from({ length: 24 }, (_, hour) => ({ hour, count: hour === 8 ? 4 : 0 })),
    weekdays: Array.from({ length: 7 }, (_, index) => ({ isoDay: index + 1, count: index === 0 ? 4 : 0 })),
    searches: Array.from({ length: 20 }, (_, index) => ({ term: `frase ${index + 1}`, count: 25 - index })),
    emptySearches: [{ term: 'frase 1', count: 3 }],
    products: Array.from({ length: 20 }, (_, index) => ({ id: index + 1, name: `Producto ${index + 1}`, count: 25 - index })),
    categories: categoryId ? [category] : [
      category,
      ...Array.from({ length: 19 }, (_, index) => ({ id: index + 2, name: `Categoría ${index + 2}`, count: 2 })),
    ],
    subcategories: subcategoryId ? [child] : categoryId ? [parent] : [],
    ...overrides,
  }
}

let getSummary

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-11-20T02:30:00Z'))
  getSummary = vi.spyOn(metricsService, 'getSummary').mockImplementation(async (filters) => reportFor(filters))
})

afterEach(() => {
  vi.restoreAllMocks()
  vi.useRealTimers()
})

describe('Panel de métricas', () => {
  it('muestra el período inicial que devuelve el servidor, totales, rankings y ambas distribuciones completas', async () => {
    const { container } = render(<MetricsDashboardPage />)
    expect(screen.getByRole('status')).toHaveTextContent('Cargando métricas…')
    const searchTable = await screen.findByRole('table', { name: 'Términos más buscados' })

    expect(screen.getByRole('button', { name: 'Últimos 30 días', pressed: true })).toBeInTheDocument()
    expect(screen.getByLabelText('Desde')).toHaveValue(defaultRange.from)
    expect(screen.getByLabelText('Hasta')).toHaveValue(defaultRange.to)
    expect(getSummary).toHaveBeenCalledWith(expect.not.objectContaining({ from: expect.anything() }),
      { signal: expect.any(AbortSignal) })

    const coverage = within(screen.getByRole('region', { name: 'Cobertura del reporte' }))
    expect(coverage.getByText('America/Buenos_Aires')).toBeInTheDocument()
    expect(coverage.getByText('Período solicitado')).toBeInTheDocument()
    expect(coverage.getByText('Período efectivo')).toBeInTheDocument()
    expect(coverage.getByText('Inicio de captura').nextElementSibling.querySelector('time')).toHaveAttribute('datetime', '2026-01-01T15:00:00Z')
    expect(coverage.getByText('Primer día conservado').nextElementSibling.querySelector('time')).toHaveAttribute('datetime', '2026-01-01')

    const totals = screen.getByLabelText('Totales del período')
    expect(within(totals).getByText('Sesiones iniciadas').nextElementSibling).toHaveTextContent(/^4$/)
    expect(within(totals).getByText('Búsquedas').nextElementSibling).toHaveTextContent(/^600$/)
    expect(within(totals).getByText('Búsquedas sin resultados').nextElementSibling).toHaveTextContent(/^3$/)

    const rows = within(searchTable).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(20)
    const cloud = container.querySelector('.metrics-cloud')
    expect(cloud).toHaveAttribute('aria-hidden', 'true')
    expect(Array.from(cloud.children, (item) => item.textContent.trim())).toEqual(rows.map((row) =>
      [within(row).getByRole('rowheader').textContent, within(row).getAllByRole('cell')[1].textContent].join(' '),
    ))
    expect(within(screen.getByRole('table', { name: 'Términos sin resultados' })).getByRole('cell', { name: '3' })).toBeInTheDocument()
    const products = within(screen.getByRole('table', { name: 'Productos más visitados' }))
    expect(products.getAllByRole('row')).toHaveLength(21)
    expect(products.getByRole('columnheader', { name: 'Sesiones que visitaron el producto' })).toBeInTheDocument()
    const categories = within(screen.getByRole('table', { name: 'Categorías más visitadas' }))
    expect(categories.getAllByRole('row')).toHaveLength(21)
    expect(categories.getByText('Eliminado del catálogo')).toBeInTheDocument()

    const hours = within(screen.getByRole('list', { name: 'Sesiones iniciadas por hora' })).getAllByRole('listitem')
    expect(hours).toHaveLength(24)
    expect(within(hours[0]).getByText('00:00')).toBeInTheDocument()
    expect(within(hours[0]).getByText('0')).toBeInTheDocument()
    expect(within(hours[8]).getByText('4')).toBeInTheDocument()
    expect(within(hours[23]).getByText('23:00')).toBeInTheDocument()
    const days = within(screen.getByRole('list', { name: 'Sesiones iniciadas por día de la semana' })).getAllByRole('listitem')
    expect(days.map((day) => day.firstElementChild.textContent)).toEqual([
      'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo',
    ])
    expect(within(days[6]).getByText('0')).toBeInTheDocument()
  })

  it.each([
    ['Últimos 7 días', '2026-11-13'],
    ['Últimos 30 días', '2026-10-21'],
    ['Últimos 6 meses', '2026-05-20'],
    ['Últimos 12 meses', '2025-11-20'],
  ])('aplica %s con el calendario de Buenos Aires', async (name, from) => {
    const user = userEvent.setup()
    render(<MetricsDashboardPage />)
    await screen.findByRole('heading', { name: 'Cobertura del reporte' })
    await user.click(screen.getByRole('button', { name }))

    expect(getSummary).toHaveBeenLastCalledWith(expect.objectContaining({ from, to: '2026-11-19' }), expect.anything())
    expect(screen.getByLabelText('Desde')).toHaveValue(from)
    expect(screen.getByLabelText('Hasta')).toHaveValue('2026-11-19')
    expect(screen.getByRole('button', { name, pressed: true })).toBeInTheDocument()
  })

  it('valida las fechas manuales y admite un período de un solo día', async () => {
    const user = userEvent.setup()
    render(<MetricsDashboardPage />)
    await screen.findByRole('heading', { name: 'Cobertura del reporte' })
    const from = screen.getByLabelText('Desde')
    const to = screen.getByLabelText('Hasta')
    const apply = screen.getByRole('button', { name: 'Aplicar fechas' })

    fireEvent.change(from, { target: { value: '' } })
    await user.click(apply)
    expect(screen.getByRole('alert')).toHaveTextContent('Ingresá ambas fechas')
    expect(from).toHaveAttribute('aria-invalid', 'true')
    fireEvent.change(from, { target: { value: '2026-11-19' } })
    fireEvent.change(to, { target: { value: '2026-11-18' } })
    await user.click(apply)
    expect(screen.getByRole('alert')).toHaveTextContent('anterior o igual')
    fireEvent.change(to, { target: { value: '2026-11-20' } })
    await user.click(apply)
    expect(screen.getByRole('alert')).toHaveTextContent('posteriores a hoy en Buenos Aires')
    expect(getSummary).toHaveBeenCalledOnce()

    fireEvent.change(to, { target: { value: '2026-11-19' } })
    await user.click(apply)
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(getSummary).toHaveBeenLastCalledWith(expect.objectContaining({ from: '2026-11-19', to: '2026-11-19' }), expect.anything())
    expect(screen.getByRole('button', { name: 'Últimos 30 días', pressed: false })).toBeInTheDocument()
  })

  it('navega con teclado por los dos niveles conservando período, foco y totales, y vuelve al ranking', async () => {
    const user = userEvent.setup()
    render(<MetricsDashboardPage />)
    const rootButton = await screen.findByRole('button', { name: 'Construcción' })
    rootButton.focus()
    await user.keyboard('{Enter}')

    let table = await screen.findByRole('table', { name: 'Subcategorías de nivel 1' })
    expect(screen.getByRole('heading', { name: 'Subcategorías de nivel 1' })).toHaveFocus()
    expect(getSummary).toHaveBeenLastCalledWith({ ...defaultRange, categoryId: 1, subcategoryId: undefined }, expect.anything())
    expect(within(table).getByRole('columnheader', { name: 'Sesiones que visitaron la subcategoría' })).toBeInTheDocument()
    await user.tab()
    expect(screen.getByRole('button', { name: 'Todas las categorías' })).toHaveFocus()
    await user.tab()
    expect(within(table).getByRole('button', { name: 'Cementos' })).toHaveFocus()
    await user.keyboard('{Enter}')

    table = await screen.findByRole('table', { name: 'Subcategorías de nivel 2' })
    expect(screen.getByRole('heading', { name: 'Subcategorías de nivel 2' })).toHaveFocus()
    expect(within(table).getByRole('rowheader', { name: 'Cemento blanco' })).toBeInTheDocument()
    expect(within(table).queryByRole('button')).not.toBeInTheDocument()
    expect(getSummary).toHaveBeenLastCalledWith({ ...defaultRange, categoryId: 1, subcategoryId: 1 }, expect.anything())
    expect(screen.getByRole('table', { name: 'Productos más visitados' })).toBeInTheDocument()
    expect(within(screen.getByLabelText('Totales del período')).getByText('600')).toBeInTheDocument()

    await user.click(within(screen.getByRole('navigation', { name: 'Jerarquía de categorías' })).getByRole('button', { name: 'Construcción' }))
    expect(await screen.findByRole('table', { name: 'Subcategorías de nivel 1' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Todas las categorías' }))
    expect(await screen.findByRole('table', { name: 'Categorías más visitadas' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Categorías más visitadas' })).toHaveFocus()

    await user.click(screen.getByRole('button', { name: 'Construcción' }))
    expect(await screen.findByRole('table', { name: 'Subcategorías de nivel 1' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Últimos 7 días' }))
    expect(await screen.findByRole('table', { name: 'Categorías más visitadas' })).toBeInTheDocument()
    expect(getSummary).toHaveBeenLastCalledWith({ from: '2026-11-13', to: '2026-11-19', categoryId: undefined, subcategoryId: undefined }, expect.anything())
  })

  it.each([
    [{ captureStartedAt: null, retainedFrom: null }, 'La captura de métricas todavía no comenzó.'],
    [{}, 'El período solicitado está fuera de la cobertura disponible.'],
  ])('distingue falta de cobertura de ceros observados (%j)', async (changes, message) => {
    getSummary.mockResolvedValue(reportFor({}, { ...changes, effectiveRange: null }))
    render(<MetricsDashboardPage />)

    expect(await screen.findByText(message)).toBeInTheDocument()
    expect(screen.getByText('Sin cobertura')).toBeInTheDocument()
    expect(screen.queryByLabelText('Totales del período')).not.toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Sesiones iniciadas por hora' })).not.toBeInTheDocument()
  })

  it('presenta cobertura parcial, ceros y rankings vacíos cuando el período efectivo sí existe', async () => {
    getSummary.mockResolvedValue(reportFor({}, {
      captureStartedAt: '2026-11-10T12:00:00Z',
      retainedFrom: '2026-11-10',
      effectiveRange: { ...defaultRange, from: '2026-11-10' },
      totals: { sessions: 0, searches: 0, emptySearches: 0 },
      hours: reportFor().hours.map((hour) => ({ ...hour, count: 0 })),
      weekdays: reportFor().weekdays.map((day) => ({ ...day, count: 0 })),
      searches: [], emptySearches: [], products: [], categories: [],
    }))
    render(<MetricsDashboardPage />)

    expect(await screen.findByText('Cobertura parcial. Las cifras corresponden al período efectivo.')).toBeInTheDocument()
    expect(screen.getByText('Período efectivo').nextElementSibling.querySelector('time')).toHaveAttribute('datetime', '2026-11-10')
    expect(within(screen.getByLabelText('Totales del período')).getAllByText('0')).toHaveLength(3)
    expect(screen.getAllByText('Sin datos para este ranking en el período.')).toHaveLength(4)
    expect(within(screen.getByRole('list', { name: 'Sesiones iniciadas por hora' })).getAllByText('0')).toHaveLength(24)
    expect(within(screen.getByRole('list', { name: 'Sesiones iniciadas por día de la semana' })).getAllByText('0')).toHaveLength(7)
  })

  it('muestra un error en lugar de ceros y reintenta la misma consulta', async () => {
    const user = userEvent.setup()
    getSummary.mockRejectedValueOnce(Object.assign(new Error('El reporte no está disponible.'), { requestId: 'req-123' }))
    render(<MetricsDashboardPage />)

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('El reporte no está disponible.')
    expect(alert).toHaveTextContent('Referencia: req-123')
    expect(screen.queryByLabelText('Totales del período')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByLabelText('Totales del período')).toBeInTheDocument()
    expect(getSummary.mock.calls[1][0]).toEqual(getSummary.mock.calls[0][0])
  })

  it('permite salir de una rama que falla sin cambiar las fechas aplicadas', async () => {
    const user = userEvent.setup()
    getSummary.mockImplementation(async (filters) => {
      if (filters.categoryId) throw new Error('No se pudo consultar esta categoría.')
      return reportFor(filters)
    })
    render(<MetricsDashboardPage />)
    await user.click(await screen.findByRole('button', { name: 'Construcción' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo consultar esta categoría.')
    expect(screen.queryByLabelText('Totales del período')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Volver al ranking de categorías' }))
    expect(await screen.findByRole('table', { name: 'Categorías más visitadas' })).toBeInTheDocument()
    expect(getSummary).toHaveBeenLastCalledWith({ ...defaultRange, categoryId: undefined, subcategoryId: undefined }, expect.anything())
  })

  it('cancela solicitudes reemplazadas y descarta resultados tardíos aun si el transporte los entrega', async () => {
    const user = userEvent.setup()
    const old = Promise.withResolvers()
    const next = Promise.withResolvers()
    getSummary.mockReturnValueOnce(old.promise).mockReturnValueOnce(next.promise)
    const view = render(<MetricsDashboardPage />)
    const oldSignal = getSummary.mock.calls[0][1].signal

    await user.click(screen.getByRole('button', { name: 'Últimos 7 días' }))
    expect(oldSignal.aborted).toBe(true)
    await act(async () => {
      next.resolve(reportFor(getSummary.mock.calls[1][0], { totals: { sessions: 42, searches: 600, emptySearches: 3 } }))
    })
    await act(async () => { old.resolve(reportFor()) })
    expect(screen.getByText('Sesiones iniciadas').nextElementSibling).toHaveTextContent(/^42$/)

    view.unmount()
    await waitFor(() => expect(getSummary.mock.calls[1][1].signal.aborted).toBe(true))
  })
})
