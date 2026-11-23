export const MAX_CART_QUANTITY = 9999

export function validQuantity(value) {
  const number = Number(value)
  return Number.isSafeInteger(number) && number > 0 && number <= MAX_CART_QUANTITY ? number : null
}

export function validComboId(id) {
  return /^[1-9]\d{0,18}$/.test(id) && BigInt(id) <= 9_223_372_036_854_775_807n
}

export function cartResourceKey(line) {
  return line.type === 'combo' ? `combo:${line.comboId}` : `product:${line.productId}`
}

export function cartLineKey(line) {
  const resource = cartResourceKey(line)
  return line.type === 'combo' ? resource : `${resource}:${line.variantId}`
}

export function variantLabel(variant) {
  if (variant.caracteristicaNombre && variant.valor) return `${variant.caracteristicaNombre}: ${variant.valor}${variant.unidad ? ` ${variant.unidad}` : ''}`
  return variant.sku || `Opción ${variant.id}`
}

export function quoteVariantDetails(variant) {
  return {
    presentation: variant.caracteristicaNombre && variant.valor
      ? `${variant.caracteristicaNombre} ${variant.valor}${variant.unidad ? ` ${variant.unidad}` : ''}`
      : null,
    sku: variant.sku?.trim() || null,
  }
}

export function productCartSnapshot(product, variant) {
  return {
    name: product.nombre,
    variantName: variantLabel(variant),
    ...quoteVariantDetails(variant),
    unitPrice: variant.precioOferta ?? variant.precioReferencia,
    available: variant.disponible,
    imageUrl: product.primaryThumbnailUrl || product.images?.find((image) => image.primary)?.thumbnailUrl || null,
    missing: false,
  }
}

export function comboCartSnapshot(combo) {
  const cover = combo.images?.find((image) => image.primary) ?? combo.images?.[0]
  return { name: combo.nombre, unitPrice: combo.precioReferencia, imageUrl: cover?.thumbnailUrl ?? null, missing: false }
}

function quoteBlock(line) {
  if (line.type === 'combo') {
    return `Combo: ${line.name}\nCantidad: ${line.quantity} ${line.quantity === 1 ? 'combo' : 'combos'}`
  }
  return [
    `Producto: ${line.name}`,
    ...(line.presentation ? [`Presentación: ${line.presentation}`] : []),
    `Cantidad: ${line.quantity} ${line.quantity === 1 ? 'unidad' : 'unidades'}`,
    ...(line.sku ? [`Código: ${line.sku}`] : []),
  ].join('\n')
}

export function cartMessage(lines) {
  return `Hola, quisiera pedir un presupuesto:\n\n${lines.map(quoteBlock).join('\n\n')}`
}

export function navigateToWhatsApp(popup, phone, lines) {
  const url = `https://wa.me/${phone}?text=${encodeURIComponent(cartMessage(lines))}`
  if (popup) {
    popup.opener = null
    popup.location.href = url
  } else {
    window.location.href = url
  }
}
