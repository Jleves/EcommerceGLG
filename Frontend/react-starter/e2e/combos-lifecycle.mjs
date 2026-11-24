import { chromium, expect } from '@playwright/test'
import { readFile } from 'node:fs/promises'
import { join } from 'node:path'
import { createServer } from 'vite'

const {
  COMBOS_TEST_API: target,
  COMBOS_TEST_EMAIL: email,
  COMBOS_TEST_PASSWORD: password,
  COMBOS_TEST_OBJECTS: objects,
  COMBOS_TEST_FIRST_PHOTO: firstPhoto,
  COMBOS_TEST_SECOND_PHOTO: secondPhoto,
  COMBOS_BROWSER_CHANNEL: channel,
} = process.env

if (![target, email, password, objects, firstPhoto, secondPhoto].every(Boolean)) {
  throw new Error('Ejecutá combos-lifecycle.mjs desde ComboBrowserIT.')
}

const campaign = 'Combo Verano'
const otherCampaign = 'Combo de control'
const description = 'Incluye dos palas y un balde.'
const product = 'Cemento original'
const sku = 'CEM-50'
const storageKey = 'glg-public-cart-v1'
const administrativeCombos = '/api/catalog/combos'
const publicCombos = '/api/public/combos'
const publicProduct = '/api/public/products/1'

function receive(page, pathname, method, action) {
  return Promise.all([
    page.waitForResponse((response) =>
      new URL(response.url()).pathname === pathname && response.request().method() === method),
    action(),
  ]).then(([response]) => response)
}

async function json(response, status = 200) {
  expect(response.status(), response.url()).toBe(status)
  return response.json()
}

function gallery(page, name) {
  return page.getByRole('dialog', { name: 'Imágenes de ' + name })
}

async function createCombo(page, name) {
  await page.getByRole('button', { name: 'Crear combo' }).click()
  await page.getByLabel('Nombre', { exact: true }).fill(name)
  await page.getByLabel('Descripción', { exact: true }).fill(description)
  await page.getByLabel('Precio de referencia (ARS)').fill('1000')
  await page.getByLabel('SKU 1', { exact: true }).fill(sku)
  const create = await receive(page, administrativeCombos, 'POST',
    () => page.getByRole('button', { name: 'Guardar borrador' }).click())
  const draft = await json(create, 201)
  expect(draft).toMatchObject({ nombre: name, estado: 'DRAFT', skus: [sku] })
  await expect(gallery(page, name).getByText('Este combo todavía no tiene fotos.')).toBeVisible()
  return draft.id
}

async function upload(page, dialog, id, filePath) {
  await dialog.getByLabel('Nueva foto').setInputFiles(filePath)
  return receive(page, administrativeCombos + '/' + id + '/images', 'POST',
    () => dialog.getByRole('button', { name: 'Subir imagen', exact: true }).click())
}

async function publication(page, name, action, resultingAction) {
  await page.getByRole('button', { name: action + ' ' + name, exact: true }).click()
  await expect(page.getByRole('button', { name: resultingAction + ' ' + name, exact: true })).toBeEnabled()
}

async function remove(page, name) {
  await page.getByRole('button', { name: 'Eliminar ' + name }).click()
  const confirmation = page.getByRole('dialog', { name: 'Eliminar ' + name })
  await confirmation.getByRole('button', { name: 'Confirmar eliminación' }).click()
  await expect(page.getByText('Se eliminó ' + name + '.')).toBeVisible()
  await expect(page.getByRole('heading', { name, exact: true })).toHaveCount(0)
}

async function openPublicList(page, base, path, names) {
  const response = await receive(page, publicCombos, 'GET', () => page.goto(base + path))
  expect((await json(response)).content.map((item) => item.nombre)).toEqual(names)
  if (path === '/' && names.length === 0) {
    await expect(page.getByRole('region', { name: 'Encontrá tu combo ideal' })).toHaveCount(0)
  } else if (names.length === 0) {
    await expect(page.getByText('Por el momento no hay combos disponibles.')).toBeVisible()
  } else {
    await expect(page.locator('.combo-card').getByRole('heading')).toHaveText(names)
  }
}

async function expectUnavailable(page, base, id) {
  const response = await receive(page, publicCombos + '/' + id, 'GET',
    () => page.goto(base + '/combos/' + id))
  expect(response.status()).toBe(404)
  await expect(page.getByRole('heading', { name: 'Combo no disponible' })).toBeVisible()
}

async function addProductImage(staff, base) {
  expect((await staff.request.get(base + '/api/auth/csrf')).ok()).toBe(true)
  const csrf = (await staff.cookies()).find(({ name }) => name === 'XSRF-TOKEN')
  expect(csrf).toBeDefined()
  const response = await staff.request.post(base + '/api/catalog/products/1/images', {
    headers: { 'X-XSRF-TOKEN': decodeURIComponent(csrf.value) },
    multipart: { file: { name: 'cemento.png', mimeType: 'image/png', buffer: await readFile(firstPhoto) } },
  })
  return json(response, 201)
}

