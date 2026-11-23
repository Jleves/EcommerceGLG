const counts = new Intl.NumberFormat('es-AR')
const dates = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeZone: 'UTC' })

export function formatCount(count) {
  return counts.format(count)
}

export function formatDate(day) {
  return dates.format(new Date(`${day}T00:00:00Z`))
}
