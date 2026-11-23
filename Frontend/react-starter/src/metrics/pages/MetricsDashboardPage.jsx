import { useEffect, useRef, useState } from 'react'
import { RequestError } from '../../auth/components/RequestError.jsx'
import { MetricsRanking } from '../components/MetricsRanking.jsx'
import { SearchCloud } from '../components/SearchCloud.jsx'
import { SessionDistribution } from '../components/SessionDistribution.jsx'
import { formatCount, formatDate } from '../metricsFormat.js'
import { businessDay, PERIOD_OPTIONS, quickRange } from '../metricsPeriods.js'
import { metricsService } from '../metricsService.js'
import '../metrics.css'

const emptyRange = { from: '', to: '' }
const searchTitle = 'Términos más buscados'
const emptySearchTitle = 'Términos sin resultados'
const productTitle = 'Productos más visitados'

export function MetricsDashboardPage() {
  const [query, setQuery] = useState({ preset: '30d', range: null, path: [] })
  const [result, setResult] = useState(null)
  const [draft, setDraft] = useState(null)
  const [dateError, setDateError] = useState('')
  const hierarchyHeading = useRef(null)

  const current = result?.query === query ? result : null
  const loading = !current
  const report = current?.report ?? (loading ? query.previousReport : null)
  const dates = draft ?? query.range ?? report?.requestedRange ?? emptyRange
  const today = businessDay()

  useEffect(() => {
    const controller = new AbortController()
    const [category, subcategory] = query.path
    const filters = { ...query.range, categoryId: category?.id, subcategoryId: subcategory?.id }
    metricsService.getSummary(filters, { signal: controller.signal }).then(
      (report) => {
        if (!controller.signal.aborted) setResult({ query, report })
      },
      (error) => {
        if (!controller.signal.aborted) setResult({ query, error })
      },
    )
    return () => controller.abort()
  }, [query])

  function applyPeriod(range, preset = null) {
    setDateError('')
    setDraft(null)
    setQuery({ range, preset, path: [] })
  }

  function editDate(field, value) {
    setDateError('')
    setDraft({ ...dates, [field]: value })
  }

  function applyDates(event) {
    event.preventDefault()
    if (!dates.from || !dates.to) {
      setDateError('Ingresá ambas fechas para consultar el período.')
    } else if (![dates.from, dates.to].every((date) => /^\d{4}-\d{2}-\d{2}$/.test(date))) {
      setDateError('Ingresá fechas con un año de cuatro dígitos.')
    } else if (dates.from > dates.to) {
      setDateError('La fecha desde debe ser anterior o igual a la fecha hasta.')
    } else if (dates.to > businessDay()) {
      setDateError('Las fechas no pueden ser posteriores a hoy en Buenos Aires.')
    } else {
      applyPeriod(dates)
    }
  }

  function selectPath(path) {
    hierarchyHeading.current?.focus()
    // Only the hierarchy changes. Keep the same period and its global metrics
    // on screen while the server loads the selected branch.
    setQuery({ ...query, path, range: report.requestedRange, previousReport: report })
  }

  return (
    <section className="metrics-dashboard" aria-labelledby="metrics-title">
      <header className="metrics-header">
        <h1 id="metrics-title">Métricas</h1>
        <p className="metrics-muted">Actividad del catálogo público, incluidas las visitas del personal.</p>
      </header>
      <section className="metrics-panel metrics-period" aria-labelledby="metrics-period-title">
        <h2 id="metrics-period-title">Período</h2>
        <div className="metrics-presets" role="group" aria-label="Períodos rápidos">
          {PERIOD_OPTIONS.map((option) => (
            <button className="metrics-button" key={option.key} type="button"
              aria-pressed={query.preset === option.key}
              onClick={() => applyPeriod(quickRange(option, businessDay()), option.key)}>
              {option.label}
            </button>
          ))}
        </div>
        <form className="metrics-dates" onSubmit={applyDates} noValidate>
          <label>
            Desde
            <input type="date" name="from" max={today} required value={dates.from}
              aria-invalid={Boolean(dateError)} aria-describedby={dateError ? 'metrics-date-error' : undefined}
              onChange={(event) => editDate('from', event.target.value)} />
          </label>
          <label>
            Hasta
            <input type="date" name="to" max={today} required value={dates.to}
              aria-invalid={Boolean(dateError)} aria-describedby={dateError ? 'metrics-date-error' : undefined}
              onChange={(event) => editDate('to', event.target.value)} />
          </label>
          <button className="metrics-button metrics-button-primary" type="submit">Aplicar fechas</button>
        </form>
        {dateError && <p className="metrics-date-error" id="metrics-date-error" role="alert">{dateError}</p>}
      </section>
      {loading && !report && <p role="status">Cargando métricas…</p>}
      {current?.error && (
        <div className="metrics-request-error">
          <RequestError error={current.error} />
          <button className="metrics-button" type="button" onClick={() => setQuery({ ...query })}>Reintentar</button>
          {query.path.length > 0 && (
            <button className="metrics-button" type="button" onClick={() => applyPeriod(query.range, query.preset)}>
              Volver al ranking de categorías
            </button>
          )}
        </div>
      )}
      {report && <Coverage report={report} />}
      {report?.effectiveRange && (
        <>
          <Totals totals={report.totals} />
          <div className="metrics-columns">
            <section className="metrics-panel">
              <h2>{searchTitle}</h2>
              <SearchCloud terms={report.searches} />
              <MetricsRanking label={searchTitle} rows={report.searches} nameLabel="Término" countLabel="Búsquedas" />
            </section>
            <section className="metrics-panel">
              <h2>{emptySearchTitle}</h2>
              <MetricsRanking label={emptySearchTitle} rows={report.emptySearches} nameLabel="Término"
                countLabel="Búsquedas sin resultados" />
            </section>
            <section className="metrics-panel">
              <h2>{productTitle}</h2>
              <MetricsRanking label={productTitle} rows={report.products} nameLabel="Producto"
                countLabel="Sesiones que visitaron el producto" />
            </section>
            <CategoryRanking report={current?.report} path={query.path} onPathChange={selectPath} headingRef={hierarchyHeading} />
          </div>
          <SessionDistribution hours={report.hours} weekdays={report.weekdays} />
        </>
      )}
    </section>
  )
}

