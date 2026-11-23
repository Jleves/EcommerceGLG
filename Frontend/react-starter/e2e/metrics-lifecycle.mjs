import { randomUUID } from 'node:crypto'
import { join } from 'node:path'
import { chromium, expect, firefox, webkit } from '@playwright/test'
import { createServer } from 'vite'

const browserName = process.env.METRICS_BROWSER ?? 'chromium'
const engine = { chromium, edge: chromium, firefox, webkit }[browserName]
const api = process.env.METRICS_TEST_API
const controlUrl = process.env.METRICS_TEST_CONTROL
const controlKey = process.env.METRICS_TEST_CONTROL_KEY
const visualDir = process.env.METRICS_TEST_VISUAL_DIR
if (!api || !controlUrl || !controlKey || !visualDir || !engine) {
  throw new Error('Run metrics-lifecycle.mjs from MetricsBrowserIT with a supported METRICS_BROWSER.')
}

const publicApi = '/api/public'
const products = publicApi + '/products'
const session = publicApi + '/metrics/session'
const confirm = session + '/confirm'
const activity = publicApi + '/metrics/activity'
const events = publicApi + '/metrics/events'
const summary = '/api/admin/metrics/summary'
const dashboard = '/app/admin/metrics'
const searchId = 'x-metrics-search-id'
const scenario = 'x-glg-browser-test'
const emptyTerm = 'zz-inexistente-t5'
const p1 = { id: 9951, name: 'Cemento gris T5' }
const p2 = { id: 9952, name: 'Cemento rápido T5' }
const category = { id: 9950, name: 'Construcción T5' }
const level1 = { id: 9951, name: 'Cementos T5' }
const level2 = { id: 9952, name: 'Cemento blanco T5' }
const dropped = new Set()
const server = await createServer({
  server: {
    host: '127.0.0.1', port: 0,
    proxy: { '/api': { target: api, changeOrigin: false, configure: testTransport } },
  },
})

