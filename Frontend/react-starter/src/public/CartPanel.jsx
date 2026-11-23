import { useCallback, useEffect, useRef, useState } from 'react'
import { IconShoppingCart, IconX, IconTrash } from '@tabler/icons-react'
import { formatPrice } from './formatPrice.js'
import { getPublicCombo, getPublicProduct } from './publicService.js'
import { useCart } from './cartContext.js'
import { cartLineKey, cartResourceKey, comboCartSnapshot, MAX_CART_QUANTITY, navigateToWhatsApp, productCartSnapshot } from './cartUtils.js'
import { whatsappNumber } from './publicConfig.js'

async function fetchCartResource(line, signal) {
  try {
    const data = line.type === 'combo'
      ? await getPublicCombo(line.comboId, { signal })
      : await getPublicProduct(line.productId, { signal })
    return { data }
  } catch (error) {
    return error?.status === 404 ? { missing: true } : { failed: true }
  }
}

function refreshedLine(line, result) {
  if (result.missing) return { missing: true }
  if (line.type === 'combo') return comboCartSnapshot(result.data)
  const variant = result.data.variantes.find((item) => item.id === line.variantId)
  return variant ? productCartSnapshot(result.data, variant) : { missing: true }
}

function QuantityInput({ line, setQuantity }) {
  const [draft, setDraft] = useState(String(line.quantity))
  useEffect(() => setDraft(String(line.quantity)), [line.quantity])
  function change(event) {
    const value = event.target.value
    setDraft(value)
    setQuantity(cartLineKey(line), value)
  }
  return <input type="number" min="1" max={MAX_CART_QUANTITY} value={draft} onChange={change} onBlur={() => setDraft(String(line.quantity))}
    onKeyDown={(event) => { if (event.key === 'Enter') event.currentTarget.blur() }} />
}