async function verifyQuote(button, messages, expected) {
  const count = messages.length
  await button.click()
  await expect.poll(() => messages.slice(count)).toEqual([expected])
}

async function run(browser, base) {
  const staff = await browser.newContext()
  const customer = await browser.newContext()
  const quotes = []
  for (const context of [staff, customer]) {
    await context.route('https://test-images.cloudfront.net/**', async (route) => {
      const key = new URL(route.request().url()).pathname
      const validKey = /^\/(?:combos|products)\/\d+\/images\/\d+\/[\da-f-]{36}\/(?:thumb|detail)\.webp$/
      if (!validKey.test(key)) return route.abort()
      await route.fulfill({ path: join(objects, key.slice(1)), contentType: 'image/webp' })
    })
    await context.route('https://wa.me/**', async (route) => {
      const url = new URL(route.request().url())
      expect(url.pathname).toMatch(/^\/\d+$/)
      quotes.push(url.searchParams.get('text'))
      await route.fulfill({ status: 200, body: 'Consulta interceptada por Playwright' })
    })
  }
  await customer.addInitScript(({ key, line }) => {
    if (localStorage.getItem(key) === null) localStorage.setItem(key, JSON.stringify([line]))
  }, { key: storageKey, line: { productId: '1', variantId: '1', name: 'Nombre anterior', quantity: '3', unitPrice: 400 } })

  const panel = await staff.newPage()
  const page = await customer.newPage()
  await panel.goto(base + '/login')
  await panel.getByLabel('Email', { exact: true }).fill(email)
  await panel.getByLabel('Contraseña', { exact: true }).fill(password)
  await panel.getByRole('button', { name: 'Ingresar', exact: true }).click()
  await expect(panel.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
  const originalImage = await addProductImage(staff, base)
  const original = await json(await customer.request.get(base + publicProduct))
  expect(original).toMatchObject({ nombre: product, images: [originalImage], variantes: [{ sku, precioReferencia: 500 }] })
  await panel.goto(base + '/app/catalog/combos')

  const id = await createCombo(panel, campaign)
  expect(id).toBe(original.id)
  await openPublicList(page, base, '/', [])
  await openPublicList(page, base, '/combos', [])
  await expectUnavailable(page, base, id)
  console.log('Combos local: signed in as USER; draft hidden in all public entry points.')

  const photos = gallery(panel, campaign)
  expect((await upload(panel, photos, id, firstPhoto)).status()).toBe(503)
  await expect(photos.getByRole('alert')).toContainText('No se pudo almacenar la imagen.')
  await expect(photos.getByRole('button', { name: 'Subir imagen', exact: true })).toBeDisabled()
  await photos.getByRole('button', { name: 'Consultar estado actual' }).click()
  await expect(photos.getByText(/Estado actual consultado/)).toBeVisible()
  await expect(photos.getByText('Este combo todavía no tiene fotos.')).toBeVisible()
  const first = await json(await upload(panel, photos, id, firstPhoto), 201)
  await expect(photos.getByText('Portada', { exact: true })).toBeVisible()
  const second = await json(await upload(panel, photos, id, secondPhoto), 201)
  await photos.getByRole('button', { name: 'Elegir portada para foto 2' }).click()
  await expect(photos.getByText('Portada actualizada.')).toBeVisible()
  await photos.getByRole('button', { name: 'Cerrar' }).click()
  await publication(panel, campaign, 'Publicar', 'Pausar')
  await openPublicList(page, base, '/', [campaign])
  const headings = page.getByRole('main').getByRole('heading', { level: 2 })
  const home = await headings.allTextContents()
  const combosHeading = home.indexOf('Encontrá tu combo ideal')
  expect(home.indexOf('Eso que buscás, a mejor precio')).toBeGreaterThanOrEqual(0)
  expect(combosHeading).toBeGreaterThan(home.indexOf('Eso que buscás, a mejor precio'))
  expect(home.indexOf('Todo para tu obra')).toBeGreaterThan(combosHeading)
  await openPublicList(page, base, '/combos', [campaign])
  const detail = await receive(page, publicCombos + '/' + id, 'GET',
    () => page.getByRole('link', { name: new RegExp(campaign) }).click())
  expect(await json(detail)).toMatchObject({
    descripcion: description, images: [{ id: first.id, primary: false }, { id: second.id, primary: true }],
  })
  await expect(page.getByRole('heading', { name: campaign })).toBeVisible()
  await expect(page.getByText(description)).toBeVisible()
  const cover = page.getByRole('img', { name: campaign + ', foto 2' })
  await expect(cover).toHaveAttribute('src', second.detailUrl)
  await expect.poll(() => cover.evaluate((image) => image.naturalWidth)).toBe(320)
  console.log('Combos local: 503 recovered; gallery and selected cover published.')

  const quantity = page.getByRole('spinbutton', { name: 'Cantidad' })
  await quantity.fill('2')
  const quote = page.getByRole('button', { name: 'Pedir presupuesto' })
  const intro = 'Hola, quisiera pedir un presupuesto:\n\n'
  const comboLine = 'Combo: ' + campaign + '\nCantidad: 2 combos'
  const productLine = 'Producto: ' + product + '\nCantidad: 3 unidades\nCódigo: ' + sku
  expect((await receive(page, publicCombos + '/' + id, 'GET',
    () => verifyQuote(quote, quotes, intro + comboLine))).status()).toBe(200)
  await page.getByRole('button', { name: 'Agregar al carrito' }).click()
  await expect(page.getByText('Agregado al carrito')).toBeVisible()

  const cart = page.getByRole('dialog', { name: 'Mi carrito' })
  const mixedQuote = cart.getByRole('button', { name: 'Pedir presupuesto' })
  const openCart = () => page.getByRole('button', { name: 'Abrir carrito, 5 unidades' }).click()
  await openCart()
  await expect(mixedQuote).toBeEnabled()
  await expect(cart.getByText(/\$\s*3\.500,00/)).toBeVisible()
  await cart.getByRole('button', { name: 'Cerrar carrito' }).click()
  await panel.getByRole('button', { name: 'Editar ' + campaign }).click()
  await panel.getByLabel('Precio de referencia (ARS)').fill('1500')
  await panel.getByRole('button', { name: 'Guardar cambios' }).click()
  await expect(panel.getByText('Cambios guardados.')).toBeVisible()
  await page.reload()
  await openCart()
  await expect(mixedQuote).toBeEnabled()
  await expect(cart.getByText(/\$\s*4\.500,00/)).toBeVisible()
  await expect(cart.getByRole('article').filter({ hasText: product }).getByRole('spinbutton')).toHaveValue('3')
  await expect(cart.getByRole('article').filter({ hasText: campaign }).getByRole('spinbutton')).toHaveValue('2')
  await verifyQuote(mixedQuote, quotes, intro + productLine + '\n\n' + comboLine)
  await cart.getByRole('button', { name: 'Cerrar carrito' }).click()
  console.log('Combos local: legacy cart preserved; mixed total 3500 -> 4500; both WhatsApp URLs intercepted.')

  await publication(panel, campaign, 'Pausar', 'Reactivar')
  await openPublicList(page, base, '/', [])
  await openPublicList(page, base, '/combos', [])
  await expectUnavailable(page, base, id)
  await openCart()
  await expect(cart.getByText('Ya no está publicado')).toBeVisible()
  await expect(mixedQuote).toBeDisabled()
  expect(quotes).toHaveLength(2)
  await cart.getByRole('button', { name: 'Quitar combo ' + campaign }).click()
  await expect(mixedQuote).toBeEnabled()
  await expect(cart.getByRole('article')).toHaveCount(1)

  const otherId = await createCombo(panel, otherCampaign)
  const otherPhotos = gallery(panel, otherCampaign)
  await json(await upload(panel, otherPhotos, otherId, secondPhoto), 201)
  await otherPhotos.getByRole('button', { name: 'Cerrar' }).click()
  await publication(panel, otherCampaign, 'Publicar', 'Pausar')
  await openPublicList(page, base, '/combos', [otherCampaign])
  await publication(panel, campaign, 'Reactivar', 'Pausar')
  await openPublicList(page, base, '/', [campaign, otherCampaign])
  await openPublicList(page, base, '/combos', [campaign, otherCampaign])
  await remove(panel, campaign)
  await expectUnavailable(page, base, id)
  await openPublicList(page, base, '/combos', [otherCampaign])
  await remove(panel, otherCampaign)
  await openPublicList(page, base, '/', [])
  expect(await json(await customer.request.get(base + publicProduct))).toEqual(original)
  console.log('Combos local: pause, quote block, reactivation order, deletion and original product verified.')
}

const server = await createServer({
  server: { host: '127.0.0.1', port: 0, proxy: { '/api': { target, changeOrigin: false } } },
})
let browser
try {
  await server.listen()
  const base = 'http://127.0.0.1:' + server.httpServer.address().port
  browser = await chromium.launch({ headless: true, ...(channel ? { channel } : {}) })
  console.log('Combos local: browser ' + browser.version())
  await run(browser, base)
} finally {
  try {
    await browser?.close()
  } finally {
    await server.close()
  }
}
