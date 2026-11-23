import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createCombo, deleteCombo, deleteComboImage, getCombo, listComboImages, listCombos, reorderComboImages, setComboPublication, setPrimaryComboImage, updateCombo, uploadComboImage } from '../services/comboService.js'
import { ComboManagementPage } from './ComboManagementPage.jsx'

vi.mock('../services/comboService.js')

const draft = { id: 7, nombre: 'Combo Obra', descripcion: 'Dos palas y un balde', precioReferencia: 250.5, skus: ['P-8', 'B-2'], estado: 'DRAFT' }
const published = { ...draft, estado: 'PUBLISHED' }
const paused = { ...draft, estado: 'PAUSED' }
const first = { id: 11, position: 1, primary: true, thumbnailUrl: 'https://cdn.test/11.webp' }
const second = { id: 12, position: 2, primary: false, thumbnailUrl: 'https://cdn.test/12.webp' }
const file = new File(['foto'], 'obra.png', { type: 'image/png' })

function listing(content, page = 0, totalElements = content.length, totalPages = Number(content.length > 0)) {
  return { content, page, size: 20, totalElements, totalPages }
}

function setup() {
  const user = userEvent.setup()
  render(<ComboManagementPage />)
  return user
}

async function fillDraft(user) {
  await user.type(screen.getByRole('textbox', { name: 'Nombre' }), draft.nombre)
  await user.type(screen.getByRole('textbox', { name: 'Descripción' }), draft.descripcion)
  await user.type(screen.getByRole('textbox', { name: 'Precio de referencia (ARS)' }), '250,50')
  await user.type(screen.getByRole('textbox', { name: 'SKU 1' }), ' P-8 ')
  await user.click(screen.getByRole('button', { name: 'Agregar SKU' }))
  await user.type(screen.getByRole('textbox', { name: 'SKU 2' }), 'B-2')
}

