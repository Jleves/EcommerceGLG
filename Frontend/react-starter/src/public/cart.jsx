import { useCallback, useEffect, useRef, useState } from 'react'
import { CartContext } from './cartContext.js'
import { cartLineKey, comboCartSnapshot, MAX_CART_QUANTITY, productCartSnapshot, validComboId, validQuantity } from './cartUtils.js'

const STORAGE_KEY = 'glg-public-cart-v1'

function readLine(line) {
  if (typeof line?.name !== 'string') return null
  const quantity = validQuantity(line.quantity)
  if (!quantity) return null

  if (line.type === 'combo') {
    const comboId = String(line.comboId)
    return validComboId(comboId) ? { ...line, comboId, quantity } : null
  }
  if (line.type != null && line.type !== 'product') return null
  const productId = Number(line.productId)
  const variantId = Number(line.variantId)
  if (!Number.isSafeInteger(productId) || !Number.isSafeInteger(variantId)) return null
  return { ...line, type: 'product', productId, variantId, quantity }
}

function readCart() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]')
    if (!Array.isArray(saved)) return []
    return saved.map(readLine).filter(Boolean)
  } catch {
    return []
  }
}

export function CartProvider({ children }) {
  const [lines, setLines] = useState(readCart)
  const latestLines = useRef(lines)
  useEffect(() => {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(lines)) } catch { /* Storage may be unavailable. */ }
  }, [lines])
  // A refresh can finish before React renders the latest cart edit.
  const getLines = useCallback(() => latestLines.current, [])
  const update = useCallback((change) => {
    const next = change(latestLines.current)
    latestLines.current = next
    setLines(next)
    return next
  }, [])
  const addLine = useCallback((snapshot, quantity) => {
    const amount = validQuantity(quantity)
    if (!amount) return false
    const key = cartLineKey(snapshot)
    update((current) => {
      const index = current.findIndex((line) => cartLineKey(line) === key)
      if (index < 0) return [...current, { ...snapshot, quantity: amount }]
      return current.map((line, position) => position === index
        ? { ...snapshot, quantity: Math.min(MAX_CART_QUANTITY, line.quantity + amount) }
        : line)
    })
    return true
  }, [update])
  const add = useCallback((product, variant, quantity) => addLine({
    type: 'product', productId: product.id, variantId: variant.id, ...productCartSnapshot(product, variant),
  }, quantity), [addLine])
  const addCombo = useCallback((comboId, combo, quantity) => addLine({
    type: 'combo', comboId, ...comboCartSnapshot(combo),
  }, quantity), [addLine])
  const setQuantity = useCallback((key, value) => {
    const amount = validQuantity(value)
    if (!amount) return
    update((current) => current.map((line) => cartLineKey(line) === key ? { ...line, quantity: amount } : line))
  }, [update])
  const remove = useCallback((key) => update((current) => current.filter((line) => cartLineKey(line) !== key)), [update])
  const replace = useCallback((replacements) => update((current) => current.map((line) => {
    const replacement = replacements.get(cartLineKey(line))
    return replacement ? { ...line, ...replacement } : line
  })), [update])
  return <CartContext.Provider value={{ lines, getLines, add, addCombo, setQuantity, remove, replace }}>{children}</CartContext.Provider>
}
