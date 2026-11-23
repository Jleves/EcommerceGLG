import { createElement, useState } from 'react'
import { Link } from 'react-router-dom'
import { IconPackage } from '@tabler/icons-react'
import { useCart } from './cartContext.js'
import { formatPrice } from './formatPrice.js'
import { getPublicCombo } from './publicService.js'

export function ComboCard({ combo, heading = 'h2', allowAdd = false }) {
  const [failedUrl, setFailedUrl] = useState(null)
  const [adding, setAdding] = useState(false)
  const [feedback, setFeedback] = useState('')
  const { addCombo } = useCart()
  const cover = combo.primaryThumbnailUrl
  const comboId = String(combo.id)

  async function addToCart() {
    setAdding(true)
    setFeedback('')
    try {
      const detail = await getPublicCombo(comboId)
      addCombo(comboId, detail, 1)
      setFeedback('Agregado al carrito')
    } catch (error) {
      setFeedback(error?.status === 404 ? 'Este combo ya no está publicado.' : 'No pudimos agregar el combo. Reintentá.')
    } finally {
      setAdding(false)
    }
  }

  return <article className="product-card combo-card">
    <Link className="product-card-link" to={`/combos/${encodeURIComponent(comboId)}`}>
      <div className="product-card-image">
        {cover && cover !== failedUrl
          ? <img src={cover} alt="" loading="lazy" onError={() => setFailedUrl(cover)} />
          : <IconPackage size={42} stroke={1.3} aria-hidden="true" />}
      </div>
      <div className="product-card-info">
        {createElement(heading, null, combo.nombre)}
        <strong>{formatPrice(combo.precioReferencia)}</strong>
        <span className="product-card-availability">Precio orientativo</span>
      </div>
    </Link>
    {allowAdd && <div className="product-card-footer">
      <button type="button" disabled={adding} onClick={addToCart}>{adding ? 'Agregando…' : 'Agregar al carrito'}</button>
      <span role="status">{feedback}</span>
    </div>}
  </article>
}