// Only discard a successful response after the real request has completed in Spring.
function testTransport(proxy) {
  proxy.on('proxyReq', (request) => request.removeHeader(scenario))
  proxy.on('proxyRes', (backend, request, outgoing) => {
    const mode = request.headers[scenario]
    const { pathname, searchParams } = new URL(request.url, 'http://localhost')
    if (mode === 'block-cookie' && pathname === session && backend.statusCode === 200) {
      const cookies = backend.headers['set-cookie']
      if (cookies) backend.headers['set-cookie'] = cookies.filter((value) => !value.startsWith('GLG_METRICS='))
    }
    const lostSearch = mode === 'drop-search' && pathname === products && searchParams.get('q') === 'CEMENTO'
      && request.headers[searchId] && backend.statusCode === 200
    const lostEvent = mode === 'drop-event' && pathname === events && backend.statusCode === 204
    if ((lostSearch || lostEvent) && !dropped.has(mode)) {
      dropped.add(mode)
      outgoing.writeHead(503, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' })
      outgoing.end(JSON.stringify({ code: 'METRICS_UNAVAILABLE' }))
      backend.resume()
    }
  })
}

function pathOf(message) {
  return new URL(message.url()).pathname
}

async function checkpoint(action, ref = '') {
  const response = await fetch(`${controlUrl}/${action}`, {
    method: 'POST', headers: { 'X-Test-Key': controlKey }, body: ref, signal: AbortSignal.timeout(15_000),
  })
  const result = await response.text()
  if (!response.ok) throw new Error(`MySQL checkpoint ${action} failed: ${result}`)
  return new Date(result)
}

async function browserPage(context, time) {
  const page = await context.newPage()
  await page.clock.install({ time })
  return page
}

async function sessionRef(page) {
  const read = () => page.evaluate(() => JSON.parse(localStorage.getItem('glg-metrics-session'))?.active?.ref)
  await expect.poll(read).toBeTruthy()
  return read()
}

async function metricsCookie(context) {
  return (await context.cookies()).find(({ name }) => name === 'GLG_METRICS')
}

async function receive(page, path, action, status = 200, predicate = () => true) {
  const [response] = await Promise.all([
    page.waitForResponse((item) => pathOf(item) === path && item.status() === status && predicate(item)),
    action(),
  ])
  return response
}

async function submit(page, term) {
  await page.getByRole('textbox', { name: 'Buscar productos o marcas' }).fill(term)
  return receive(page, products, () => page.getByRole('button', { name: 'Buscar', exact: true }).click(),
    200, (item) => new URL(item.url()).searchParams.get('q') === term && Boolean(item.request().headers()[searchId]))
}

async function submitUnmeasured(page, term) {
  await page.getByRole('textbox', { name: 'Buscar productos o marcas' }).fill(term)
  const response = await receive(page, products, () => page.getByRole('button', { name: 'Buscar', exact: true }).click(),
    200, (item) => new URL(item.url()).searchParams.get('q') === term)
  expect(response.request().headers()[searchId]).toBeUndefined()
  await expect(page.getByText('2 resultados')).toBeVisible()
}

async function visitProduct(page, base, product, status = 204) {
  const response = await receive(page, events, () => page.goto(`${base}/products/${product.id}`), status,
    (item) => item.request().postDataJSON()?.productId === product.id)
  await expect(page.getByRole('heading', { name: product.name })).toBeVisible()
  return response.request().postDataJSON()
}

async function visitCategory(page, base, subcategory) {
  const suffix = subcategory ? `&subcategoriaId=${subcategory.id}` : ''
  await receive(page, events, () => page.goto(`${base}/catalog?categoriaId=${category.id}${suffix}`),
    204, (item) => item.request().postDataJSON()?.categoryId === category.id)
  await expect(page.getByRole('heading', { name: 'Materiales para tu obra' })).toBeVisible()
  if (subcategory) await expect(page.getByText(/No encontramos productos/)).toBeVisible()
}

async function login(page, base, role) {
  await page.goto(base + '/login')
  await page.getByLabel('Email', { exact: true }).fill(`${role}@example.com`)
  await page.getByLabel('Contraseña', { exact: true }).fill('metrics-browser-test-password')
  await page.getByRole('button', { name: 'Ingresar', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
}

async function openCartAndQuote(context, page) {
  const card = page.getByRole('article').filter({ has: page.getByRole('heading', { name: p2.name }) })
  const detail = `${products}/${p2.id}`
  await receive(page, detail, () => card.getByRole('button', { name: 'Agregar al carrito' }).click())
  await expect(card.getByText('Agregado al carrito')).toBeVisible()
  await receive(page, detail, () => page.getByRole('button', { name: /Abrir carrito, 1 unidad/ }).click())
  const cart = page.getByRole('dialog', { name: 'Mi carrito' })
  await expect(cart.getByText(p2.name)).toBeVisible()
  const quote = cart.getByRole('button', { name: 'Pedir presupuesto' })
  await expect(quote).toBeEnabled()
  let destination
  await context.route('https://wa.me/**', async (route) => {
    destination = new URL(route.request().url())
    await route.fulfill({ status: 200, body: 'Interceptado por la prueba' })
  })
  await quote.click()
  await expect.poll(() => destination?.searchParams.get('text')).toContain(p2.name)
  expect(destination.pathname).toMatch(/^\/\d+$/)
  await cart.getByRole('button', { name: 'Cerrar carrito' }).click()
}

async function publicInteractions(context, base, start) {
  const a = await browserPage(context, start)
  const firstSibling = await context.newPage()
  const bootstraps = []
  const confirmed = new Map()
  const searchActions = []
  const productEvents = []
  context.on('request', (request) => {
    if (pathOf(request) === session) bootstraps.push(request.postDataJSON().bootstrapId)
    if (pathOf(request) === products && request.headers()[searchId]) searchActions.push(request.headers()[searchId])
    if (pathOf(request) === events && request.postDataJSON()?.productId) productEvents.push(request.postDataJSON())
  })
  context.on('response', (response) => {
    if (pathOf(response) === confirm && response.ok()) confirmed.set(response.frame().page(), response)
  })
  await Promise.all([a.goto(base), firstSibling.goto(base)])
  await a.bringToFront()
  await a.getByRole('textbox', { name: 'Buscar productos o marcas' }).click()
  const ref = await sessionRef(a)
  await firstSibling.bringToFront()
  await firstSibling.getByRole('textbox', { name: 'Buscar productos o marcas' }).click()
  await expect.poll(() => confirmed.has(a) && confirmed.has(firstSibling)).toBe(true)
  const joined = confirmed.get(firstSibling)
  expect((await joined.json()).sessionRef).toBe(ref)
  expect(new Set(bootstraps).size).toBe(1)
  expect(await metricsCookie(context)).toMatchObject({ httpOnly: true, path: '/api/public' })
  await checkpoint('one')
  await firstSibling.close()
  await a.bringToFront()

  await a.setExtraHTTPHeaders({ [scenario]: 'drop-search' })
  const first = await submit(a, 'CEMENTO')
  await expect(a.getByText('2 resultados')).toBeVisible()
  const firstId = first.request().headers()[searchId]
  expect(dropped.has('drop-search')).toBe(true)
  expect(searchActions.length).toBeGreaterThanOrEqual(2)
  expect(new Set(searchActions)).toEqual(new Set([firstId]))
  await a.setExtraHTTPHeaders({})
  const second = await submit(a, 'cemento')
  expect(second.request().headers()[searchId]).not.toBe(firstId)
  await submit(a, emptyTerm)
  await expect(a.getByText(/No encontramos productos/)).toBeVisible()
  const deliberateRequests = searchActions.length
  expect(new Set(searchActions).size).toBe(3)
  await a.goBack()
  await expect(a.getByText('2 resultados')).toBeVisible()
  await a.reload()
  await expect(a.getByText('2 resultados')).toBeVisible()
  await a.goto(base + '/catalog?q=Paginacion')
  await expect(a.getByText('21 resultados')).toBeVisible()
  await receive(a, products, () => a.getByRole('button', { name: 'Siguiente' }).click(),
    200, (item) => new URL(item.url()).searchParams.get('page') === '1')
  await expect(a.getByText('Página 2 de 2')).toBeVisible()
  await a.goto(base + '/catalog?q=cemento')
  await expect(a.getByText('2 resultados')).toBeVisible()
  expect(searchActions).toHaveLength(deliberateRequests)
  await openCartAndQuote(context, a)
  expect(productEvents).toHaveLength(0)

  await a.setExtraHTTPHeaders({ [scenario]: 'drop-event' })
  const accepted = await visitProduct(a, base, p1)
  await a.setExtraHTTPHeaders({})
  expect(dropped.has('drop-event')).toBe(true)
  expect(productEvents.length).toBeGreaterThanOrEqual(2)
  expect(productEvents.every((event) => JSON.stringify(event) === JSON.stringify(accepted))).toBe(true)
  const xsrf = (await context.cookies()).find(({ name }) => name === 'XSRF-TOKEN').value
  const headers = { 'X-XSRF-TOKEN': xsrf }
  const duplicate = await Promise.all([1, 2].map(() => context.request.post(base + events, { headers, data: accepted })))
  expect(duplicate.map((response) => response.status())).toEqual([204, 204])
  expect((await context.request.post(base + events, { headers, data: { ...accepted, productId: p2.id } })).status()).toBe(409)
  await a.getByRole('radio', { name: 'T5-2' }).click()
  await expect(a.getByRole('radio', { name: 'T5-2' })).toBeChecked()
  await receive(a, events, () => a.reload(), 204, (item) => item.request().postDataJSON()?.productId === p1.id)
  await visitCategory(a, base, level2)
  await visitCategory(a, base, level1)
  await checkpoint('after-a')
  await a.close()
  return ref
}

async function assertRanking(page, table, row, count) {
  const ranking = page.getByRole('table', { name: table })
  const result = ranking.getByRole('row').filter({ has: page.getByRole('rowheader', { name: row }) })
  await expect(result.locator('td').last()).toHaveText(String(count))
}

async function checkDashboard(page, base, sessions, p1Count) {
  await page.goto(base + dashboard)
  await expect(page.getByRole('heading', { name: 'Métricas' })).toBeVisible()
  await expect(page.getByText('America/Buenos_Aires', { exact: true })).toBeVisible()
  const totals = page.locator('dl[aria-label="Totales del período"]')
  await expect(totals.locator('dd')).toHaveText([String(sessions), '3', '1'])
  await assertRanking(page, 'Términos más buscados', 'cemento', 2)
  await assertRanking(page, 'Términos sin resultados', emptyTerm, 1)
  await assertRanking(page, 'Productos más visitados', p1.name, p1Count)
  await assertRanking(page, 'Productos más visitados', p2.name, 1)
  await assertRanking(page, 'Categorías más visitadas', category.name, 2)
}

async function distribution(page, name, label, count) {
  const list = page.getByRole('list', { name })
  const row = list.getByRole('listitem').filter({ has: page.getByText(label, { exact: true }) })
  await expect(row.getByText(String(count), { exact: true })).toBeVisible()
}

async function drillDown(page, deleted = false) {
  await page.getByRole('button', { name: category.name }).focus()
  await page.keyboard.press('Enter')
  await assertRanking(page, 'Subcategorías de nivel 1', level1.name, 1)
  await expect(page.getByRole('heading', { name: 'Subcategorías de nivel 1' })).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(page.getByRole('button', { name: 'Todas las categorías' })).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(page.getByRole('button', { name: level1.name })).toBeFocused()
  await page.keyboard.press('Enter')
  await assertRanking(page, 'Subcategorías de nivel 2', deleted ? new RegExp(level2.name) : level2.name, 1)
  await expect(page.getByRole('heading', { name: 'Subcategorías de nivel 2' })).toBeFocused()
  if (deleted) await expect(page.getByText('Eliminado del catálogo')).toBeVisible()
}

async function responsiveDashboard(page, base) {
  for (const width of [360, 1280]) {
    await page.setViewportSize({ width, height: 800 })
    await checkDashboard(page, base, 4, 4)
    await expect.poll(() => page.locator('.metrics-dashboard').evaluate((element) => {
      const { ownerDocument } = element
      const view = ownerDocument.defaultView
      return {
        columns: view.getComputedStyle(element.querySelector('.metrics-columns')).gridTemplateColumns.split(' ').length,
        fits: ownerDocument.documentElement.scrollWidth <= view.innerWidth,
      }
    })).toEqual({ columns: width === 360 ? 1 : 2, fits: true })
    await page.screenshot({ path: join(visualDir, `panel-${width}.png`), fullPage: width === 1280, animations: 'disabled' })
    await drillDown(page)
    console.log(`Panel real: ${width} px, cifras, jerarquía y foco de teclado.`)
  }
}

async function roleAccess(browser, base, start) {
  const context = await browser.newContext()
  try {
    const page = await browserPage(context, start)
    const privateResponse = await context.request.get(base + summary)
    expect(privateResponse.status()).toBe(401)
    await login(page, base, 'user')
    await page.goto(base + dashboard)
    await expect(page).toHaveURL(/\/app\/profile$/)
    await expect(page.getByRole('link', { name: 'Métricas' })).toHaveCount(0)
    expect((await context.request.get(base + summary)).status()).toBe(403)
    expect(await metricsCookie(context)).toBeUndefined()
  } finally {
    await context.close()
  }
}

async function rejectedCredentials(browser, base, staff, event) {
  const measured = (await staff.cookies()).filter(({ name }) => ['GLG_METRICS', 'XSRF-TOKEN'].includes(name))
  const headers = { 'X-XSRF-TOKEN': measured.find(({ name }) => name === 'XSRF-TOKEN').value }
  const activityData = { sessionRef: event.sessionRef, activityAt: event.occurredAt }
  for (const scenario of ['EXPIRED', 'INVALID', 'REVOKED']) {
    const credential = process.env[`METRICS_TEST_${scenario}`]
    expect(Boolean(credential), scenario).toBe(true)
    const context = await browser.newContext()
    try {
      await context.addCookies([...measured, { name: 'ACCESS_TOKEN', value: credential, url: base, httpOnly: true }])
      for (const path of [products, products + '/9951', products + '/9951/related', publicApi + '/catalog', publicApi + '/offers']) {
        expect((await context.request.get(base + path)).status(), `${scenario} GET ${path}`).toBe(200)
      }
      for (const [path, data, status] of [
        [session, { bootstrapId: randomUUID(), activityAt: event.occurredAt }, 200],
        [confirm, activityData, 200], [activity, activityData, 204], [events, event, 204],
      ]) {
        expect((await context.request.post(base + path, { data })).status(), `${scenario} sin CSRF ${path}`).toBe(403)
        const response = await context.request.post(base + path, { headers, data })
        expect(response.status(), `${scenario} con CSRF ${path}`).toBe(status)
        if (status === 200) expect((await response.json()).sessionRef).toBe(event.sessionRef)
      }
      for (const path of ['/api/auth/me', summary]) {
        expect((await context.request.get(base + path)).status(), `${scenario} privado ${path}`).toBe(401)
      }
    } finally {
      await context.close()
    }
  }
}

async function captureUnavailable(browser, base, start, staffPage, staffContext) {
  const blocked = await browser.newContext({ extraHTTPHeaders: { [scenario]: 'block-cookie' } })
  try {
    const page = await browserPage(blocked, start)
    const denied = await receive(page, confirm, () => page.goto(base), 409)
    expect((await denied.json()).code).toBe('METRICS_COOKIE_UNAVAILABLE')
    await submitUnmeasured(page, 'cemento')
    await openCartAndQuote(blocked, page)
    expect(await metricsCookie(blocked)).toBeUndefined()
  } finally {
    await blocked.close()
  }

  const time = await checkpoint('capture-off')
  const switchedOff = await browser.newContext()
  try {
    const page = await browserPage(switchedOff, time)
    const disabled = await receive(page, session, () => page.goto(base))
    expect(await disabled.json()).toMatchObject({ status: 'DISABLED' })
    await submitUnmeasured(page, 'cemento')
    await openCartAndQuote(switchedOff, page)
    expect(await metricsCookie(switchedOff)).toBeUndefined()
    await checkpoint('four')
  } finally {
    await switchedOff.close()
    await checkpoint('capture-on')
  }

  await checkpoint('write-fails')
  try {
    const search = await submit(staffPage, 'cemento')
    expect(search.ok()).toBe(true)
    await expect(staffPage.getByText('2 resultados')).toBeVisible()
    await openCartAndQuote(staffContext, staffPage)
  } finally {
    await checkpoint('restore-write')
  }
  await checkpoint('four')
}

async function lifecycle(browser, base) {
  const a = await browser.newContext()
  const b = await browser.newContext()
  const admin = await browser.newContext()
  const staff = await browser.newContext()
  try {
    const originalRef = await publicInteractions(a, base, await checkpoint('start'))
    console.log('Pestañas iniciales, búsquedas, paginación, variantes y deduplicación comprobadas.')

    const midnight = await checkpoint('midnight')
    const bPage = await browserPage(b, midnight)
    await visitProduct(bPage, base, p1)
    await visitProduct(bPage, base, p2)
    await visitCategory(bPage, base)
    expect(await sessionRef(bPage)).not.toBe(originalRef)
    await bPage.close()
    await checkpoint('two')

    const adminPage = await browserPage(admin, midnight)
    await login(adminPage, base, 'admin')
    await checkDashboard(adminPage, base, 2, 2)
    await distribution(adminPage, 'Sesiones iniciadas por hora', '23:00', 1)
    await distribution(adminPage, 'Sesiones iniciadas por hora', '00:00', 1)
    await drillDown(adminPage)
    const reopened = await a.newPage()
    await reopened.clock.setSystemTime(await checkpoint('time'))
    await visitProduct(reopened, base, p1)
    expect(await sessionRef(reopened)).toBe(originalRef)
    const sibling = await a.newPage()
    await sibling.bringToFront()
    await visitProduct(sibling, base, p1)
    expect(await sessionRef(sibling)).toBe(originalRef)
    await sibling.close()
    await reopened.close()
    await checkpoint('two')

    const resumed = await a.newPage()
    await resumed.clock.setSystemTime(await checkpoint('after-inactivity', originalRef))
    await visitProduct(resumed, base, p1)
    expect(await sessionRef(resumed)).not.toBe(originalRef)
    await resumed.close()
    await checkpoint('three')

    const staffStart = await checkpoint('staff')
    const e = await browserPage(staff, staffStart)
    await login(e, base, 'super_admin')
    await expect(e.getByRole('link', { name: 'Métricas' })).toBeVisible()
    expect(await metricsCookie(staff)).toBeUndefined()
    await visitProduct(e, base, p1)
    const staffRef = await sessionRef(e)
    const cookie = await metricsCookie(staff)
    await e.goto(base + '/app/profile')
    await e.getByRole('button', { name: 'Cerrar sesión' }).click()
    await expect(e.getByLabel('Email', { exact: true })).toBeVisible()
    await login(e, base, 'super_admin')
    const repeated = await visitProduct(e, base, p1)
    expect(await sessionRef(e)).toBe(staffRef)
    expect((await metricsCookie(staff)).value).toBe(cookie.value)
    await checkpoint('four')
    console.log('Medianoche, inactividad y continuidad de captura al volver a autenticar al personal.')

    await roleAccess(browser, base, staffStart)
    await rejectedCredentials(browser, base, staff, repeated)
    await captureUnavailable(browser, base, staffStart, e, staff)
    console.log('Permisos, CSRF, cookie bloqueada, apagado y fallo MySQL con catálogo/WhatsApp disponibles.')

    await responsiveDashboard(e, base)
    await checkDashboard(e, base, 4, 4)
    await distribution(e, 'Sesiones iniciadas por hora', '23:00', 1)
    await distribution(e, 'Sesiones iniciadas por hora', '00:00', 2)
    await distribution(e, 'Sesiones iniciadas por hora', '01:00', 1)
    await distribution(e, 'Sesiones iniciadas por día de la semana', 'Martes', 1)
    await distribution(e, 'Sesiones iniciadas por día de la semana', 'Miércoles', 3)
    await checkpoint('delete-leaf')
    await checkDashboard(e, base, 4, 4)
    await drillDown(e, true)
    console.log('Cuatro sesiones y rankings conciliados con MySQL, incluido el nombre histórico tras borrar S2.')
  } finally {
    await Promise.all([a, b, admin, staff].map((context) => context.close()))
  }
}

let browser
try {
  await server.listen()
  const base = new URL(server.resolvedUrls.local[0]).origin
  browser = await engine.launch(browserName === 'edge' ? { channel: 'msedge' } : {})
  await lifecycle(browser, base)
} finally {
  await browser?.close()
  await server.close()
}
