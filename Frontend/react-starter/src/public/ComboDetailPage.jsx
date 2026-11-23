import { useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { IconPackage } from '@tabler/icons-react'
import { useCart } from './cartContext.js'
import { MAX_CART_QUANTITY, navigateToWhatsApp, validComboId, validQuantity } from './cartUtils.js'
import { formatPrice } from './formatPrice.js'
import { whatsappNumber } from './publicConfig.js'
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
  const [selectedId, setSelectedId] = useState(null)
  const photo = images.find((image) => image.id === selectedId) ?? images.find((image) => image.primary) ?? images[0]
  const selectedIndex = images.indexOf(photo)

  return <div className="detail-gallery">
    <div className="detail-main-image">
      <GalleryPhoto key={photo?.id} url={photo?.detailUrl} alt={`${name}, foto ${selectedIndex + 1}`}
        placeholderLabel="Imagen no disponible" size={80} />
    </div>
    {images.length > 1 && <div className="detail-thumbnails" role="group" aria-label="Fotos del combo">
      {images.map((image, index) => <button key={image.id} type="button"
        className={image === photo ? 'selected' : undefined}
        aria-current={image === photo ? 'true' : undefined} aria-label={`Ver foto ${index + 1}`}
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
  const { addCombo } = useCart()
  const [result, setResult] = useState(null)
  const [attempt, setAttempt] = useState(0)
  const [quantity, setQuantity] = useState('1')
  const [added, setAdded] = useState(false)
  const [quoting, setQuoting] = useState(false)
  const [quoteError, setQuoteError] = useState(false)
  const activeQuote = useRef(null)

  useEffect(() => {
    const controller = new AbortController()
    getPublicCombo(id, { signal: controller.signal }).then(
      (data) => { if (!controller.signal.aborted) setResult({ data }) },
      (error) => { if (!controller.signal.aborted) setResult({ error }) },
    )
    return () => {
      controller.abort()
      const operation = activeQuote.current
      activeQuote.current = null
      operation?.controller.abort()
      operation?.popup?.close()
    }
  }, [id, attempt])

  async function requestQuote() {
    const amount = validQuantity(quantity)
    if (!whatsappNumber || activeQuote.current || !amount) return
    const controller = new AbortController()
    const { signal } = controller
    const popup = window.open('', '_blank')
    activeQuote.current = { controller, popup }
    setQuoting(true)
    setQuoteError(false)
    setAdded(false)
    let navigated = false
    try {
      const combo = await getPublicCombo(id, { signal })
      if (signal.aborted) return
      setResult({ data: combo })
      navigateToWhatsApp(popup, whatsappNumber, [{ type: 'combo', name: combo.nombre, quantity: amount }])
      navigated = true
    } catch (error) {
      if (signal.aborted) return
      if (error?.status === 404) setResult({ error })
      else setQuoteError(true)
    } finally {
      if (!signal.aborted) {
        activeQuote.current = null
        setQuoting(false)
        if (!navigated) popup?.close()
      }
    }
  }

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
  const invalidQuantity = !validQuantity(quantity)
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
        <div className="detail-cart-actions">
          <label>Cantidad <input type="number" min="1" max={MAX_CART_QUANTITY} value={quantity} disabled={quoting}
            onChange={(event) => { setQuantity(event.target.value); setAdded(false) }} /></label>
          <button className="accent-button" type="button" disabled={invalidQuantity || quoting}
            onClick={() => setAdded(addCombo(id, combo, quantity))}>Agregar al carrito</button>
          <button type="button" disabled={!whatsappNumber || invalidQuantity || quoting} onClick={requestQuote}>Pedir presupuesto</button>
        </div>
        {!whatsappNumber && <p className="quote-notice">Falta configurar el número de WhatsApp para pedir presupuesto.</p>}
        {added && <p className="detail-cart-feedback" role="status">Agregado al carrito</p>}
        {quoting && <p className="detail-cart-feedback" role="status">Actualizando combo…</p>}
        {quoteError && <p role="alert">No pudimos actualizar el combo. Reintentá con Pedir presupuesto.</p>}
      </div>
    </div>
  </section>
}

export function ComboDetailPage() {
  const { id } = useParams()
  if (!validComboId(id)) return <UnavailableCombo />
  return <ComboDetail key={id} id={id} />
}
