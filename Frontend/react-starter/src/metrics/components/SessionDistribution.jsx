import { formatCount } from '../metricsFormat.js'

const weekdays = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo']

export function SessionDistribution({ hours, weekdays: days }) {
  return (
    <div className="metrics-columns">
      <Distribution
        title="Sesiones iniciadas por hora"
        rows={hours.map(({ hour, count }) => ({ label: `${String(hour).padStart(2, '0')}:00`, count }))}
      />
      <Distribution
        title="Sesiones iniciadas por día de la semana"
        rows={days.map(({ isoDay, count }) => ({ label: weekdays[isoDay - 1], count }))}
      />
    </div>
  )
}

function Distribution({ title, rows }) {
  const maxCount = Math.max(...rows.map(({ count }) => count), 1)
  return (
    <section className="metrics-panel">
      <h2>{title}</h2>
      <ul className="metrics-bars" aria-label={title} role="list">
        {rows.map(({ label, count }) => (
          <li key={label}>
            <span>{label}</span>
            <div className="metrics-bar-track" aria-hidden="true">
              <div style={{ width: `${count / maxCount * 100}%` }} />
            </div>
            <span className="metrics-count">{formatCount(count)}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}
