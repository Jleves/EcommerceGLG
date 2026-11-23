const businessCalendar = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'America/Buenos_Aires', year: 'numeric', month: '2-digit', day: '2-digit',
})

export const PERIOD_OPTIONS = [
  { key: '7d', label: 'Últimos 7 días', days: 7 },
  { key: '30d', label: 'Últimos 30 días', days: 30 },
  { key: '6m', label: 'Últimos 6 meses', months: 6 },
  { key: '12m', label: 'Últimos 12 meses', months: 12 },
]

export function businessDay(now = new Date()) {
  const parts = businessCalendar.formatToParts(now)
  return ['year', 'month', 'day'].map((type) => parts.find((part) => part.type === type).value).join('-')
}

export function quickRange({ days, months }, today) {
  // The civil date already comes from Buenos Aires. UTC keeps date arithmetic
  // independent of the browser's time zone and daylight saving changes.
  const start = new Date(`${today}T00:00:00Z`)
  if (days) {
    start.setUTCDate(start.getUTCDate() - days + 1)
  } else {
    const day = start.getUTCDate()
    start.setUTCDate(1)
    start.setUTCMonth(start.getUTCMonth() - months)
    const endOfMonth = new Date(Date.UTC(start.getUTCFullYear(), start.getUTCMonth() + 1, 0)).getUTCDate()
    start.setUTCDate(Math.min(day, endOfMonth) + 1)
  }
  return { from: start.toISOString().slice(0, 10), to: today }
}
