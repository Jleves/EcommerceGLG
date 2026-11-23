import { describe, expect, it } from 'vitest'
import { businessDay, PERIOD_OPTIONS, quickRange } from './metricsPeriods.js'

describe('calendario de métricas', () => {
  it('usa el día de Buenos Aires incluso cuando UTC ya cambió de fecha', () => {
    expect(businessDay(new Date('2026-11-20T02:59:59Z'))).toBe('2026-11-19')
    expect(businessDay(new Date('2026-11-20T03:00:00Z'))).toBe('2026-11-20')
  })

  it.each([
    ['7d', '2026-11-19', '2026-11-13'],
    ['30d', '2026-11-19', '2026-10-21'],
    ['6m', '2026-11-13', '2026-05-14'],
    ['6m', '2024-08-31', '2024-03-01'],
    ['12m', '2024-02-29', '2023-03-01'],
  ])('calcula el período inclusivo %s con fecha final %s', (key, today, from) => {
    expect(quickRange(PERIOD_OPTIONS.find((option) => option.key === key), today)).toEqual({ from, to: today })
  })
})
