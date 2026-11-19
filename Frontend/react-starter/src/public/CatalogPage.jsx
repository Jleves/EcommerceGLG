import { useEffect, useState } from 'react'
import { useLocation, useOutletContext, useSearchParams } from 'react-router-dom'
import { deliver } from '../metrics/metricsService.js'
import { useMetricsView } from '../metrics/useMetrics.js'
import { ProductCard } from './ProductCard.jsx'
import { getPublicProducts } from './publicService.js'

export function CatalogPage() {
  const { catalog, pendingSearch } = useOutletContext()
  const { key: locationKey, search } = useLocation()
  const [searchParams, setSearchParams] = useSearchParams()
  const categoriaId = searchParams.get('categoriaId') ?? ''
  const subcategoriaId = searchParams.get('subcategoriaId') ?? ''
  const marca = searchParams.get('marca') ?? ''
  const atributos = searchParams.getAll('atributo')
  const rawPage = searchParams.get('page')
  const page = rawPage && /^\d+$/.test(rawPage) ? Number(rawPage) : 0
  const [loaded, setLoaded] = useState(null)
  const key = searchParams.toString()
  const result = loaded?.key === key && loaded.locationKey === locationKey
    ? loaded : { loading: true, data: null, error: null }

  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    const params = new URLSearchParams(key)
    const rawPage = params.get('page')
    const requestPage = rawPage && /^\d+$/.test(rawPage) ? Number(rawPage) : 0
    const filters = { page: requestPage, q: params.get('q')?.trim() ?? '',
      categoriaId: params.get('categoriaId') ?? '', subcategoriaId: params.get('subcategoriaId') ?? '',
      marca: params.get('marca') ?? '', atributos: params.getAll('atributo') }
    // A submit is bound only when its destination navigation commits, including a push of the same URL.
    const action = pendingSearch?.current
    const deliberate = action?.search === search && action.originKey !== locationKey
      && (!action.locationKey || action.locationKey === locationKey)
    if (deliberate) action.locationKey = locationKey
    const request = deliberate
      ? deliver((signal) => {
        const searchAction = action.headers()
        return getPublicProducts(filters, { signal, ...(searchAction && { searchAction }) })
      }, { deadline: action.deadline, timeout: 15_000, signal })
      : getPublicProducts(filters, { signal })
    request.then(
      (data) => { if (!signal.aborted) setLoaded({ key, locationKey, data, error: null }) },
      (error) => { if (!signal.aborted) setLoaded({ key, locationKey, data: null, error }) },
    )
    return () => controller.abort()
  }, [key, locationKey, search, pendingSearch])

  function updateParams(changes) {
    const next = new URLSearchParams(searchParams)
    for (const [name, value] of Object.entries(changes)) {
      if (value) next.set(name, value)
      else next.delete(name)
    }
    next.delete('page')
    setSearchParams(next)
  }
  function changeAttribute(id, value) {
    const next = new URLSearchParams(searchParams)
    const remaining = next.getAll('atributo').filter((item) => !item.startsWith(`${id}:`))
    next.delete('atributo')
    for (const item of remaining) next.append('atributo', item)
    if (value) next.append('atributo', `${id}:${value}`)
    next.delete('page')
    setSearchParams(next)
  }

  const categories = catalog.data?.categories ?? []
  const allSubcategories = catalog.data?.subcategories ?? []
  const subcategories = allSubcategories.filter((subcategory) => String(subcategory.categoriaId) === categoriaId)
  const selectedNode = subcategories.find((item) => String(item.id) === subcategoriaId)
  const category = categories.find((item) => String(item.id) === categoriaId)
  const node = subcategoriaId && (categoriaId ? selectedNode : allSubcategories.find((item) => String(item.id) === subcategoriaId))
  const validDestination = (!categoriaId || category) && (subcategoriaId ? node : category)
  useMetricsView(
    categoriaId || subcategoriaId ? `category:${categoriaId}/${subcategoriaId}` : null,
    Boolean(result.data && validDestination),
    null, category?.id, node?.id,
  )
  const rootId = selectedNode ? String(selectedNode.subcategoriaPadreId ?? selectedNode.id) : ''
  const childId = selectedNode?.subcategoriaPadreId != null ? subcategoriaId : ''
  const facets = catalog.data?.facets ?? []
  const brands = facets.find((facet) => facet.name.toLowerCase() === 'marca')?.values ?? []
  return <section className="catalog-page public-container">
    <div className="catalog-intro"><span className="eyebrow">Catálogo público</span><h1>Materiales para tu obra</h1><p>Buscá productos y explorá las categorías disponibles.</p></div>
    <div className="catalog-layout"><aside className="catalog-filters" aria-label="Filtros de productos"><h2>Filtrar productos</h2>
      {catalog.error && <p role="alert">No se pudieron cargar los filtros.</p>}
      <label>Categoría<select value={categoriaId} onChange={(event) => updateParams({ categoriaId: event.target.value, subcategoriaId: '' })}><option value="">Todas</option>{categories.map((category) => <option key={category.id} value={category.id}>{category.nombre}</option>)}</select></label>
      {subcategories.length > 0 && <label>Subcategoría<select value={rootId} onChange={(event) => updateParams({ subcategoriaId: event.target.value })}><option value="">Todas</option>{subcategories.filter((item) => item.subcategoriaPadreId == null).map ( (subcategory) => <option key={subcategory.id} value={subcategory.id}>{subcategory.nombre}</option>)}</select></label>}
      {rootId && <label>Subcategoría de segundo nivel<select value={childId} onChange={(event) => updateParams({ subcategoriaId: event.target.value || rootId })}><option value="">Todas</option>{subcategories.filter((item) => String(item.subcategoriaPadreId) === rootId).map((item) => <option key={item.id} value={item.id}>{item.nombre}</option>)}</select></label>}
      <label>Marca<select value={marca} onChange={(event) => updateParams({ marca: event.target.value })}><option value="">Todas</option>{brands.map((brand) => <option key={brand} value={brand}>{brand}</option>)}</select></label>
      {facets.filter((facet) => facet.name.toLowerCase() !== 'marca').map((facet) => <label key={facet.id}>{facet.name}<select value={atributos.find((item) => item.startsWith(`${facet.id}:`))?.slice(String(facet.id).length + 1) ?? ''} onChange={(event) => changeAttribute(facet.id, event.target.value)}><option value="">Todos</option>{facet.values.map((value) => <option key={value} value={value}>{value}</option>)}</select></label>)}
      <button className="clear-filters" type="button" onClick={() => setSearchParams({})}>Limpiar filtros</button>
    </aside>
      <div className="catalog-results"><div className="results-title"><h2>Productos</h2>{result.data && <span>{result.data.totalElements} resultados</span>}</div>
        {result.loading ? <p role="status">Cargando productos…</p> : result.error ? <p role="alert">No pudimos cargar los productos. Probá nuevamente.</p> : result.data.content.length === 0 ? <p className="empty-results">No encontramos productos con esos criterios. Probá otra búsqueda o limpiá los filtros.</p> : <div className="product-grid">{result.data.content.map((product) => <ProductCard key={product.id} product={product} />)}</div>}
        {result.data?.totalPages > 1 && <div className="pagination"><button type="button" disabled={page === 0} onClick={() => updatePage(page - 1)}>Anterior</button><span>Página {page + 1} de {result.data.totalPages}</span><button type="button" disabled={page + 1 >= result.data.totalPages} onClick={() => updatePage(page + 1)}>Siguiente</button></div>}
      </div>
    </div>
  </section>

  function updatePage(nextPage) {
    const next = new URLSearchParams(searchParams)
    next.set('page', String(nextPage))
    setSearchParams(next)
  }
}
