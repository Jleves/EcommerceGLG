import { formatCount } from '../metricsFormat.js'

export function MetricsRanking({ label, rows, nameLabel, countLabel, onSelect }) {
  if (!rows.length) return <p className="metrics-muted">Sin datos para este ranking en el período.</p>

  return (
    <table className="metrics-ranking" aria-label={label}>
      <thead>
        <tr>
          <th scope="col" className="metrics-rank-position">Puesto</th>
          <th scope="col">{nameLabel}</th>
          <th scope="col" className="metrics-count">{countLabel}</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((row, index) => (
          <tr key={row.id ?? row.term}>
            <td className="metrics-rank-position">{index + 1}</td>
            <th scope="row">
              {onSelect
                ? <button className="metrics-rank-action" type="button" onClick={() => onSelect(row)}>{row.name}</button>
                : row.name ?? row.term}
              {row.deleted && <small className="metrics-deleted">Eliminado del catálogo</small>}
            </th>
            <td className="metrics-count">{formatCount(row.count)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