describe('ComboManagementPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    listCombos.mockResolvedValue(listing([draft]))
    getCombo.mockResolvedValue(draft)
    listComboImages.mockResolvedValue([])
  })

  it('guarda el borrador, abre su galería y permite subir, publicar, pausar y reactivar', async () => {
    listCombos.mockResolvedValueOnce(listing([]))
    createCombo.mockResolvedValue(draft)
    uploadComboImage.mockRejectedValueOnce({ status: 503, message: 'Almacenamiento no disponible.' })
      .mockImplementation(async () => { listComboImages.mockResolvedValue([first]); return first })
    setComboPublication.mockImplementation(async (_id, enabled) => {
      const saved = enabled ? published : paused
      listCombos.mockResolvedValue(listing([saved]))
      return saved
    })
    const user = setup()
    await screen.findByText('No hay combos.')
    await user.click(screen.getByRole('button', { name: 'Crear combo' }))
    await fillDraft(user)
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))
    expect(createCombo).toHaveBeenCalledExactlyOnceWith({ nombre: draft.nombre, descripcion: draft.descripcion, precioReferencia: '250.50', skus: draft.skus })

    const gallery = within(await screen.findByRole('dialog', { name: 'Imágenes de Combo Obra' }))
    await gallery.findByText('Este combo todavía no tiene fotos.')
    expect(listComboImages).toHaveBeenCalledWith(7, { signal: expect.any(AbortSignal) })
    await user.upload(gallery.getByLabelText('Nueva foto'), file)
    await user.click(gallery.getByRole('button', { name: 'Subir imagen' }))
    expect(await gallery.findByRole('alert')).toHaveTextContent('Almacenamiento no disponible.')
    expect(gallery.getByRole('button', { name: 'Subir imagen' })).toBeDisabled()
    expect(uploadComboImage).toHaveBeenCalledTimes(1)
    await user.click(gallery.getByRole('button', { name: 'Consultar estado actual' }))
    await gallery.findByText(/Estado actual consultado/)
    await user.upload(gallery.getByLabelText('Nueva foto'), file)
    await user.click(gallery.getByRole('button', { name: 'Subir imagen' }))
    expect(await gallery.findByText('Portada')).toBeInTheDocument()
    expect(uploadComboImage).toHaveBeenNthCalledWith(2, 7, file)
    await user.click(gallery.getByRole('button', { name: 'Cerrar' }))

    await user.click(screen.getByRole('button', { name: 'Publicar Combo Obra' }))
    await user.click(await screen.findByRole('button', { name: 'Pausar Combo Obra' }))
    await user.click(await screen.findByRole('button', { name: 'Reactivar Combo Obra' }))
    expect(await screen.findByText('Publicado', { exact: true })).toBeInTheDocument()
    expect(setComboPublication.mock.calls).toEqual([[7, true], [7, false], [7, true]])
  })

  it('valida los SKU y conserva la edición y su orden cuando el servidor la rechaza', async () => {
    updateCombo.mockRejectedValueOnce({ status: 400, message: 'Revisá los datos.', fieldErrors: [{ field: 'descripcion', message: 'Descripción rechazada.' }] })
      .mockResolvedValueOnce(draft)
    const user = setup()
    await user.click(await screen.findByRole('button', { name: 'Editar Combo Obra' }))
    const description = screen.getByRole('textbox', { name: 'Descripción' })
    const sku = screen.getByRole('textbox', { name: 'SKU 2' })
    await user.clear(description)
    await user.type(description, 'Incluye un balde reforzado')
    await user.clear(sku)
    await user.type(sku, ' p-8 ')
    const save = screen.getByRole('button', { name: 'Guardar cambios' })
    await user.click(save)
    expect(screen.getByRole('alert')).toHaveTextContent('Los SKU del combo no pueden estar repetidos.')
    expect(updateCombo).not.toHaveBeenCalled()

    await user.clear(sku)
    await user.type(sku, 'B-4')
    await user.click(save)
    expect(await screen.findByText('Descripción rechazada.')).toBeInTheDocument()
    expect(description).toHaveValue('Incluye un balde reforzado')
    expect(sku).toHaveValue('B-4')
    expect(updateCombo).toHaveBeenCalledExactlyOnceWith(7, { nombre: draft.nombre, descripcion: 'Incluye un balde reforzado', precioReferencia: '250.5', skus: ['P-8', 'B-4'] })
    await user.click(save)
    expect(await screen.findByText('Cambios guardados.')).toBeInTheDocument()
  })

  it('requiere los datos y restringe precio y cantidad de SKU antes de guardar', async () => {
    const user = setup()
    await screen.findByRole('button', { name: 'Editar Combo Obra' })
    await user.click(screen.getByRole('button', { name: 'Crear combo' }))
    const price = screen.getByRole('textbox', { name: 'Precio de referencia (ARS)' })
    const save = screen.getByRole('button', { name: 'Guardar borrador' })
    await user.click(save)
    expect(screen.getByText('Ingresá un nombre de hasta 160 caracteres.')).toBeInTheDocument()
    expect(screen.getByText('Ingresá una descripción de hasta 1.000 caracteres.')).toBeInTheDocument()
    expect(screen.getByText('Completá todos los SKU con hasta 160 caracteres.')).toBeInTheDocument()
    await user.type(price, '0,01')
    await user.click(save)
    expect(price).toHaveAttribute('aria-invalid', 'false')
    await user.type(price, '1')
    await user.click(save)
    expect(price).toHaveAttribute('aria-invalid', 'true')
    const add = screen.getByRole('button', { name: 'Agregar SKU' })
    for (let index = 1; index < 5; index++) await user.click(add)
    expect(add).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Quitar SKU 5' }))
    expect(add).toBeEnabled()
    expect(createCombo).not.toHaveBeenCalled()
  })

  it('reconsulta un orden actualizado antes de reintentar el cambio de portada', async () => {
    const reordered = [{ ...second, position: 1 }, { ...first, position: 2 }]
    listComboImages.mockResolvedValueOnce([first, second]).mockResolvedValue(reordered)
    reorderComboImages.mockResolvedValue(reordered)
    setPrimaryComboImage.mockRejectedValueOnce({ status: 409, message: 'No se pudo cambiar la portada.' })
      .mockImplementation(async () => {
        const current = [{ ...reordered[0], primary: true }, { ...reordered[1], primary: false }]
        listComboImages.mockResolvedValue(current)
        return current[0]
      })
    const user = setup()
    await user.click(await screen.findByRole('button', { name: 'Fotos de Combo Obra' }))
    await user.click(await screen.findByRole('button', { name: 'Subir imagen a portada' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo cambiar la portada.')
    expect(reorderComboImages).toHaveBeenCalledExactlyOnceWith(7, [12, 11])
    expect(reorderComboImages.mock.invocationCallOrder[0]).toBeLessThan(setPrimaryComboImage.mock.invocationCallOrder[0])
    expect(screen.getByRole('button', { name: 'Subir imagen a portada' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Consultar estado actual' }))
    await screen.findByText(/Estado actual consultado/)
    expect(screen.getByRole('img', { name: 'Foto 1 de Combo Obra' })).toHaveAttribute('src', second.thumbnailUrl)
    await user.click(screen.getByRole('button', { name: 'Elegir portada para foto 1' }))
    expect(await screen.findByText('Portada actualizada.')).toBeInTheDocument()
    expect(setPrimaryComboImage.mock.calls).toEqual([[7, 12], [7, 12]])
    expect(reorderComboImages).toHaveBeenCalledTimes(1)
    const firstPhoto = screen.getByRole('list', { name: 'Fotos del combo' }).children[0]
    expect(within(firstPhoto).getByText('Portada')).toBeInTheDocument()
  })

  it('muestra los conflictos de publicación sin portada y de quitar la última foto', async () => {
    setComboPublication.mockRejectedValueOnce({ status: 409, message: 'Para publicar el combo se necesita una portada disponible.' })
    listComboImages.mockResolvedValue([first])
    deleteComboImage.mockRejectedValueOnce({ status: 409, message: 'Un combo publicado debe conservar al menos una foto.' })
    const user = setup()
    await user.click(await screen.findByRole('button', { name: 'Publicar Combo Obra' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Para publicar el combo se necesita una portada disponible.')
    expect(screen.getByText('Borrador')).toBeInTheDocument()
    setComboPublication.mockImplementationOnce(async () => {
      listCombos.mockResolvedValue(listing([published]))
      return published
    })
    await user.click(screen.getByRole('button', { name: 'Publicar Combo Obra' }))
    await screen.findByRole('button', { name: 'Pausar Combo Obra' })
    await user.click(screen.getByRole('button', { name: 'Fotos de Combo Obra' }))
    await user.click(await screen.findByRole('button', { name: 'Borrar foto 1' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar borrado' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Un combo publicado debe conservar al menos una foto.')
    expect(screen.getByRole('img', { name: 'Foto 1 de Combo Obra' })).toBeInTheDocument()
  })

  it('pide confirmar el nombre, conserva al cancelar y corrige la página tras borrar', async () => {
    const other = { ...draft, id: 8, nombre: 'Combo Taller' }
    let removed = false
    listCombos.mockImplementation(async (page) => page === 0
      ? listing([other], 0, removed ? 20 : 21, removed ? 1 : 2)
      : listing(removed ? [] : [draft], 1, removed ? 20 : 21, removed ? 1 : 2))
    deleteCombo.mockImplementation(async () => { removed = true })
    const user = setup()
    await user.click(await screen.findByRole('button', { name: 'Siguiente' }))
    const remove = await screen.findByRole('button', { name: 'Eliminar Combo Obra' })
    await user.click(remove)
    const dialog = within(screen.getByRole('dialog', { name: 'Eliminar Combo Obra' }))
    await user.click(dialog.getByRole('button', { name: 'Cancelar' }))
    expect(remove).toBeEnabled()
    expect(deleteCombo).not.toHaveBeenCalled()
    await user.click(remove)
    await user.click(screen.getByRole('button', { name: 'Confirmar eliminación' }))
    expect(await screen.findByRole('heading', { name: 'Combo Taller' })).toBeInTheDocument()
    expect(deleteCombo).toHaveBeenCalledExactlyOnceWith(7)
    expect(listCombos.mock.calls.map(([page]) => page)).toEqual([0, 1, 1, 0])
    expect(screen.queryByRole('heading', { name: 'Combo Obra' })).not.toBeInTheDocument()
  })

  it('comprueba si un borrado incierto ya se aplicó antes de permitir otra mutación', async () => {
    deleteCombo.mockRejectedValueOnce({ status: 0, message: 'Se perdió la respuesta.' })
    getCombo.mockRejectedValueOnce({ status: 503, message: 'La consulta falló.' })
      .mockImplementationOnce(async () => {
        listCombos.mockResolvedValue(listing([]))
        throw { status: 404, message: 'El combo no existe.' }
      })
    const user = setup()
    await user.click(await screen.findByRole('button', { name: 'Eliminar Combo Obra' }))
    const confirm = screen.getByRole('button', { name: 'Confirmar eliminación' })
    await user.click(confirm)
    expect(await screen.findByRole('alert')).toHaveTextContent('Se perdió la respuesta.')
    expect(confirm).toBeDisabled()
    const review = screen.getByRole('button', { name: 'Consultar estado actual' })
    await user.click(review)
    expect(await screen.findByRole('alert')).toHaveTextContent('La consulta falló.')
    expect(confirm).toBeDisabled()
    await user.click(review)
    expect(await screen.findByText('El combo ya fue retirado.')).toBeInTheDocument()
    expect(await screen.findByText('No hay combos.')).toBeInTheDocument()
    expect(deleteCombo).toHaveBeenCalledExactlyOnceWith(7)
  })

  it('mantiene el formulario de alta mientras confirma un resultado incierto con el listado', async () => {
    listCombos.mockResolvedValueOnce(listing([])).mockResolvedValue(listing([draft]))
    createCombo.mockRejectedValueOnce({ status: 0, message: 'Se perdió la respuesta del alta.' })
    const user = setup()
    await screen.findByText('No hay combos.')
    await user.click(screen.getByRole('button', { name: 'Crear combo' }))
    await fillDraft(user)
    const save = screen.getByRole('button', { name: 'Guardar borrador' })
    await user.click(save)
    expect(await screen.findByRole('alert')).toHaveTextContent('Se perdió la respuesta del alta.')
    expect(save).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Consultar estado actual' }))
    expect(await screen.findByText(/Lista actual consultada/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: draft.nombre })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Nombre' })).toHaveValue(draft.nombre)
    expect(save).toBeEnabled()
    expect(createCombo).toHaveBeenCalledTimes(1)
  })

  it('permite comparar una edición incierta con la ficha vigente sin perder lo escrito', async () => {
    updateCombo.mockRejectedValueOnce({ status: 503, message: 'Se perdió la respuesta de edición.' })
    getCombo.mockResolvedValueOnce(draft).mockResolvedValueOnce({ ...draft, descripcion: 'Descripción guardada por otro operador' })
    const user = setup()
    await user.click(await screen.findByRole('button', { name: 'Editar Combo Obra' }))
    const description = screen.getByRole('textbox', { name: 'Descripción' })
    await user.clear(description)
    await user.type(description, 'Mi descripción en curso')
    const save = screen.getByRole('button', { name: 'Guardar cambios' })
    await user.click(save)
    expect(await screen.findByRole('alert')).toHaveTextContent('Se perdió la respuesta de edición.')
    expect(save).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Consultar estado actual' }))
    expect(await screen.findByText('Descripción guardada por otro operador')).toBeInTheDocument()
    expect(description).toHaveValue('Mi descripción en curso')
    expect(save).toBeEnabled()
    expect(updateCombo).toHaveBeenCalledTimes(1)
  })
})