function CategoryRanking({ report, path, onPathChange, headingRef }) {
  const level = path.length
  const title = level === 0 ? 'Categorías más visitadas' : `Subcategorías de nivel ${level}`
  const nameLabel = level === 0 ? 'Categoría' : 'Subcategoría'
  return (
    <section className="metrics-panel" aria-labelledby="metrics-hierarchy-title">
      <h2 id="metrics-hierarchy-title" ref={headingRef} tabIndex={-1}>{title}</h2>
      {level > 0 && (
        <nav aria-label="Jerarquía de categorías">
          <ol className="metrics-path">
            <li><button className="metrics-rank-action" type="button" onClick={() => onPathChange([])}>Todas las categorías</button></li>
            {path.map((item, index) => (
              <li key={`${index}-${item.id}`} aria-current={index === level - 1 ? 'location' : undefined}>
                {index === level - 1 ? item.name
                  : <button className="metrics-rank-action" type="button"
                    onClick={() => onPathChange(path.slice(0, index + 1))}>{item.name}</button>}
              </li>
            ))}
          </ol>
        </nav>
      )}
      {report
        ? <MetricsRanking label={title} rows={level === 0 ? report.categories : report.subcategories} nameLabel={nameLabel}
          countLabel={`Sesiones que visitaron la ${nameLabel.toLowerCase()}`}
          onSelect={level < 2 ? (row) => onPathChange([...path, row]) : undefined} />
        : <p role="status">Cargando categorías…</p>}
    </section>
  )
}

function Range({ range }) {
  return <><time dateTime={range.from}>{formatDate(range.from)}</time> al <time dateTime={range.to}>{formatDate(range.to)}</time></>
}

function Coverage({ report }) {
  const { zone, captureStartedAt, retainedFrom, requestedRange, effectiveRange } = report
  const captureFormat = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short', timeZone: zone })
  const partial = effectiveRange && (effectiveRange.from !== requestedRange.from || effectiveRange.to !== requestedRange.to)
  return (
    <section className="metrics-panel metrics-coverage" aria-labelledby="metrics-coverage-title">
      <h2 id="metrics-coverage-title">Cobertura del reporte</h2>
      <dl className="metrics-coverage-details">
        <div><dt>Zona horaria</dt><dd>{zone}</dd></div>
        <div><dt>Período solicitado</dt><dd><Range range={requestedRange} /></dd></div>
        <div><dt>Inicio de captura</dt><dd>{captureStartedAt
          ? <time dateTime={captureStartedAt}>{captureFormat.format(new Date(captureStartedAt))}</time>
          : 'Pendiente'}</dd></div>
        <div><dt>Primer día conservado</dt><dd>{retainedFrom
          ? <time dateTime={retainedFrom}>{formatDate(retainedFrom)}</time> : 'Sin fecha'}</dd></div>
        <div><dt>Período efectivo</dt><dd>{effectiveRange ? <Range range={effectiveRange} /> : 'Sin cobertura'}</dd></div>
      </dl>
      {!captureStartedAt && <p role="status">La captura de métricas todavía no comenzó.</p>}
      {captureStartedAt && !effectiveRange && <p role="status">El período solicitado está fuera de la cobertura disponible.</p>}
      {partial && <p role="status">Cobertura parcial. Las cifras corresponden al período efectivo.</p>}
    </section>
  )
}

function Totals({ totals }) {
  return (
    <dl className="metrics-totals" aria-label="Totales del período">
      <div className="metrics-panel"><dt>Sesiones iniciadas</dt><dd>{formatCount(totals.sessions)}</dd></div>
      <div className="metrics-panel"><dt>Búsquedas</dt><dd>{formatCount(totals.searches)}</dd></div>
      <div className="metrics-panel"><dt>Búsquedas sin resultados</dt><dd>{formatCount(totals.emptySearches)}</dd></div>
    </dl>
  )
}
