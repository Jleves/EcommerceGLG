import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { IconPackage } from '@tabler/icons-react'
import { formatPrice } from './formatPrice.js'
import { getPublicCombo } from './publicService.js'

function GalleryPhoto({ url, alt = '', placeholderLabel, size }) {
  const [failedUrl, setFailedUrl] = useState(null)
  if (!url || url === failedUrl) {
    return <IconPackage size={size} stroke={1.3} role={placeholderLabel ? 'img' : undefined}
      aria-label={placeholderLabel} aria-hidden={placeholderLabel ? undefined : true} />
  }
  return <img src={url} alt={alt} loading={alt ? undefined : 'lazy'} onError={() => setFailedUrl(url)} />
}

function ComboGallery({ name, images }) {
  const [selectedId, setSelectedId] = useState(() => (images.find((image) => image.primary) ?? images[0])?.id)
  const selectedIndex = images.findIndex((image) => image.id === selectedId)
  const photo = images[selectedIndex]

  return <div className="detail-gallery">
    <div className="detail-main-image">
      <GalleryPhoto key={photo?.id} url={photo?.detailUrl} alt={`${name}, foto ${selectedIndex + 1}`}
        placeholderLabel="Imagen no disponible" size={80} />
    </div>
    {images.length > 1 && <div className="detail-thumbnails" role="group" aria-label="Fotos del combo">
      {images.map((image, index) => <button key={image.id} type="button"
        className={image.id === selectedId ? 'selected' : undefined}
        aria-current={image.id === selectedId ? 'true' : undefined} aria-label={`Ver foto ${index + 1}`}
        onClick={() => setSelectedId(image.id)}>
        <GalleryPhoto url={image.thumbnailUrl} size={32} />
      </button>)}
    </div>}
  </div>
}

function UnavailableCombo() {
  return <section className="detail-status public-container">
    <h1>Combo no disponible</h1>
    <Link to="/combos">Ver los combos publicados</Link>
  </section>
}

function ComboDetail({ id }) {
  const [result, setResult] = useState(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    getPublicCombo(id, { signal: controller.signal }).then(
      (data) => { if (!controller.signal.aborted) setResult({ data }) },
      (error) => { if (!controller.signal.aborted) setResult({ error }) },
    )
    return () => controller.abort()
  }, [id, attempt])

  if (result?.error?.status === 404) return <UnavailableCombo />
  if (!result || result.error) return <section className="detail-status public-container">
    {!result ? <p role="status">Cargando combo…</p> : <div className="combo-error">
      <p role="alert">No pudimos cargar el combo.</p>
      <button type="button" className="accent-button" onClick={() => {
        setResult(null)
        setAttempt((current) => current + 1)
      }}>Reintentar</button>
    </div>}
  </section>

  const combo = result.data
  return <section className="detail-page combo-detail public-container">
    <nav className="breadcrumbs" aria-label="Ubicación"><Link to="/combos">Volver a combos</Link></nav>
    <div className="detail-grid">
      <ComboGallery name={combo.nombre} images={combo.images} />
      <div className="detail-info">
        <h1>{combo.nombre}</h1>
        <strong className="detail-price">{formatPrice(combo.precioReferencia)}</strong>
        <p>Precio orientativo por combo</p>
        <h2>Qué incluye</h2>
        <p className="combo-description">{combo.descripcion}</p>
      </div>
    </div>
  </section>
}

export function ComboDetailPage() {
  const { id } = useParams()
  if (!/^[1-9]\d{0,18}$/.test(id) || BigInt(id) > 9_223_372_036_854_775_807n) return <UnavailableCombo />
  return <ComboDetail key={id} id={id} />
}
