import { useEffect, useState } from 'react'
import { Navigate, useSearchParams } from 'react-router-dom'
import { ComboCard } from './ComboCard.jsx'
import { getPublicCombos } from './publicService.js'

const pageSize = 20

function ComboResults({ page, onPageChange }) {
  const [result, setResult] = useState(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    getPublicCombos(page, pageSize, { signal: controller.signal }).then(
      (data) => { if (!controller.signal.aborted) setResult({ data }) },
      (error) => { if (!controller.signal.aborted) setResult({ error }) },
    )
    return () => controller.abort()
  }, [page, attempt])

  if (!result) return <p role="status">Cargando combos…</p>
  if (result.error) return <div className="combo-error">
    <p role="alert">No pudimos cargar los combos.</p>
    <button type="button" className="accent-button" onClick={() => {
      setResult(null)
      setAttempt((current) => current + 1)
    }}>Reintentar</button>
  </div>

  const { content, totalPages } = result.data
  if (page > 0 && page >= totalPages) return <Navigate to="/combos" replace />
  if (content.length === 0) return <p className="empty-results">Por el momento no hay combos disponibles.</p>

  return <>
    <div className="product-grid">
      {content.map((combo) => <ComboCard key={combo.id} combo={combo} />)}
    </div>
    {totalPages > 1 && <nav className="pagination" aria-label="Páginas de combos">
      <button type="button" disabled={page === 0} onClick={() => onPageChange(page - 1)}>Anterior</button>
      <span>Página {page + 1} de {totalPages}</span>
      <button type="button" disabled={page + 1 >= totalPages} onClick={() => onPageChange(page + 1)}>Siguiente</button>
    </nav>}
  </>
}

export function CombosPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const rawPage = searchParams.get('page') ?? '0'
  const page = Number(rawPage)
  if (!/^\d+$/.test(rawPage) || page > 2_147_483_647) return <Navigate to="/combos" replace />

  function updatePage(nextPage) {
    setSearchParams(nextPage === 0 ? {} : { page: String(nextPage) })
  }

  return <section className="combos-page public-container">
    <div className="catalog-intro"><h1>Combos</h1></div>
    <ComboResults key={page} page={page} onPageChange={updatePage} />
  </section>
}
