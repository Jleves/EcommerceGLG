import { beforeEach, describe, expect, it, vi } from 'vitest'
import { apiRequest } from '../../../services/apiClient.js'
import { createCombo, deleteCombo, deleteComboImage, getCombo, listComboImages, listCombos, reorderComboImages, setComboPublication, setPrimaryComboImage, updateCombo, uploadComboImage } from './comboService.js'

vi.mock('../../../services/apiClient.js', () => ({ apiRequest: vi.fn() }))

const base = '/api/catalog/combos'
const mutation = { retryAuth: false, retryCsrf: false }

describe('comboService', () => {
  beforeEach(() => vi.resetAllMocks())

  it('pagina las fichas administrativas y propaga la cancelación en las consultas', async () => {
    const signal = new AbortController().signal
    await listCombos(2, { signal })
    await getCombo(7, { signal })
    await listComboImages(7, { signal })
    expect(apiRequest).toHaveBeenNthCalledWith(1, `${base}?page=2&size=20`, { signal })
    expect(apiRequest).toHaveBeenNthCalledWith(2, `${base}/7`, { signal })
    expect(apiRequest).toHaveBeenNthCalledWith(3, `${base}/7/images`, { signal })
  })

  it('envía ficha, publicación y borrado con el contrato administrativo y en un solo intento', async () => {
    const body = { nombre: 'Obra', descripcion: 'Dos palas', precioReferencia: '250.50', skus: ['P-8'] }
    await createCombo(body)
    await updateCombo(7, body)
    await setComboPublication(7, true)
    await setComboPublication(7, false)
    await deleteCombo(7)
    expect(apiRequest).toHaveBeenNthCalledWith(1, base, { ...mutation, method: 'POST', expectedStatus: 201, body })
    expect(apiRequest).toHaveBeenNthCalledWith(2, `${base}/7`, { ...mutation, method: 'PUT', body })
    expect(apiRequest).toHaveBeenNthCalledWith(3, `${base}/7/publication`, { ...mutation, method: 'PUT', body: { publicado: true } })
    expect(apiRequest).toHaveBeenNthCalledWith(4, `${base}/7/publication`, { ...mutation, method: 'PUT', body: { publicado: false } })
    expect(apiRequest).toHaveBeenNthCalledWith(5, `${base}/7`, { ...mutation, method: 'DELETE', expectedStatus: 204 })
    expect(apiRequest).toHaveBeenCalledTimes(5)
  })

  it('manda el archivo como multipart y usa las rutas específicas de galería', async () => {
    const photo = new File(['imagen'], 'obra.png', { type: 'image/png' })
    await uploadComboImage(7, photo)
    await reorderComboImages(7, [12, 11])
    await setPrimaryComboImage(7, 12)
    await deleteComboImage(7, 11)
    expect(apiRequest).toHaveBeenNthCalledWith(1, `${base}/7/images`, { ...mutation, method: 'POST', expectedStatus: 201, body: expect.any(FormData) })
    expect([...apiRequest.mock.calls[0][1].body.entries()]).toEqual([['file', photo]])
    expect(apiRequest).toHaveBeenNthCalledWith(2, `${base}/7/images/order`, { ...mutation, method: 'PUT', body: { imageIds: [12, 11] } })
    expect(apiRequest).toHaveBeenNthCalledWith(3, `${base}/7/images/12/primary`, { ...mutation, method: 'PUT' })
    expect(apiRequest).toHaveBeenNthCalledWith(4, `${base}/7/images/11`, { ...mutation, method: 'DELETE', expectedStatus: 204 })
    expect(apiRequest).toHaveBeenCalledTimes(4)
  })
})
