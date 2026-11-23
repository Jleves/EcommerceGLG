import { useId, useRef, useState } from 'react'
import { FormField } from '../../../auth/components/FormField.jsx'
import { fieldError } from '../../../auth/components/fieldErrors.js'

const pricePattern = /^\d{1,13}(?:\.\d{1,2})?$/
const button = 'rounded-lg border px-3 py-2 font-semibold disabled:opacity-50'

function validate({ nombre, descripcion, precioReferencia, skus }) {
  const errors = {}
  if (!nombre || nombre.length > 160) errors.nombre = 'Ingresá un nombre de hasta 160 caracteres.'
  if (!descripcion || descripcion.length > 1000) errors.descripcion = 'Ingresá una descripción de hasta 1.000 caracteres.'
  if (!pricePattern.test(precioReferencia) || Number(precioReferencia) <= 0) {
    errors.precioReferencia = 'Ingresá un precio positivo de hasta 13 enteros y 2 decimales.'
  }
  if (skus.some((sku) => !sku || sku.length > 160)) errors.skus = 'Completá todos los SKU con hasta 160 caracteres.'
  else if (new Set(skus.map((sku) => sku.toLowerCase())).size !== skus.length) errors.skus = 'Los SKU del combo no pueden estar repetidos.'
  return errors
}

export function ComboForm({ combo, error, pending, needsReview, onSubmit, onCancel }) {
  const id = useId()
  const [nombre, setNombre] = useState(combo?.nombre ?? '')
  const [descripcion, setDescripcion] = useState(combo?.descripcion ?? '')
  const [precio, setPrecio] = useState(String(combo?.precioReferencia ?? ''))
  const [skus, setSkus] = useState(() => (combo?.skus ?? ['']).map((value, key) => ({ value, key })))
  const nextSkuKey = useRef(skus.length)
  const [errors, setErrors] = useState({})
  const errorFor = (field) => errors[field] ?? fieldError(error, field)
  const descriptionError = errorFor('descripcion')

  function submit(event) {
    event.preventDefault()
    if (pending || needsReview) return
    const payload = {
      nombre: nombre.trim(),
      descripcion: descripcion.trim(),
      precioReferencia: precio.trim().replace(',', '.'),
      skus: skus.map(({ value }) => value.trim()),
    }
    const validation = validate(payload)
    setErrors(validation)
    if (Object.keys(validation).length === 0) onSubmit(payload)
  }

  function addSku() {
    const key = nextSkuKey.current++
    setSkus((previous) => [...previous, { key, value: '' }])
  }

  return <form className="grid gap-4" noValidate onSubmit={submit}>
    <fieldset className="grid gap-4" disabled={pending}>
      <FormField id={`${id}-name`} label="Nombre" maxLength={160} required value={nombre} error={errorFor('nombre')} onChange={(event) => setNombre(event.target.value)} />
      <label htmlFor={`${id}-description`} className="grid gap-2 text-sm font-semibold text-slate-700">
        Descripción
        <textarea id={`${id}-description`} className="rounded-xl border border-slate-300 px-3 py-2" rows={4} maxLength={1000} required value={descripcion} aria-invalid={Boolean(descriptionError)} aria-describedby={descriptionError ? `${id}-description-error` : undefined} onChange={(event) => setDescripcion(event.target.value)} />
        {descriptionError && <small id={`${id}-description-error`} className="text-red-700">{descriptionError}</small>}
      </label>
      <FormField id={`${id}-price`} label="Precio de referencia (ARS)" inputMode="decimal" required value={precio} error={errorFor('precioReferencia')} onChange={(event) => setPrecio(event.target.value)} />
      <fieldset className="grid gap-3" aria-describedby={`${id}-sku-help`}>
        <legend className="font-semibold">Códigos (SKU)</legend>
        <p id={`${id}-sku-help`} className="text-sm text-slate-600">Cargá de uno a cinco códigos en el orden en que deben aparecer.</p>
        {skus.map(({ key, value }, index) => <div className="flex items-end gap-2" key={key}>
          <div className="min-w-0 flex-1">
            <FormField id={`${id}-sku-${key}`} label={`SKU ${index + 1}`} maxLength={160} required value={value} error={errorFor(`skus[${index}]`)} onChange={(event) => setSkus(skus.map((sku) => sku.key === key ? { key, value: event.target.value } : sku))} />
          </div>
          {skus.length > 1 && <button className={button} type="button" onClick={() => setSkus(skus.filter((sku) => sku.key !== key))}>Quitar SKU {index + 1}</button>}
        </div>)}
        {errorFor('skus') && <p role="alert" className="text-sm text-red-700">{errorFor('skus')}</p>}
        <button className={`${button} justify-self-start`} type="button" disabled={skus.length === 5} onClick={addSku}>Agregar SKU</button>
      </fieldset>
    </fieldset>
    <div className="flex justify-end gap-3">
      <button className={button} type="button" disabled={pending || needsReview} onClick={onCancel}>Cancelar edición</button>
      <button className="rounded-lg bg-emerald-700 px-4 py-2 font-semibold text-white disabled:opacity-50" type="submit" disabled={pending || needsReview}>{pending ? 'Guardando…' : combo ? 'Guardar cambios' : 'Guardar borrador'}</button>
    </div>
  </form>
}
