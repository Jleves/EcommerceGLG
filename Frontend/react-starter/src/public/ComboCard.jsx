import { createElement, useState } from 'react'
import { Link } from 'react-router-dom'
import { IconPackage } from '@tabler/icons-react'
import { formatPrice } from './formatPrice.js'

export function ComboCard({ combo, heading = 'h2' }) {
  const [failedUrl, setFailedUrl] = useState(null)
  const cover = combo.primaryThumbnailUrl

  return <article className="product-card combo-card">
    <Link className="product-card-link" to={`/combos/${encodeURIComponent(combo.id)}`}>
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
  </article>
}
