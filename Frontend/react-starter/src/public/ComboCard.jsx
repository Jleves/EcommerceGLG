import { createElement, useState } from 'react'
import { Link } from 'react-router-dom'
import { IconPackage } from '@tabler/icons-react'
import { useCart } from './cartContext.js'
import { formatPrice } from './formatPrice.js'
import { getPublicCombo } from './publicService.js'

export function ComboCard({ combo, heading = 'h2', featured = false }) {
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
        {featured && <span className="product-card-eyebrow">Combo</span>}
        {createElement(heading, null, combo.nombre)}
        <strong>{formatPrice(combo.precioReferencia)}</strong>
        <span className="product-card-availability">Precio orientativo</span>
        {featured && <span className="product-card-action">Ver combo →</span>}
      </div>
    </Link>
    {featured && <div className="product-card-footer">
      <button type="button" disabled={adding} onClick={addToCart}>{adding ? 'Agregando…' : 'Agregar al carrito'}</button>
      <span role="status">{feedback}</span>
    </div>}
  </article>
}
