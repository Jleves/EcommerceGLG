import { apiRequest } from '../../../services/apiClient.js'
import { ENDPOINTS } from '../../../services/endpoints.js'

const catalog = ENDPOINTS.CATALOG
const mutationOptions = { retryAuth: false, retryCsrf: false }

export function listCombos(page = 0, { signal } = {}) {
  const query = new URLSearchParams({ page: String(page), size: '20' })
  return apiRequest(`${catalog.COMBOS}?${query}`, { signal })
}

export function getCombo(id, { signal } = {}) {
  return apiRequest(catalog.COMBO(id), { signal })
}

export function createCombo(body) {
  return apiRequest(catalog.COMBOS, { ...mutationOptions, method: 'POST', body, expectedStatus: 201 })
}

export function updateCombo(id, body) {
  return apiRequest(catalog.COMBO(id), { ...mutationOptions, method: 'PUT', body })
}

export function setComboPublication(id, publicado) {
  return apiRequest(catalog.COMBO_PUBLICATION(id), { ...mutationOptions, method: 'PUT', body: { publicado } })
}

export function deleteCombo(id) {
  return apiRequest(catalog.COMBO(id), { ...mutationOptions, method: 'DELETE', expectedStatus: 204 })
}

export function listComboImages(id, { signal } = {}) {
  return apiRequest(catalog.COMBO_IMAGES(id), { signal })
}

export function uploadComboImage(id, file) {
  const body = new FormData()
  body.append('file', file)
  return apiRequest(catalog.COMBO_IMAGES(id), { ...mutationOptions, method: 'POST', body, expectedStatus: 201 })
}

export function setPrimaryComboImage(id, imageId) {
  return apiRequest(catalog.COMBO_IMAGE_PRIMARY(id, imageId), { ...mutationOptions, method: 'PUT' })
}

export function reorderComboImages(id, imageIds) {
  return apiRequest(catalog.COMBO_IMAGES_ORDER(id), { ...mutationOptions, method: 'PUT', body: { imageIds } })
}

export function deleteComboImage(id, imageId) {
  return apiRequest(catalog.COMBO_IMAGE(id, imageId), { ...mutationOptions, method: 'DELETE', expectedStatus: 204 })
}
