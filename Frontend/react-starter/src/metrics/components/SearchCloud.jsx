import { formatCount } from '../metricsFormat.js'

export function SearchCloud({ terms }) {
  if (!terms.length) return null

  const maxCount = Math.max(...terms.map(({ count }) => count), 1)
  return (
    <ul className="metrics-cloud" aria-hidden="true">
      {terms.map(({ term, count }) => (
        <li key={term} style={{ fontSize: `${1 + Math.sqrt(count / maxCount) * 0.7}rem` }}>
          {term} <small>{formatCount(count)}</small>
        </li>
      ))}
    </ul>
  )
}