export function CartPanel() {
  const { lines, getLines, setQuantity, remove, replace } = useCart()
  const [open, setOpen] = useState(false)
  const [status, setStatus] = useState('idle')
  const opener = useRef(null)
  const closeButton = useRef(null)
  const panel = useRef(null)
  const activeRefresh = useRef(null)
  const count = lines.reduce((sum, line) => sum + line.quantity, 0)
  const total = lines.reduce((sum, line) => sum + (line.missing ? 0 : Number(line.unitPrice) * line.quantity), 0)
  const hasMissing = lines.some((line) => line.missing)

  const cancelRefresh = useCallback(() => {
    const operation = activeRefresh.current
    activeRefresh.current = null
    operation?.controller.abort()
    operation?.popup?.close()
  }, [])

  const refresh = useCallback(async ({ quote = false } = {}) => {
    if (activeRefresh.current) return
    if (!getLines().length) { setStatus('ready'); return }
    const controller = new AbortController()
    const { signal } = controller
    const popup = quote ? window.open('', '_blank') : null
    activeRefresh.current = { controller, popup }
    setStatus('loading')
    let navigated = false
    try {
      const results = new Map()
      // Check back after each batch for items added while its requests were pending.
      while (true) {
        const pending = new Map()
        for (const line of getLines()) {
          const resource = cartResourceKey(line)
          if (!results.has(resource)) pending.set(resource, line)
        }
        if (!pending.size) break
        const responses = await Promise.all([...pending].map(async ([key, line]) => [key, await fetchCartResource(line, signal)]))
        if (signal.aborted) return
        for (const [key, result] of responses) results.set(key, result)
      }

      let failed = false
      const replacements = new Map()
      for (const line of getLines()) {
        const result = results.get(cartResourceKey(line))
        if (result.failed) failed = true
        else replacements.set(cartLineKey(line), refreshedLine(line, result))
      }
      const updated = replace(replacements)
      setStatus(failed ? 'error' : 'ready')
      if (quote && !failed && updated.length && !updated.some((line) => line.missing)) {
        navigateToWhatsApp(popup, whatsappNumber, updated)
        navigated = true
      }
    } catch {
      if (!signal.aborted) setStatus('error')
    } finally {
      if (!signal.aborted) {
        activeRefresh.current = null
        if (!navigated) popup?.close()
      }
    }
  }, [getLines, replace])

  const close = useCallback(() => {
    cancelRefresh()
    setOpen(false)
    opener.current?.focus()
  }, [cancelRefresh])
  useEffect(() => {
    if (!open) return undefined
    refresh()
    closeButton.current?.focus()
    return cancelRefresh
  }, [open, refresh, cancelRefresh])
  useEffect(() => {
    if (!open) return undefined
    function onKey(event) { if (event.key === 'Escape') close() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [open, close])
  function keepFocus(event) {
    if (event.key !== 'Tab') return
    const controls = [...panel.current.querySelectorAll('button:not([disabled]), input:not([disabled]), a[href]')]
    const first = controls[0]
    const last = controls.at(-1)
    if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus() }
    else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus() }
  }
  function requestQuote() {
    if (!whatsappNumber || status !== 'ready' || getLines().some((line) => line.missing)) return
    refresh({ quote: true })
  }
  function removeLine(line) {
    remove(cartLineKey(line))
    if (!getLines().length) {
      cancelRefresh()
      setStatus('ready')
    }
  }

  return <>
    <button ref={opener} className="site-cart" type="button" aria-label={`Abrir carrito, ${count} ${count === 1 ? 'unidad' : 'unidades'}`} onClick={() => setOpen(true)}>
      <IconShoppingCart size={25} aria-hidden="true" />{count > 0 && <span className="site-cart-count" aria-hidden="true">{count}</span>}
    </button>
    {open && <div className="cart-overlay" onMouseDown={(event) => { if (event.target === event.currentTarget) close() }}>
      <aside ref={panel} className="cart-panel" role="dialog" aria-modal="true" aria-label="Mi carrito" onKeyDown={keepFocus}>
        <div className="cart-panel-heading"><h2>Mi carrito</h2><button ref={closeButton} type="button" onClick={close} aria-label="Cerrar carrito"><IconX size={22} /></button></div>
        {lines.length === 0 ? <div className="cart-empty"><IconShoppingCart size={40} aria-hidden="true" /><p>Tu carrito está vacío.</p><button type="button" onClick={close}>Seguir explorando</button></div> : <>
          <div className="cart-lines">{lines.map((line) => <article className="cart-line" key={cartLineKey(line)}>
            <div className="cart-line-image">{line.imageUrl ? <img src={line.imageUrl} alt="" /> : <IconShoppingCart size={25} aria-hidden="true" />}</div>
            <div className="cart-line-content"><strong>{line.name}</strong><span>{line.type === 'combo' ? 'Combo' : line.variantName}</span>
              {line.missing && <span className="cart-warning">Ya no está publicado</span>}
              {!line.missing && line.type === 'product' && <span className={line.available ? undefined : 'cart-warning'}>{line.available ? 'Disponible' : 'No disponible'}</span>}
              <div className="cart-line-controls"><label>Cantidad <QuantityInput line={line} setQuantity={setQuantity} /></label><button type="button" onClick={() => removeLine(line)} aria-label={line.type === 'combo' ? `Quitar combo ${line.name}` : `Quitar ${line.name}, ${line.variantName}`}><IconTrash size={18} /></button></div>
              {!line.missing && <span className="cart-line-subtotal">Subtotal: {formatPrice(Number(line.unitPrice) * line.quantity)}</span>}
            </div>
          </article>)}</div>
          <div className="cart-summary"><div><strong>Total orientativo</strong><strong>{formatPrice(total)}</strong></div><p>Precios orientativos. GLG confirmará el presupuesto.</p>
            {status === 'loading' && <p role="status">Actualizando carrito…</p>}
            {status === 'error' && <><p role="alert">No pudimos actualizar el carrito. Probá nuevamente.</p><button type="button" onClick={() => refresh()}>Reintentar</button></>}
            {hasMissing && <p role="alert">Quitá los artículos que ya no están publicados para pedir presupuesto.</p>}
            {!whatsappNumber && <p>Falta configurar el número de WhatsApp para pedir presupuesto.</p>}
            <button className="accent-button" type="button" disabled={!whatsappNumber || status !== 'ready' || hasMissing} onClick={requestQuote}>Pedir presupuesto</button>
          </div>
        </>}
      </aside>
    </div>}
  </>
}
