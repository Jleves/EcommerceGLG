import { useEffect, useRef, useState } from 'react'
import { RequestError } from '../../../auth/components/RequestError.jsx'
import { formatPrice } from '../../../public/formatPrice.js'
import { ComboForm } from '../components/ComboForm.jsx'
import { ComboImageManager } from '../components/ComboImageManager.jsx'
import { createCombo, deleteCombo, getCombo, listCombos, setComboPublication, updateCombo } from '../services/comboService.js'

const states = {
  DRAFT: { label: 'Borrador', action: 'Publicar', publicado: true },
  PUBLISHED: { label: 'Publicado', action: 'Pausar', publicado: false },
  PAUSED: { label: 'Pausado', action: 'Reactivar', publicado: true },
}
const button = 'rounded-lg border border-slate-300 px-3 py-2 text-sm font-semibold disabled:opacity-50'
const actionButton = 'rounded-lg bg-emerald-700 px-4 py-2 font-semibold text-white disabled:opacity-50'

export function ComboManagementPage() {
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const listKey = `${page}:${revision}`
  const [result, setResult] = useState(null)
  const current = result?.key === listKey ? result : null
  const [view, setView] = useState(null)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState(null)
  const [review, setReview] = useState(null)
  const [notice, setNotice] = useState('')
  const inFlight = useRef(false)
  const deleteDialog = useRef(null)
  const formTitle = useRef(null)
  const viewType = view?.type
  const editing = viewType === 'create' || viewType === 'edit'

  useEffect(() => {
    const controller = new AbortController()
    listCombos(page, { signal: controller.signal }).then((data) => {
      if (controller.signal.aborted) return
      const lastPage = Math.max(0, data.totalPages - 1)
      if (page > lastPage) setPage(lastPage)
      else setResult({ key: listKey, data })
    }, (error) => {
      if (!controller.signal.aborted) setResult({ key: listKey, error })
    })
    return () => controller.abort()
  }, [page, listKey])

  useEffect(() => {
    if (editing) formTitle.current?.focus()
    if (viewType === 'delete' && deleteDialog.current && !deleteDialog.current.open) {
      if (deleteDialog.current.showModal) deleteDialog.current.showModal()
      else deleteDialog.current.setAttribute('open', '')
    }
  }, [editing, viewType])

  function refresh() {
    setRevision((value) => value + 1)
  }

  function openView(nextView) {
    setNotice('')
    setError(null)
    setView(nextView)
  }

  function closeView() {
    if (inFlight.current || review) return
    setError(null)
    setView(null)
  }

  async function run(request, onSuccess, onFailure = setError) {
    if (inFlight.current) return
    inFlight.current = true
    setPending(true)
    setError(null)
    setNotice('')
    try {
      onSuccess(await request())
    } catch (error) {
      onFailure(error)
    } finally {
      inFlight.current = false
      setPending(false)
    }
  }

  function mutate(operation, request, onSuccess) {
    if (review) return
    run(request, (response) => {
      onSuccess(response)
      refresh()
    }, (error) => {
      setError(error)
      if (!error?.status || error.status >= 500) setReview(operation)
    })
  }

  function save(payload) {
    const combo = view.combo
    if (combo) {
      mutate({ type: 'edit', id: combo.id }, () => updateCombo(combo.id, payload), () => {
        setView(null)
        setNotice('Cambios guardados.')
      })
    } else {
      mutate({ type: 'create' }, () => createCombo(payload), (saved) => {
        setPage(0)
        setView({ type: 'gallery', combo: saved })
        setNotice('Borrador guardado.')
      })
    }
  }

  function changePublication(combo, publicado) {
    mutate({ type: 'publication', id: combo.id }, () => setComboPublication(combo.id, publicado), (saved) => {
      setNotice(`${saved.nombre} · ${states[saved.estado].label}.`)
    })
  }

  function remove(combo) {
    mutate({ type: 'delete', id: combo.id }, () => deleteCombo(combo.id), () => {
      setView(null)
      setNotice(`Se eliminó ${combo.nombre}.`)
    })
  }

  function reviewMutation() {
    if (review.type === 'create') {
      run(() => listCombos(0), (data) => {
        setPage(0)
        setResult({ key: `0:${revision}`, data })
        setReview(null)
        setNotice('Lista actual consultada. Revisá si el borrador ya existe antes de volver a guardarlo.')
      })
      return
    }
    run(() => getCombo(review.id), (combo) => {
      setReview(null)
      if (review.type === 'delete') {
        setView({ type: 'delete', combo })
        setNotice('El combo sigue en la lista. Confirmá el borrado si querés reintentar.')
      } else if (review.type === 'edit') {
        setView({ ...view, reviewed: combo })
        setNotice('Ficha actual consultada. Comparala con tus cambios antes de guardar otra vez.')
      } else {
        setNotice(`Estado actual de ${combo.nombre}: ${states[combo.estado].label}. Revisá la ficha antes de intentar otro cambio.`)
      }
      refresh()
    }, (error) => {
      if (error?.status !== 404) {
        setError(error)
        return
      }
      setReview(null)
      setView(null)
      setNotice('El combo ya fue retirado.')
      refresh()
    })
  }

  const feedback = <>
    {notice && <p role="status" className="rounded-lg bg-emerald-50 p-3 text-emerald-950">{notice}</p>}
    <RequestError error={error} />
    {review && <div className="grid justify-items-start gap-2 rounded-lg border border-amber-300 bg-amber-50 p-3">
      <p role="status">No pudimos confirmar el resultado. Consultá el estado actual antes de volver a enviar el cambio.</p>
      <button className={button} type="button" disabled={pending} onClick={reviewMutation}>Consultar estado actual</button>
    </div>}
  </>
  const listBlocked = Boolean(view || review || pending)

  return <section className="mx-auto grid max-w-5xl gap-5">
    <header className="flex flex-wrap items-center justify-between gap-3">
      <h1 className="text-3xl font-bold">Combos</h1>
      <button className={actionButton} type="button" disabled={listBlocked || !current?.data} onClick={() => openView({ type: 'create' })}>Crear combo</button>
    </header>

    {!editing && viewType !== 'delete' && feedback}
    {editing && <section className="grid gap-4 rounded-xl border p-4 sm:p-6" aria-labelledby="combo-form-title">
      <h2 ref={formTitle} tabIndex={-1} id="combo-form-title" className="text-xl font-bold">{view.combo ? `Editar ${view.combo.nombre}` : 'Nuevo combo'}</h2>
      {feedback}
      {view.reviewed && <div className="grid gap-1 rounded-lg bg-slate-50 p-3 text-sm">
        <h3 className="font-semibold">Datos guardados en el servidor</h3>
        <p>{view.reviewed.nombre} · {formatPrice(view.reviewed.precioReferencia)} · SKU {view.reviewed.skus.join(', ')}</p>
        <p className="whitespace-pre-line">{view.reviewed.descripcion}</p>
      </div>}
      <ComboForm combo={view.combo} error={error} pending={pending} needsReview={Boolean(review)} onCancel={closeView} onSubmit={save} />
    </section>}

    {!current ? <p role="status">Cargando combos…</p> : current.error ? <div className="grid justify-items-start gap-3">
      <RequestError error={current.error} />
      <button className={button} type="button" onClick={refresh}>Reintentar listado</button>
    </div> : <>
      {current.data.content.length === 0 ? <p role="status">No hay combos.</p> : <ul className="grid gap-3">
        {current.data.content.map((combo) => {
          const state = states[combo.estado]
          return <li key={combo.id} className="grid gap-2 rounded-xl border p-4">
            <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
              <h2 className="text-lg font-bold">{combo.nombre}</h2>
              <span className="rounded bg-slate-100 px-2 py-1 text-sm font-medium">{state.label}</span>
            </div>
            <p>{formatPrice(combo.precioReferencia)} · SKU {combo.skus.join(', ')}</p>
            <div className="flex flex-wrap gap-2">
              <button className={button} type="button" disabled={listBlocked} aria-label={`Editar ${combo.nombre}`} onClick={() => run(() => getCombo(combo.id), (fresh) => openView({ type: 'edit', combo: fresh }))}>Editar</button>
              <button className={button} type="button" disabled={listBlocked} aria-label={`Fotos de ${combo.nombre}`} onClick={() => openView({ type: 'gallery', combo })}>Fotos</button>
              <button className={button} type="button" disabled={listBlocked} aria-label={`${state.action} ${combo.nombre}`} onClick={() => changePublication(combo, state.publicado)}>{state.action}</button>
              <button className={`${button} text-red-800`} type="button" disabled={listBlocked} aria-label={`Eliminar ${combo.nombre}`} onClick={() => openView({ type: 'delete', combo })}>Eliminar</button>
            </div>
          </li>
        })}
      </ul>}
      {current.data.totalPages > 1 && <nav aria-label="Páginas de combos" className="flex items-center gap-3">
        <button className={button} type="button" disabled={listBlocked || page === 0} onClick={() => setPage(page - 1)}>Anterior</button>
        <span>Página {page + 1} de {current.data.totalPages}</span>
        <button className={button} type="button" disabled={listBlocked || page + 1 >= current.data.totalPages} onClick={() => setPage(page + 1)}>Siguiente</button>
      </nav>}
    </>}

    {viewType === 'gallery' && <ComboImageManager combo={view.combo} onClose={closeView} />}
    {viewType === 'delete' && <dialog ref={deleteDialog} aria-labelledby="combo-delete-title" aria-describedby="combo-delete-description" className="m-auto w-[min(94vw,30rem)] rounded-xl border-0 p-5 shadow-2xl backdrop:bg-slate-950/60" onCancel={(event) => { event.preventDefault(); closeView() }}>
      <div className="grid gap-4">
        <h2 id="combo-delete-title" className="text-xl font-bold">Eliminar {view.combo.nombre}</h2>
        <p id="combo-delete-description">Se eliminarán el combo y sus fotos de forma permanente.</p>
        {feedback}
        <div className="flex justify-end gap-3">
          <button className={button} type="button" disabled={pending || Boolean(review)} onClick={closeView}>Cancelar</button>
          <button className="rounded-lg bg-red-700 px-4 py-2 font-semibold text-white disabled:opacity-50" type="button" disabled={pending || Boolean(review)} onClick={() => remove(view.combo)}>Confirmar eliminación</button>
        </div>
      </div>
    </dialog>}
  </section>
}
