import { chromium, expect, firefox, webkit } from '@playwright/test'
import { createServer } from 'vite'

const browserName = process.env.METRICS_BROWSER ?? 'chromium'
const engines = { chromium, edge: chromium, firefox, webkit }
const metricsPath = '/api/public/metrics/'
const sessionPath = `${metricsPath}session`
const productList = '/api/public/products'
const detail = 'products/9901'
const searchId = 'x-metrics-search-id'
const scenario = 'x-glg-browser-test'
const discarded = new Set()

const server = await createServer({
  server: {
    host: 'localhost', port: 0,
    proxy: {
      '/api': { target: process.env.METRICS_TEST_API, changeOrigin: false, configure: testTransport },
    },
  },
})
await server.listen()
const base = server.resolvedUrls.local[0]

// Work at the proxy after the real browser request has reached Spring with its browser cookies.
function testTransport(proxy) {
  proxy.on('proxyReq', (request) => request.removeHeader(scenario))
  proxy.on('proxyRes', (backend, request, outgoing) => {
    if (backend.statusCode !== 200) return
    const mode = request.headers[scenario]
    const url = new URL(request.url, 'http://localhost')
    if (mode === 'block-cookie' && url.pathname === sessionPath) {
      const cookies = backend.headers['set-cookie']
      if (cookies) backend.headers['set-cookie'] = cookies.filter((cookie) => !cookie.startsWith('GLG_METRICS='))
      return
    }
    const bootstrap = mode === 'drop-bootstrap' && url.pathname === sessionPath
    const confirm = mode === 'drop-confirm' && url.pathname === `${sessionPath}/confirm`
    const search = mode === 'drop-search' && url.pathname === productList && url.searchParams.get('q') === 'zz-inexistente-t2'
    if (bootstrap || ((confirm || search) && !discarded.has(mode))) {
      discarded.add(mode)
      // A gateway failure hides the committed reply and leaves the retry observable in the app.
      outgoing.writeHead(503, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' })
      outgoing.end(JSON.stringify({ code: 'METRICS_UNAVAILABLE' }))
      backend.resume()
    }
  })
}

function onPath(message, path) {
  return new URL(message.url()).pathname === path
}

async function waitForSession(page) {
  await expect.poll(() => page.evaluate(() => JSON.parse(localStorage.getItem('glg-metrics-session'))?.active?.ref)).toBeTruthy()
  return page.evaluate(() => JSON.parse(localStorage.getItem('glg-metrics-session')).active.ref)
}

async function cookie(context) {
  return (await context.cookies(`${base}api/public/metrics/session`)).find(({ name }) => name === 'GLG_METRICS')
}

async function responseFor(page, path, action, status = 200) {
  const received = page.waitForResponse((response) => onPath(response, path) && response.status() === status)
  await action()
  return received
}

async function submit(page, term) {
  if (term != null) await page.getByRole('textbox', { name: 'Buscar productos o marcas' }).fill(term)
  await page.getByRole('button', { name: 'Buscar', exact: true }).click()
}

async function sharedTabsAndInteractions(browser) {
  const context = await browser.newContext()
  let a = await context.newPage()
  const b = await context.newPage()
  const bootstraps = []
  const identified = []
  const verified = new Set()
  const resolutions = []
  context.on('request', (request) => {
    if (onPath(request, sessionPath)) bootstraps.push(request.postDataJSON().bootstrapId)
    if (onPath(request, productList) && request.headers()[searchId]) identified.push(request.headers()[searchId])
  })
  context.on('response', (response) => {
    if (onPath(response, `${sessionPath}/confirm`) && response.ok()) verified.add(response.frame().page())
    if (onPath(response, sessionPath) && response.ok()) resolutions.push(response)
  })
  await Promise.all([a.goto(base), b.goto(base)])
  await a.bringToFront()
  await a.getByRole('textbox', { name: 'Buscar productos o marcas' }).click()
  const ref = await waitForSession(a)
  await b.bringToFront()
  // If the engine initially hides one tab, a real interaction verifies its cookie.
  await b.getByRole('textbox', { name: 'Buscar productos o marcas' }).click()
  await expect.poll(() => verified.has(a) && verified.has(b)).toBe(true)
  expect(await waitForSession(b)).toBe(ref)
  expect(new Set(bootstraps).size).toBe(1)
  expect(resolutions).toHaveLength(1)
  expect(await cookie(context)).toMatchObject({ httpOnly: true, path: '/api/public' })
  // The WebKit Windows cookie inspector can omit SameSite, so inspect the actual response.
  const setCookie = (await resolutions[0].headerValues('set-cookie')).find((header) => header.startsWith('GLG_METRICS='))
  expect(setCookie).toMatch(/^GLG_METRICS=.*; Path=\/api\/public; Max-Age=2400;/i)
  expect(setCookie).toMatch(/; HttpOnly; SameSite=Lax/i)
  expect(setCookie).not.toMatch(/; Domain=/i)

  await b.close()
  await a.close()
  const later = await context.newPage()
  const reopened = await responseFor(later, `${sessionPath}/confirm`, () => later.goto(base))
  expect((await reopened.json()).sessionRef).toBe(ref)
  // Wait until React's coordinator has consumed the reply under the origin lock.
  await later.evaluate(() => navigator.locks.request('glg-metrics-session', () => {}))
  expect(await waitForSession(later)).toBe(ref)
  a = later
  await a.bringToFront()

  const firstSearch = await responseFor(a, productList, () => submit(a, 'cemento t2'))
  await expect(a.getByText('1 resultados')).toBeVisible()
  const secondSearch = await responseFor(a, productList, () => submit(a))
  await expect(a.getByText('1 resultados')).toBeVisible()
  const firstId = await firstSearch.request().headerValue(searchId)
  const secondId = await secondSearch.request().headerValue(searchId)
  expect(firstId).toBeTruthy()
  expect(secondId).toBeTruthy()
  expect(secondId).not.toBe(firstId)
  expect(new Set(identified).size).toBe(2)
  const beforeLoss = identified.length

  // A lost response after commit makes React retry this same action.
  await a.setExtraHTTPHeaders({ [scenario]: 'drop-search' })
  await submit(a, 'zz-inexistente-t2')
  await expect(a.getByText(/No encontramos productos/)).toBeVisible({ timeout: 12_000 })
  expect(discarded.has('drop-search')).toBe(true)
  await a.setExtraHTTPHeaders({})
  const recovered = identified.slice(beforeLoss)
  expect(recovered.length).toBeGreaterThanOrEqual(2)
  expect(new Set(recovered).size).toBe(1)
  expect(new Set(identified).size).toBe(3)
  const beforeHistory = identified.length
  await a.goBack()
  await expect(a.getByText('1 resultados')).toBeVisible()
  await a.reload()
  await expect(a.getByText('1 resultados')).toBeVisible()
  expect(identified).toHaveLength(beforeHistory)

  for (const subcategory of [9903, 9904, 9902]) {
    await responseFor(a, `${metricsPath}events`, () => a.goto(`${base}catalog?categoriaId=9901&subcategoriaId=${subcategory}`), 204)
    await expect(a.getByText(/No encontramos productos/)).toBeVisible()
  }
  await responseFor(a, `${metricsPath}events`, () => a.goto(base + detail), 204)
  await expect(a.getByRole('heading', { name: 'Cemento T2' })).toBeVisible()
  await a.getByRole('radio', { name: 'T2-2' }).click()
  await expect(a).toHaveURL(/variantId=9902/)
  await expect(a.getByRole('radio', { name: 'T2-2' })).toBeChecked()
  await hiddenView(context, ref)
  await context.close()
}

async function hiddenView(context, ref) {
  // Headless tabs can all report visible. Control this input while retaining real browser HTTP and Web Locks.
  await context.addInitScript(() => {
    const { document, location } = globalThis
    if (!new URL(location.href).searchParams.has('testHidden')) return
    let visibility = 'hidden'
    Object.defineProperty(document, 'visibilityState', { get: () => visibility })
    globalThis.addEventListener('test-show', () => {
      visibility = 'visible'
      document.dispatchEvent(new Event('visibilitychange'))
    }, { once: true })
  })
  const page = await context.newPage()
  const metrics = []
  page.on('request', (request) => { if (request.url().includes(metricsPath)) metrics.push(request) })
  await page.goto(`${base}${detail}?testHidden=1`)
  await expect(page.getByRole('heading', { name: 'Cemento T2' })).toBeVisible()
  await page.evaluate(() => globalThis.dispatchEvent(new Event('test-show')))
  expect(metrics).toHaveLength(0)
  const event = await responseFor(page, `${metricsPath}events`, () => page.getByLabel('Cantidad').click(), 204)
  expect(event.request().postDataJSON().sessionRef).toBe(ref)
  await page.close()
}

async function recoverLostSessionResponses(browser) {
  const context = await browser.newContext()
  const first = await context.newPage()
  await first.setExtraHTTPHeaders({ [scenario]: 'drop-bootstrap' })
  const bootstrapIds = []
  const bootstrapPages = new Set()
  const confirmations = []
  context.on('request', (request) => {
    if (onPath(request, sessionPath)) {
      bootstrapIds.push(request.postDataJSON().bootstrapId)
      bootstrapPages.add(request.frame().page())
    }
    if (onPath(request, `${sessionPath}/confirm`)) confirmations.push(request.postDataJSON())
  })
  await first.goto(base, { waitUntil: 'domcontentloaded' })
  await expect.poll(() => discarded.has('drop-bootstrap')).toBe(true)
  await first.close()
  const second = await context.newPage()
  await second.setExtraHTTPHeaders({ [scenario]: 'drop-confirm' })
  await second.goto(base)
  await waitForSession(second)
  expect(discarded.has('drop-confirm')).toBe(true)
  expect(bootstrapPages).toEqual(new Set([first, second]))
  expect(new Set(bootstrapIds).size).toBe(1)
  expect(confirmations.length).toBeGreaterThanOrEqual(2)
  expect(confirmations.every((body) => JSON.stringify(body) === JSON.stringify(confirmations[0]))).toBe(true)
  await context.close()
}

async function unavailableMetrics(browser) {
  const blocked = await browser.newContext({ extraHTTPHeaders: { [scenario]: 'block-cookie' } })
  const page = await blocked.newPage()
  const attempts = []
  page.on('request', (request) => {
    if (onPath(request, sessionPath)) attempts.push(request.postDataJSON().bootstrapId)
  })
  const rejected = await responseFor(page, `${sessionPath}/confirm`, () => page.goto(base), 409)
  expect((await rejected.json()).code).toBe('METRICS_COOKIE_UNAVAILABLE')
  const beforeSearch = attempts.length
  const search = await responseFor(page, productList, () => submit(page, 'cemento t2'))
  expect(search.request().headers()[searchId]).toBeUndefined()
  await expect(page.getByText('1 resultados')).toBeVisible()
  expect(await cookie(blocked)).toBeUndefined()
  expect(new Set(attempts).size).toBe(1)
  expect(attempts).toHaveLength(beforeSearch)
  await blocked.close()

  const unsupported = await browser.newContext()
  await unsupported.addInitScript(() => Object.defineProperty(navigator, 'locks', { value: undefined }))
  const noLocks = await unsupported.newPage()
  const unsupportedRequests = []
  noLocks.on('request', (request) => { if (request.url().includes(metricsPath)) unsupportedRequests.push(request) })
  await noLocks.goto(base)
  await responseFor(noLocks, productList, () => submit(noLocks, 'cemento t2'))
  await expect(noLocks.getByText('1 resultados')).toBeVisible()
  expect(unsupportedRequests).toHaveLength(0)
  await unsupported.close()

  const offline = await browser.newContext()
  await offline.route(`**${metricsPath}**`, (route) => route.fulfill({ status: 503, json: { code: 'METRICS_UNAVAILABLE' } }))
  const available = await offline.newPage()
  await responseFor(available, sessionPath, () => available.goto(base), 503)
  await responseFor(available, productList, () => submit(available, 'cemento t2'))
  await expect(available.getByText('1 resultados')).toBeVisible()
  await offline.close()
}

async function staffBrowsing(browser) {
  for (const role of ['user', 'admin', 'super_admin']) {
    const context = await browser.newContext()
    const page = await context.newPage()
    const activity = []
    page.on('request', (request) => { if (request.url().includes(metricsPath)) activity.push(page.url()) })
    await page.goto(`${base}login`)
    await page.getByLabel('Email', { exact: true }).fill(`${role}@example.com`)
    await page.getByLabel('Contraseña', { exact: true }).fill('metrics-browser-test-password')
    await page.getByRole('button', { name: 'Ingresar', exact: true }).click()
    await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
    expect(activity).toHaveLength(0)

    await responseFor(page, `${metricsPath}events`, () => page.goto(base + detail), 204)
    const ref = await waitForSession(page)
    const originalCookie = await cookie(context)
    await page.goto(`${base}app/profile`)
    await page.getByRole('button', { name: 'Cerrar sesión' }).click()
    await expect(page.getByLabel('Email', { exact: true })).toBeVisible()
    await responseFor(page, `${metricsPath}events`, () => page.goto(base + detail), 204)
    expect(await waitForSession(page)).toBe(ref)
    expect((await cookie(context)).value).toBe(originalCookie.value)
    expect(activity.every((url) => new URL(url).pathname === '/products/9901')).toBe(true)
    await context.close()
  }
}

let browser
try {
  browser = await engines[browserName].launch(browserName === 'edge' ? { channel: 'msedge' } : {})
  await sharedTabsAndInteractions(browser)
  console.log(`${browserName}: Web Locks, cookie compartida, reapertura, búsqueda y jerarquía verificadas`)
  await recoverLostSessionResponses(browser)
  console.log(`${browserName}: bootstrap y confirmación recuperados tras pérdida de respuesta`)
  await unavailableMetrics(browser)
  console.log(`${browserName}: cookie bloqueada, Web Locks ausente y 503 con catálogo disponible`)
  await staffBrowsing(browser)
  console.log(`${browserName}: captura pública de los tres roles y continuidad tras logout`)
} finally {
  await browser?.close()
  await server.close()
}
