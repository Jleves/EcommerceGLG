import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { StrictMode } from 'react'
import { MemoryRouter, useNavigate } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AppRouter } from '../app/AppRouter.jsx'
import { ApiClientError } from '../services/ApiClientError.js'
import { getPublicCatalog, getPublicProducts, getPublicProduct, getRelatedProducts, getPublicOffers, getPublicCombos, getPublicCombo } from './publicService.js'

const instrumentation = vi.hoisted(() => ({
  sample: vi.fn(), confirmedAt: vi.fn(), viewSession: vi.fn(), touchActivity: vi.fn(), sendEvent: vi.fn(),
}))
vi.mock('../metrics/metricsSession.js', () => ({ createMetricsSession: () => instrumentation }))
vi.mock('../metrics/metricsService.js', async (load) => {
  const original = await load()
  return { ...original, metricsService: { ...original.metricsService, sendEvent: instrumentation.sendEvent } }
})

vi.mock('./publicService.js', () => ({ getPublicCatalog: vi.fn(), getPublicProducts: vi.fn(), getPublicProduct: vi.fn(), getRelatedProducts: vi.fn(), getPublicOffers: vi.fn(), getPublicCombos: vi.fn(), getPublicCombo: vi.fn() }))

const catalog = { categories: [{ id: 3, nombre: 'Materiales', descripcion: 'Cemento y áridos', icono: 'materiales', activo: true }, { id: 4, nombre: 'Herramientas', descripcion: '', icono: 'tools', activo: true }], subcategories: [{ id: 11, categoriaId: 3, nombre: 'Cementos' }], facets: [{ id: 8, name: 'Marca', values: ['Acme'] }, { id: 9, name: 'Color', values: ['Gris'] }] }
const product = { id: 7, nombre: 'Cemento Portland', categoriaId: 3, precioReferencia: 1200, disponible: true, primaryThumbnailUrl: null, selectedVariantId: 12 }
const combo = { id: 7, nombre: 'Combo de obra', precioReferencia: 12345.5, primaryThumbnailUrl: '/portada-miniatura.webp' }
const comboDetail = { ...combo, descripcion: 'Dos bolsas de cemento\nUna pala', images: [
  { id: 21, position: 1, primary: false, thumbnailUrl: '/segunda-miniatura.webp', detailUrl: '/segunda.webp' },
  { id: 11, position: 2, primary: true, thumbnailUrl: '/portada-miniatura.webp', detailUrl: '/portada.webp' },
] }
const cartStorage = 'glg-public-cart-v1'
const legacyProductLine = { productId: '7', variantId: '12', name: 'Cemento anterior', quantity: '3', unitPrice: 900 }
const storedComboLine = { type: 'combo', comboId: '7', name: combo.nombre, quantity: 2, unitPrice: combo.precioReferencia }
const currentCement = { ...product, nombre: 'Cemento vigente', images: [], variantes: [
  { id: 12, precioReferencia: 1200, precioOferta: 800, disponible: true, caracteristicaNombre: 'Peso', valor: '50', unidad: 'kg', sku: 'CEM-50' },
] }

function deferred() {
  let resolve
  let reject
  const promise = new Promise((onResolve, onReject) => { resolve = onResolve; reject = onReject })
  return { promise, resolve, reject }
}

function mockQuotePopup() {
  const popup = { opener: window, location: { href: '' }, close: vi.fn() }
  vi.stubGlobal('open', vi.fn(() => popup))
  return popup
}

function comboPage(content = [], { page = 0, size = 20, totalElements = content.length } = {}) {
  return { content, page, size, totalElements, totalPages: Math.ceil(totalElements / size) }
}

function renderRoute(path) { return render(<MemoryRouter initialEntries={[path]}><AppRouter /></MemoryRouter>) }

function HistoryBack() {
  const navigate = useNavigate()
  return <button type="button" onClick={() => navigate(-1)}>Volver en historial</button>
}

describe('catálogo público', () => {
  it('muestra el hijo en navegación y filtro', async () => {
    const user = userEvent.setup()
    getPublicCatalog.mockResolvedValueOnce({ ...catalog, subcategories: [...catalog.subcategories, { id: 12, categoriaId: 3, nombre: 'Portland', subcategoriaPadreId: 11 }] })
    renderRoute('/catalog?categoriaId=3&subcategoriaId=12')
    expect(await screen.findByRole('combobox', { name: 'Subcategoría de segundo nivel' })).toHaveValue('12')
    expect(screen.getByRole('combobox', { name: 'Subcategoría' })).toHaveValue('11')
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    await user.click(within(nav).getByRole('button', { name: 'Desplegar categorías' }))
    expect(within(nav).getByRole('link', { name: 'Portland' })).toHaveAttribute('href', '/catalog?categoriaId=3&subcategoriaId=12')
  })
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals() })
  beforeEach(() => {
    vi.clearAllMocks()
    instrumentation.sample.mockReturnValue(null)
    localStorage.clear()
    getPublicCatalog.mockResolvedValue(catalog)
    getPublicProducts.mockResolvedValue({ content: [product], page: 0, size: 20, totalElements: 1, totalPages: 1 })
    getPublicOffers.mockResolvedValue({ content: [], page: 0, size: 6, totalElements: 0, totalPages: 0 })
    getPublicCombos.mockResolvedValue(comboPage())
    getPublicCombo.mockResolvedValue(comboDetail)
    getRelatedProducts.mockResolvedValue({ content: [] })
    getPublicProduct.mockResolvedValue({ ...product, descripcion: 'Para obra', images: [], caracteristicas: [], variantes: [{ id: 12, precioReferencia: 1200, disponible: true, caracteristicaNombre: 'Color', valor: 'Gris' }, { id: 13, precioReferencia: 1500, disponible: false, caracteristicaNombre: 'Color', valor: 'Blanco' }] })
  })

  it('permite navegar al hijo en el menú móvil y devuelve el foco al cerrar', async () => {
    const user = userEvent.setup()
    getPublicCatalog.mockResolvedValueOnce({ ...catalog, subcategories: [...catalog.subcategories, { id: 12, categoriaId: 3, nombre: 'Portland', subcategoriaPadreId: 11 }] })
    renderRoute('/')
    await screen.findAllByRole('link', { name: /Materiales/ })
    const trigger = screen.getByRole('button', { name: 'Abrir menú' })
    await user.click(trigger)
    const dialog = screen.getByRole('dialog', { name: 'Menú' })
    await user.click(within(dialog).getByRole('button', { name: 'Materiales' }))
    expect(within(dialog).getByRole('link', { name: 'Portland' })).toHaveAttribute('href', '/catalog?categoriaId=3&subcategoriaId=12')
    await user.keyboard('{Escape}')
    expect(trigger).toHaveFocus()
  })

  it('muestra el home público y solo enlaces listos', async () => {
    const { container } = renderRoute('/')
    expect(screen.getByRole('heading', { name: 'Los materiales de tu próxima historia.' })).toBeInTheDocument()
    expect((await screen.findAllByRole('link', { name: /Materiales/ }))[0]).toHaveAttribute('href', '/catalog?categoriaId=3')
    expect(screen.getByRole('link', { name: /Ver todas las ofertas/ })).toHaveAttribute('href', '/ofertas')
    expect([...container.querySelectorAll('main > section')].map((section) => section.className).indexOf('home-offers'))
      .toBeLessThan([...container.querySelectorAll('main > section')].map((section) => section.className).indexOf('home-categories'))
    expect(screen.queryByText('Mi carrito')).not.toBeInTheDocument()
    expect(screen.queryByText('Envíos')).not.toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Enterate de lo nuevo en GLG' })).toBeInTheDocument()
    expect(container.querySelector('.home-brands')?.nextElementSibling).toHaveClass('home-subscriptions')
  })

  it('muestra las siete marcas y abre el catálogo filtrado aunque la faceta no las incluya', async () => {
    const user = userEvent.setup()
    renderRoute('/')
    const brands = screen.getByRole('navigation', { name: 'Marcas con las que trabajamos' })
    const expected = [
      ['Cal Santa Bárbara', '/catalog?marca=Cal%20Santa%20B%C3%A1rbara'],
      ['Cunmalleu', '/catalog?marca=Cunmalleu'],
      ['Durlock', '/catalog?marca=Durlock'],
      ['EMTOP', '/catalog?marca=EMTOP'],
      ['Klaukol', '/catalog?marca=Klaukol'],
      ['Loma Negra', '/catalog?marca=Loma%20Negra'],
      ['Mapei', '/catalog?marca=Mapei'],
    ]
    expect(within(brands).getAllByRole('link')).toHaveLength(expected.length)
    for (const [name, href] of expected) {
      const link = within(brands).getByRole('link', { name: `Ver productos de ${name}` })
      expect(link).toHaveAttribute('href', href)
      expect(within(link).getByAltText(name)).toHaveAttribute('src', expect.stringContaining('.png'))
    }
    expect(screen.queryByText('Cargando marcas…')).not.toBeInTheDocument()
    await screen.findByLabelText('Categorías disponibles')
    expect(within(brands).getAllByRole('link')).toHaveLength(7)
    await user.click(within(brands).getByRole('link', { name: 'Ver productos de Mapei' }))
    await waitFor(() => expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ marca: 'Mapei' }), expect.anything()))
    expect(await screen.findByText('Cemento Portland')).toBeInTheDocument()
  })

  it('mantiene las marcas con error de catálogo y muestra el estado vacío al seguir un enlace', async () => {
    const user = userEvent.setup()
    getPublicCatalog.mockRejectedValueOnce(new Error('network'))
    getPublicProducts.mockResolvedValue({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })
    renderRoute('/')
    const brands = screen.getByRole('navigation', { name: 'Marcas con las que trabajamos' })
    expect(within(brands).getAllByRole('link')).toHaveLength(7)
    await screen.findByText('No pudimos cargar las categorías. Probá nuevamente más tarde.')
    expect(within(brands).getAllByRole('link')).toHaveLength(7)
    await user.click(within(brands).getByRole('link', { name: 'Ver productos de Cal Santa Bárbara' }))
    await waitFor(() => expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ marca: 'Cal Santa Bárbara' }), expect.anything()))
    expect(await screen.findByText(/No encontramos productos con esos criterios/)).toBeInTheDocument()
  })

  it('muestra el acceso flotante a WhatsApp solo en el home', () => {
    const home = renderRoute('/')
    expect(screen.getByRole('link', { name: 'Chatear por WhatsApp' })).toHaveAttribute('href', 'https://wa.me/5492984400705')
    home.unmount()

    const catalogPage = renderRoute('/catalog')
    expect(screen.queryByRole('link', { name: 'Chatear por WhatsApp' })).not.toBeInTheDocument()
    catalogPage.unmount()

    renderRoute('/products/7')
    expect(screen.queryByRole('link', { name: 'Chatear por WhatsApp' })).not.toBeInTheDocument()
  })

  it('muestra toda la jerarquía en escritorio y filtra al navegar', async () => {
    const user = userEvent.setup()
    getPublicCatalog.mockResolvedValueOnce({ ...catalog, subcategories: [...catalog.subcategories, { id: 12, categoriaId: 4, nombre: 'Taladros' }] })
    renderRoute('/')
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    const categoriesLink = within(nav).getByRole('link', { name: 'Categorías' })
    fireEvent.mouseEnter(categoriesLink)
    await within(nav).findByRole('link', { name: 'Materiales' })
    expect(within(nav).getByRole('link', { name: 'Taladros' })).toHaveAttribute('href', '/catalog?categoriaId=4&subcategoriaId=12')
    expect(within(nav).getByRole('link', { name: 'Materiales' })).toHaveAttribute('href', '/catalog?categoriaId=3')
    const subcategory = within(nav).getByRole('link', { name: 'Cementos' })
    expect(subcategory).toHaveAttribute('href', '/catalog?categoriaId=3&subcategoriaId=11')
    subcategory.focus()
    await user.keyboard('{Escape}')
    expect(within(nav).queryByRole('link', { name: 'Cementos' })).not.toBeInTheDocument()
    fireEvent.mouseEnter(within(nav).getByRole('link', { name: 'Categorías' }))
    await user.click(within(nav).getByRole('link', { name: 'Cementos' }))
    await waitFor(() => expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ categoriaId: '3', subcategoriaId: '11' }), expect.anything()))
  })

  it('abre con teclado y cierra al salir del nav desktop', async () => {
    const user = userEvent.setup()
    renderRoute('/')
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    const trigger = within(nav).getByRole('link', { name: 'Categorías' })
    trigger.focus()
    expect(await within(nav).findByRole('link', { name: 'Cementos' })).toBeInTheDocument()
    fireEvent.mouseLeave(nav.querySelector('.site-nav-inner'))
    expect(within(nav).queryByRole('link', { name: 'Cementos' })).not.toBeInTheDocument()
    await user.click(within(nav).getByRole('button', { name: 'Desplegar categorías' }))
    expect(within(nav).getByRole('link', { name: 'Cementos' })).toBeInTheDocument()
  })

  it('destaca el acceso a ofertas y cierra el mega menú con cursor o foco', async () => {
    const user = userEvent.setup()
    renderRoute('/')
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    const categoriesLink = within(nav).getByRole('link', { name: 'Categorías' })
    const offers = within(nav).getByRole('link', { name: 'NUESTRAS OFERTAS' })
    expect(offers).toHaveAttribute('href', '/ofertas')
    fireEvent.mouseEnter(categoriesLink)
    expect(await within(nav).findByRole('link', { name: 'Cementos' })).toBeInTheDocument()
    fireEvent.mouseEnter(offers)
    expect(within(nav).queryByRole('link', { name: 'Cementos' })).not.toBeInTheDocument()
    fireEvent.mouseEnter(categoriesLink)
    expect(within(nav).getByRole('link', { name: 'Cementos' })).toBeInTheDocument()
    categoriesLink.focus()
    await user.tab()
    await user.tab()
    expect(offers).toHaveFocus()
    expect(within(nav).queryByRole('link', { name: 'Cementos' })).not.toBeInTheDocument()
    await user.click(offers)
    expect(await screen.findByRole('heading', { name: 'Ofertas', level: 1 })).toBeInTheDocument()
    expect(offers).toHaveAttribute('aria-current', 'page')
  })

  it('ubica Combos entre Ofertas y Contacto en escritorio y cierra el mega menú', async () => {
    const user = userEvent.setup()
    renderRoute('/')
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    const categoriesLink = within(nav).getByRole('link', { name: 'Categorías' })
    const offers = within(nav).getByRole('link', { name: 'NUESTRAS OFERTAS' })
    const combos = within(nav).getByRole('link', { name: 'Combos' })
    const contact = within(nav).getByRole('link', { name: 'Contacto' })
    expect(contact).toHaveAttribute('href', '/contacto')
    expect(offers.nextElementSibling).toBe(combos)
    expect(combos.nextElementSibling).toBe(contact)
    expect(combos).toHaveAttribute('href', '/combos')
    expect(screen.getByRole('banner').querySelector('.site-main-header .site-offers-mobile')).toHaveAttribute('href', '/ofertas')
    fireEvent.mouseEnter(categoriesLink)
    expect(await within(nav).findByRole('link', { name: 'Cementos' })).toBeInTheDocument()
    fireEvent.mouseEnter(contact)
    expect(within(nav).queryByRole('link', { name: 'Cementos' })).not.toBeInTheDocument()
    await user.click(within(nav).getByRole('button', { name: 'Desplegar categorías' }))
    expect(within(nav).getByRole('link', { name: 'Cementos' })).toBeInTheDocument()
    await user.tab()
    expect(offers).toHaveFocus()
    await user.tab()
    expect(combos).toHaveFocus()
    await user.keyboard('{Enter}')
    expect(await screen.findByRole('heading', { name: 'Combos', level: 1 })).toBeInTheDocument()
    expect(combos).toHaveAttribute('aria-current', 'page')
    await user.tab()
    expect(contact).toHaveFocus()
    expect(within(nav).queryByRole('link', { name: 'Cementos' })).not.toBeInTheDocument()
    await user.click(contact)
    expect(await screen.findByRole('heading', { name: 'Encontranos en General Roca' })).toBeInTheDocument()
    expect(contact).toHaveAttribute('aria-current', 'page')
  })

  it('mantiene abierto el desplegable al pulsar su flecha después del hover', async () => {
    const user = userEvent.setup()
    renderRoute('/')
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    fireEvent.mouseEnter(within(nav).getByRole('link', { name: 'Categorías' }))
    await within(nav).findByRole('link', { name: 'Materiales' })
    await user.click(within(nav).getByRole('button', { name: 'Desplegar categorías' }))
    expect(within(nav).getByRole('button', { name: 'Desplegar categorías' })).toHaveAttribute('aria-expanded', 'true')
  })

  it('abre el panel móvil, expande una categoría completa y cierra con Escape', async () => {
    const user = userEvent.setup()
    getPublicCatalog.mockResolvedValueOnce({ ...catalog, subcategories: [...catalog.subcategories, { id: 12, categoriaId: 3, nombre: 'Portland', subcategoriaPadreId: 11 }] })
    renderRoute('/')
    await user.click(screen.getByRole('button', { name: 'Abrir menú' }))
    const dialog = screen.getByRole('dialog', { name: 'Menú' })
    await user.click(within(dialog).getByRole('button', { name: 'Materiales' }))
    const viewAll = within(dialog).getByRole('link', { name: 'Ver todos' })
    expect(viewAll).toHaveAttribute('href', '/catalog?categoriaId=3')
    expect(within(viewAll.parentElement).getAllByRole('link').map((link) => link.textContent)).toEqual(['Cementos', 'Portland', 'Ver todos'])
    expect(within(dialog).getByRole('link', { name: 'Cementos' })).toHaveAttribute('href', '/catalog?categoriaId=3&subcategoriaId=11')
    expect(within(dialog).getByRole('link', { name: 'Herramientas' })).toHaveAttribute('href', '/catalog?categoriaId=4')
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog', { name: 'Menú' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Abrir menú' }))
    await user.click(within(screen.getByRole('dialog', { name: 'Menú' })).getByRole('button', { name: 'Cerrar menú' }))
    expect(screen.queryByRole('dialog', { name: 'Menú' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Abrir menú' }))
    await user.click(within(screen.getByRole('dialog', { name: 'Menú' })).getByRole('button', { name: 'Materiales' }))
    await user.click(within(screen.getByRole('dialog', { name: 'Menú' })).getByRole('link', { name: 'Cementos' }))
    expect(screen.queryByRole('dialog', { name: 'Menú' })).not.toBeInTheDocument()
    await waitFor(() => expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ categoriaId: '3', subcategoriaId: '11' }), expect.anything()))
  })

  it('prioriza ofertas en el encabezado y el menú móvil sin perder Contacto', async () => {
    const user = userEvent.setup()
    renderRoute('/')
    const headerOffers = screen.getByRole('banner').querySelector('.site-main-header .site-offers-mobile')
    expect(headerOffers).toHaveAttribute('href', '/ofertas')
    expect(headerOffers).toHaveAttribute('aria-label', 'NUESTRAS OFERTAS')
    expect(headerOffers.querySelector('.site-offers-full')).toHaveTextContent('NUESTRAS OFERTAS')
    expect(headerOffers.querySelector('.site-offers-short')).toHaveTextContent('Ofertas')
    await user.click(screen.getByRole('button', { name: 'Abrir menú' }))
    const dialog = screen.getByRole('dialog', { name: 'Menú' })
    const nav = within(dialog).getByRole('navigation', { name: 'Navegación móvil' })
    const links = within(nav).getAllByRole('link')
    expect(links[0]).toHaveAttribute('href', '/ofertas')
    expect(links[1]).toHaveAttribute('href', '/combos')
    const contact = within(nav).getByRole('link', { name: 'Contacto' })
    expect(links.at(-1)).toBe(contact)
    expect(nav.lastElementChild).toBe(contact)
    expect(within(dialog).getByRole('heading', { name: 'Categorías' })).toBeInTheDocument()
    const offers = within(nav).getByRole('link', { name: 'NUESTRAS OFERTAS' })
    await user.tab()
    expect(offers).toHaveFocus()
    await user.tab()
    expect(links[1]).toHaveFocus()
    await user.tab()
    expect(within(nav).getByRole('button', { name: 'Materiales' })).toHaveFocus()
    within(nav).getByRole('link', { name: 'Herramientas' }).focus()
    await user.tab()
    expect(contact).toHaveFocus()
    await user.click(offers)
    expect(screen.queryByRole('dialog', { name: 'Menú' })).not.toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Ofertas', level: 1 })).toBeInTheDocument()
    expect(headerOffers).toHaveAttribute('aria-current', 'page')
    await user.click(screen.getByRole('button', { name: 'Abrir menú' }))
    const offersDialog = screen.getByRole('dialog', { name: 'Menú' })
    expect(within(offersDialog).getByRole('link', { name: 'NUESTRAS OFERTAS' })).toHaveAttribute('aria-current', 'page')
    await user.click(within(offersDialog).getByRole('link', { name: 'Combos' }))
    expect(await screen.findByRole('heading', { name: 'Combos', level: 1 })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Abrir menú' })).toHaveFocus()
    await user.click(screen.getByRole('button', { name: 'Abrir menú' }))
    const combosDialog = screen.getByRole('dialog', { name: 'Menú' })
    expect(within(combosDialog).getByRole('link', { name: 'Combos' })).toHaveAttribute('aria-current', 'page')
    await user.click(within(combosDialog).getByRole('link', { name: 'Contacto' }))
    expect(screen.queryByRole('dialog', { name: 'Menú' })).not.toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Encontranos en General Roca' })).toBeInTheDocument()
  })

  it('mantiene Ofertas y Contacto en el menú si fallan las categorías', async () => {
    const user = userEvent.setup()
    getPublicCatalog.mockRejectedValueOnce(new Error('network'))
    renderRoute('/')
    await user.click(screen.getByRole('button', { name: 'Abrir menú' }))
    const dialog = screen.getByRole('dialog', { name: 'Menú' })
    expect(within(dialog).getByRole('link', { name: 'NUESTRAS OFERTAS' })).toHaveAttribute('href', '/ofertas')
    expect(within(dialog).getByRole('link', { name: 'Contacto' })).toHaveAttribute('href', '/contacto')
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('No pudimos cargar las categorías.')
  })

  it('muestra el filtro de subcategoría del enlace directo y lo limpia al cambiar el padre', async () => {
    const user = userEvent.setup()
    renderRoute('/catalog?categoriaId=3&subcategoriaId=11')
    expect(await screen.findByLabelText('Subcategoría')).toHaveValue('11')
    await waitFor(() => expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ categoriaId: '3', subcategoriaId: '11' }), expect.anything()))
    await user.selectOptions(screen.getByLabelText('Categoría'), '4')
    await waitFor(() => expect(getPublicProducts).toHaveBeenLastCalledWith(expect.objectContaining({ categoriaId: '4', subcategoriaId: '' }), expect.anything()))
    expect(screen.queryByLabelText('Subcategoría')).not.toBeInTheDocument()
  })

  it('explica los estados de carga y error dentro de la navegación', async () => {
    getPublicCatalog.mockReturnValueOnce(new Promise(() => {}))
    const first = renderRoute('/')
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    fireEvent.mouseEnter(within(nav).getByRole('link', { name: 'Categorías' }))
    expect(within(nav).getByRole('status')).toHaveTextContent('Cargando categorías')
    first.unmount()

    getPublicCatalog.mockRejectedValueOnce(new Error('network'))
    renderRoute('/')
    const nextNav = screen.getByRole('navigation', { name: 'Navegación pública' })
    fireEvent.mouseEnter(within(nextNav).getByRole('link', { name: 'Categorías' }))
    expect(await within(nextNav).findByRole('alert')).toHaveTextContent('No pudimos cargar las categorías')
  })

  it('escribe el título en dos tramos con una pausa y mantiene su nombre accesible', () => {
    vi.useFakeTimers()
    renderRoute('/')
    const heading = screen.getByRole('heading', { name: 'Los materiales de tu próxima historia.' })
    const typed = heading.querySelector('.hero-title-typed')
    act(() => vi.advanceTimersByTime(630))
    expect(typed).toHaveTextContent('Los materiales')
    act(() => vi.advanceTimersByTime(649))
    expect(typed.textContent).toBe('Los materiales')
    act(() => vi.advanceTimersByTime(3000))
    expect(typed.textContent).toBe('Los materiales de tu próxima historia.')
  })

  it('muestra el título completo sin animación cuando se prefiere movimiento reducido', () => {
    vi.stubGlobal('matchMedia', vi.fn(() => ({ matches: true, addEventListener: vi.fn(), removeEventListener: vi.fn() })))
    renderRoute('/')
    const heading = screen.getByRole('heading', { name: 'Los materiales de tu próxima historia.' })
    expect(heading.querySelector('.hero-title-typed').textContent).toBe('Los materiales de tu próxima historia.')
  })

  it('muestra hasta ocho categorías compactas y conserva el enlace al catálogo completo', async () => {
    getPublicCatalog.mockResolvedValue({ ...catalog, categories: Array.from({ length: 9 }, (_, index) => ({
      id: index + 1, nombre: `Categoría ${index + 1}`, descripcion: '', icono: 'materiales', activo: true,
    })) })
    renderRoute('/')
    const grid = await screen.findByLabelText('Categorías disponibles')
    const links = within(grid).getAllByRole('link')
    expect(links).toHaveLength(8)
    expect(links[0]).toHaveAttribute('href', '/catalog?categoriaId=1')
    expect(links[7]).toHaveAttribute('href', '/catalog?categoriaId=8')
    expect(links[0]).toHaveTextContent('Categoría 1')
    expect(links[0]).not.toHaveTextContent('Ver productos')
    expect(screen.getByRole('link', { name: /Ver todas las categorías/ })).toHaveAttribute('href', '/catalog')
    expect(screen.queryByRole('button', { name: 'Categorías siguientes' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Categorías anteriores' })).not.toBeInTheDocument()
  })

  it('combina búsqueda y filtros públicos desde la URL', async () => {
    const user = userEvent.setup()
    renderRoute('/catalog?q=cemento&categoriaId=3')
    await screen.findByText('Cemento Portland')
    expect(screen.getAllByRole('search')).toHaveLength(1)
    expect(screen.getByRole('textbox', { name: 'Buscar productos o marcas' })).toHaveValue('cemento')
    expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ q: 'cemento', categoriaId: '3' }), expect.anything())
    await user.selectOptions(screen.getByLabelText('Marca'), 'Acme')
    await waitFor(() => expect(getPublicProducts).toHaveBeenLastCalledWith(expect.objectContaining({ marca: 'Acme', q: 'cemento', categoriaId: '3' }), expect.anything()))
    await user.selectOptions(screen.getByLabelText('Color'), 'Gris')
    await waitFor(() => expect(getPublicProducts).toHaveBeenLastCalledWith(expect.objectContaining({ atributos: ['9:Gris'] }), expect.anything()))
    await user.click(screen.getByRole('button', { name: 'Limpiar filtros' }))
    expect(screen.getByRole('textbox', { name: 'Buscar productos o marcas' })).toHaveValue('')
  })

  it('busca desde el encabezado del catálogo', async () => {
    const user = userEvent.setup()
    renderRoute('/catalog')
    await user.type(screen.getByRole('textbox', { name: 'Buscar productos o marcas' }), 'cal')
    await user.click(screen.getByRole('button', { name: 'Buscar' }))
    await waitFor(() => expect(getPublicProducts).toHaveBeenLastCalledWith(expect.objectContaining({ q: 'cal' }), expect.anything()))
    expect(screen.getByRole('textbox', { name: 'Buscar productos o marcas' })).toHaveValue('cal')
  })

  function enableMetrics() {
    instrumentation.sample.mockImplementation(() => ({ at: Date.now(), deadline: performance.now() + 300_000 }))
    instrumentation.confirmedAt.mockReturnValue('sesion-confirmada')
    instrumentation.viewSession.mockResolvedValue('sesion-confirmada')
  }

  it('identifica cada submit igual una vez y deja paginación e historial sin identidad', async () => {
    enableMetrics()
    const user = userEvent.setup()
    getPublicProducts.mockResolvedValue({ content: [product], page: 0, size: 20, totalElements: 21, totalPages: 2 })
    render(<StrictMode><MemoryRouter initialEntries={['/catalog?q=cal']}><AppRouter /><HistoryBack /></MemoryRouter></StrictMode>)
    const button = screen.getByRole('button', { name: 'Buscar', exact: true })
    await screen.findByText('21 resultados')
    expect(getPublicProducts.mock.calls.every(([, options]) => !options.searchAction)).toBe(true)
    const directRequests = getPublicProducts.mock.calls.length
    await user.click(button)
    await waitFor(() => expect(getPublicProducts.mock.lastCall[1].searchAction).toBeTruthy())
    const first = getPublicProducts.mock.lastCall[1].searchAction
    await user.click(button)
    await waitFor(() => expect(getPublicProducts.mock.lastCall[1].searchAction?.id).not.toBe(first.id))
    const second = getPublicProducts.mock.lastCall[1].searchAction
    expect(second).toMatchObject({ sessionRef: first.sessionRef })
    expect(getPublicProducts.mock.calls.slice(directRequests).every(([, options]) => options.searchAction)).toBe(true)
    expect(new Set(getPublicProducts.mock.calls.flatMap(([, { searchAction }]) => searchAction?.id ?? [])).size).toBe(2)
    await user.click(await screen.findByRole('button', { name: 'Siguiente' }))
    await waitFor(() => expect(getPublicProducts.mock.lastCall[0].page).toBe(1))
    expect(getPublicProducts.mock.lastCall[1].searchAction).toBeUndefined()
    await user.click(screen.getByRole('button', { name: 'Volver en historial' }))
    await waitFor(() => expect(getPublicProducts.mock.lastCall[0].page).toBe(0))
    expect(getPublicProducts.mock.lastCall[1].searchAction).toBeUndefined()
  })

  it('cancela una búsqueda en tránsito y descarta su respuesta obsoleta', async () => {
    enableMetrics()
    const user = userEvent.setup()
    let finishPrevious
    getPublicProducts.mockImplementation(async ({ q }) => {
      if (q === 'anterior') return new Promise((resolve) => { finishPrevious = resolve })
      return { content: [], totalElements: 0, totalPages: 0 }
    })
    renderRoute('/catalog')
    const input = screen.getByRole('textbox', { name: 'Buscar productos o marcas' })
    const button = screen.getByRole('button', { name: 'Buscar', exact: true })
    await user.type(input, 'anterior')
    await user.click(button)
    await waitFor(() => expect(getPublicProducts.mock.lastCall[0].q).toBe('anterior'))
    const previous = getPublicProducts.mock.lastCall[1]
    await user.clear(input)
    await user.type(input, 'nueva')
    await user.click(button)
    expect(await screen.findByText(/No encontramos productos/)).toBeVisible()
    expect(previous.signal.aborted).toBe(true)
    await act(async () => finishPrevious({ content: [product], totalElements: 1, totalPages: 1 }))
    expect(screen.getByText(/No encontramos productos/)).toBeVisible()
    expect(getPublicProducts.mock.lastCall[1].searchAction.id).not.toBe(previous.searchAction.id)
    expect(instrumentation.sendEvent).not.toHaveBeenCalled()
  })

  it('mide una ficha visible bajo StrictMode y excluye variante, relacionados y errores', async () => {
    enableMetrics()
    const user = userEvent.setup()
    getRelatedProducts.mockResolvedValue({ content: [{ ...product, id: 20, nombre: 'Relacionado' }] })
    render(<StrictMode><MemoryRouter initialEntries={['/products/7']}><AppRouter /></MemoryRouter></StrictMode>)
    await screen.findByRole('heading', { name: 'Cemento Portland' })
    await waitFor(() => expect(instrumentation.sendEvent).toHaveBeenCalledTimes(1))
    await user.click(screen.getByRole('radio', { name: /Blanco/ }))
    expect(instrumentation.sendEvent).toHaveBeenCalledWith(expect.objectContaining({ type: 'PRODUCT_VIEW', productId: 7 }), expect.anything())
    expect(instrumentation.sendEvent).toHaveBeenCalledTimes(1)
    getPublicProduct.mockRejectedValue(new Error('No existe'))
    await user.click(screen.getByRole('link', { name: /Relacionado/ }))
    expect(await screen.findByRole('heading', { name: 'Producto no disponible' })).toBeVisible()
    expect(instrumentation.sendEvent).toHaveBeenCalledTimes(1)
  })

  it('mide un destino vacío y válido cuando se muestra, y omite filtro inválido o carga fallida', async () => {
    enableMetrics()
    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden')
    try {
      getPublicProducts.mockResolvedValue({ content: [], totalElements: 0, totalPages: 0 })
      const first = renderRoute('/catalog?categoriaId=3&subcategoriaId=11')
      await screen.findByText(/No encontramos productos/)
      expect(instrumentation.sendEvent).not.toHaveBeenCalled()
      visibility.mockReturnValue('visible')
      fireEvent(document, new Event('visibilitychange'))
      await waitFor(() => expect(instrumentation.sendEvent).toHaveBeenCalledTimes(1))
      expect(instrumentation.sendEvent).toHaveBeenCalledWith(
        expect.objectContaining({ type: 'CATEGORY_VIEW', categoryId: 3, subcategoryId: 11 }), expect.anything(),
      )
      first.unmount()
      const invalid = renderRoute('/catalog?categoriaId=4&subcategoriaId=11')
      await screen.findByText(/No encontramos productos/)
      invalid.unmount()
      getPublicProducts.mockRejectedValue(new Error('Sin respuesta'))
      renderRoute('/catalog?categoriaId=3')
      await screen.findByText(/No pudimos cargar los productos/)
      expect(instrumentation.sendEvent).toHaveBeenCalledTimes(1)
    } finally {
      visibility.mockRestore()
    }
  })

  it('explica cuándo la búsqueda no encuentra productos', async () => {
    getPublicProducts.mockResolvedValue({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })
    renderRoute('/catalog?q=sin-coincidencias')
    expect(await screen.findByText(/No encontramos productos con esos criterios/)).toBeInTheDocument()
  })

  it('conserva la variante seleccionada y actualiza precio y disponibilidad', async () => {
    const user = userEvent.setup()
    renderRoute('/products/7?variantId=12')
    expect(await screen.findByRole('heading', { name: 'Cemento Portland' })).toBeInTheDocument()
    await user.click(screen.getByRole('radio', { name: /Blanco/ }))
    expect(screen.getByText('No disponible')).toBeInTheDocument()
    expect(screen.getByText(/1.500/)).toBeInTheDocument()
  })

  it('agrega desde la grilla, acumula unidades y conserva el carrito entre visitas', async () => {
    const user = userEvent.setup()
    const first = renderRoute('/catalog')
    await user.click(await screen.findByRole('button', { name: 'Agregar al carrito' }))
    expect(await screen.findByText('Agregado al carrito')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Agregar al carrito' }))
    expect(screen.getByRole('button', { name: 'Abrir carrito, 2 unidades' })).toBeInTheDocument()
    first.unmount()
    renderRoute('/catalog')
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 2 unidades' }))
    const dialog = screen.getByRole('dialog', { name: 'Mi carrito' })
    expect(within(dialog).getByText('Color: Gris')).toBeInTheDocument()
    expect(within(dialog).getByText(/Subtotal:.*2.400/)).toBeInTheDocument()
    await user.clear(within(dialog).getByRole('spinbutton', { name: 'Cantidad' }))
    await user.type(within(dialog).getByRole('spinbutton', { name: 'Cantidad' }), '3')
    await user.tab()
    expect(document.querySelector('.site-cart')).toHaveAttribute('aria-label', 'Abrir carrito, 3 unidades')
    await user.click(within(dialog).getByRole('button', { name: /Quitar Cemento Portland/ }))
    expect(within(dialog).getByText('Tu carrito está vacío.')).toBeInTheDocument()
  })

  it('agrega la variante no disponible y cantidad elegida desde el detalle', async () => {
    const user = userEvent.setup()
    renderRoute('/products/7?variantId=12')
    await user.click(await screen.findByRole('radio', { name: /Blanco/ }))
    const quantity = screen.getByRole('spinbutton', { name: 'Cantidad' })
    await user.clear(quantity)
    await user.type(quantity, '4')
    await user.click(screen.getByRole('button', { name: 'Agregar al carrito' }))
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 4 unidades' }))
    const dialog = screen.getByRole('dialog', { name: 'Mi carrito' })
    expect(within(dialog).getByText('Color: Blanco')).toBeInTheDocument()
    expect(within(dialog).getByText('No disponible')).toBeInTheDocument()
    expect(within(dialog).getByText(/Subtotal:.*6.000/)).toBeInTheDocument()
    expect(within(dialog).getByRole('button', { name: 'Pedir presupuesto' })).toBeEnabled()
    expect(within(dialog).queryByText(/Falta configurar el número/)).not.toBeInTheDocument()
  })

  it('envía desde el carrito el SKU y la presentación vigentes', async () => {
    enableMetrics()
    const user = userEvent.setup()
    const popup = { location: { href: '' }, close: vi.fn() }
    vi.stubGlobal('open', vi.fn(() => popup))
    renderRoute('/catalog')
    await user.click(await screen.findByRole('button', { name: 'Agregar al carrito' }))
    getPublicProduct.mockResolvedValue({ ...product, nombre: 'Cemento actualizado', images: [], variantes: [{ id: 12, sku: 'CEM-50', precioReferencia: 1200, disponible: true, caracteristicaNombre: 'Peso', valor: '50', unidad: 'kg' }] })
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 1 unidad' }))
    await user.click(await within(screen.getByRole('dialog', { name: 'Mi carrito' })).findByRole('button', { name: 'Pedir presupuesto' }))
    await waitFor(() => expect(popup.location.href).toContain('https://wa.me/5492984400705?text='))
    expect(new URL(popup.location.href).searchParams.get('text')).toBe('Hola, quisiera pedir un presupuesto:\n\nProducto: Cemento actualizado\nPresentación: Peso 50 kg\nCantidad: 1 unidad\nCódigo: CEM-50')
    expect(instrumentation.sendEvent).not.toHaveBeenCalled()
  })

  it('envía desde el detalle una ficha sin código ni opción interna si faltan', async () => {
    enableMetrics()
    const user = userEvent.setup()
    const popup = { location: { href: '' }, close: vi.fn() }
    vi.stubGlobal('open', vi.fn(() => popup))
    renderRoute('/products/7')
    await screen.findByRole('heading', { name: 'Cemento Portland' })
    getPublicProduct.mockResolvedValue({ ...product, nombre: 'Cemento actualizado', images: [], variantes: [{ id: 12, sku: null, precioReferencia: 1200, disponible: true, caracteristicaNombre: null, valor: null, unidad: null }] })
    await user.click(screen.getByRole('button', { name: 'Pedir presupuesto' }))
    await waitFor(() => expect(popup.location.href).toContain('https://wa.me/5492984400705?text='))
    expect(new URL(popup.location.href).searchParams.get('text')).toBe('Hola, quisiera pedir un presupuesto:\n\nProducto: Cemento actualizado\nCantidad: 1 unidad')
    expect(instrumentation.sendEvent).toHaveBeenCalledTimes(1)
  })

  it('marca una variante retirada y permite reintentar después de un fallo de red', async () => {
    const user = userEvent.setup()
    renderRoute('/catalog')
    await user.click(await screen.findByRole('button', { name: 'Agregar al carrito' }))
    getPublicProduct.mockRejectedValueOnce(new Error('network'))
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 1 unidad' }))
    const dialog = screen.getByRole('dialog', { name: 'Mi carrito' })
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('No pudimos actualizar')
    getPublicProduct.mockResolvedValueOnce({ ...product, images: [], variantes: [] })
    await user.click(within(dialog).getByRole('button', { name: 'Reintentar' }))
    expect(await within(dialog).findByText('Ya no está publicado')).toBeInTheDocument()
    expect(within(dialog).getByText(/Quitá los artículos/)).toBeInTheDocument()
  })

  it('muestra seis ofertas ordenadas en el home y enlaza a la página completa', async () => {
    const offers = Array.from({ length: 6 }, (_, index) => ({ ...product, id: index + 1, nombre: `Oferta ${index + 1}`, selectedVariantId: index + 20, precioOferta: 900 - index * 10, porcentajeDescuento: 25 + index }))
    getPublicOffers.mockResolvedValue({ content: offers, page: 0, size: 6, totalElements: 8, totalPages: 2 })
    renderRoute('/')
    const rail = await screen.findByLabelText('Ofertas destacadas')
    expect(getPublicOffers).toHaveBeenCalledWith(0, 6, expect.objectContaining({ signal: expect.any(AbortSignal) }))
    expect(within(rail).getAllByRole('article')).toHaveLength(6)
    expect(within(rail).getAllByRole('heading').map((heading) => heading.textContent)).toEqual(offers.map((offer) => offer.nombre))
    expect(screen.getByRole('link', { name: /Ver todas las ofertas/ })).toHaveAttribute('href', '/ofertas')
    expect(screen.getByRole('button', { name: 'Ofertas siguientes' })).toBeInTheDocument()
  })

  it('explica carga, ausencia y error del carril sin afectar el resto del home', async () => {
    getPublicOffers.mockReturnValueOnce(new Promise(() => {}))
    const loading = renderRoute('/')
    expect(screen.getByText('Cargando ofertas…')).toHaveAttribute('role', 'status')
    loading.unmount()

    const empty = renderRoute('/')
    expect(await screen.findByText('Todavía no hay ofertas disponibles.')).toBeInTheDocument()
    empty.unmount()

    getPublicOffers.mockRejectedValueOnce(new Error('network'))
    renderRoute('/')
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos cargar las ofertas')
    expect(screen.getByRole('link', { name: /Ver todas las ofertas/ })).toHaveAttribute('href', '/ofertas')
  })

  it('pagina ofertas sin filtros y distingue carga, vacío y error', async () => {
    const user = userEvent.setup()
    getPublicOffers.mockImplementation((page) => Promise.resolve({ content: [{ ...product, id: page + 7, nombre: `Oferta página ${page + 1}`, precioOferta: 800, porcentajeDescuento: 33 }], page, size: 20, totalElements: 21, totalPages: 2 }))
    const first = renderRoute('/ofertas')
    expect(screen.getByRole('status')).toHaveTextContent('Cargando ofertas')
    expect(await screen.findByText('Oferta página 1')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Siguiente' }))
    expect(await screen.findByText('Oferta página 2')).toBeInTheDocument()
    expect(getPublicOffers).toHaveBeenLastCalledWith(1, 20, expect.anything())
    expect(screen.queryByRole('complementary', { name: 'Filtros de productos' })).not.toBeInTheDocument()
    first.unmount()

    getPublicOffers.mockResolvedValue({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })
    const empty = renderRoute('/ofertas')
    expect(await screen.findByText('Todavía no hay ofertas disponibles.')).toBeInTheDocument()
    empty.unmount()

    getPublicOffers.mockRejectedValue(new Error('network'))
    renderRoute('/ofertas')
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos cargar las ofertas')
  })

  it('ubica la cuadrícula de Inicio entre Ofertas y Categorías y muestra como máximo seis combos en orden', async () => {
    const combos = Array.from({ length: 7 }, (_, index) => ({ ...combo, id: 20 - index, nombre: `Combo ${20 - index}` }))
    getPublicCombos.mockResolvedValue(comboPage(combos, { size: 6 }))
    const { container } = renderRoute('/')
    const section = screen.getByRole('region', { name: 'Encontrá tu combo ideal' })
    const cards = await within(section).findAllByRole('article')
    expect(getPublicCombos).toHaveBeenCalledWith(0, 6, { signal: expect.any(AbortSignal) })
    expect(section.previousElementSibling).toBe(container.querySelector('.home-offers'))
    expect(section.nextElementSibling).toBe(container.querySelector('.home-categories'))
    expect(within(section).getByText('Aprovechá cada compra')).toBeVisible()
    expect(within(section).getByText('Productos que van juntos para que compres fácil y ahorres más.')).toBeVisible()
    expect(cards.map((card) => within(card).getByRole('heading').textContent)).toEqual(combos.slice(0, 6).map(({ nombre }) => nombre))
    const comboLink = within(cards[0]).getByRole('link', { name: /Combo 20.*Ver combo/ })
    expect(comboLink).toHaveAttribute('href', '/combos/20')
    expect(within(comboLink).getByText('Combo', { exact: true })).toBeVisible()
    expect(within(comboLink).getByText(/12\.345,5/)).toBeVisible()
    expect(within(comboLink).getByText('Precio orientativo')).toBeVisible()
    expect(within(cards[0]).getByAltText('')).toHaveAttribute('src', combo.primaryThumbnailUrl)
    expect(within(section).getByRole('link', { name: /Ver todos los combos/ })).toHaveAttribute('href', '/combos')
  })

  it('agrega una unidad del combo vigente por clic desde Inicio sin abrir la ficha', async () => {
    const user = userEvent.setup()
    const pending = deferred()
    const current = { ...comboDetail, nombre: 'Combo actualizado', precioReferencia: 15000 }
    getPublicCombos.mockResolvedValue(comboPage([combo], { size: 6 }))
    getPublicCombo.mockReturnValueOnce(pending.promise).mockResolvedValue(current)
    renderRoute('/')
    const section = within(screen.getByRole('region', { name: 'Encontrá tu combo ideal' }))
    const add = await section.findByRole('button', { name: 'Agregar al carrito' })
    await user.click(add)
    expect(add).toBeDisabled()
    expect(getPublicCombo).toHaveBeenCalledExactlyOnceWith('7')
    await act(async () => pending.resolve(current))
    expect(await section.findByText('Agregado al carrito')).toBeVisible()
    expect(screen.getByRole('button', { name: 'Abrir carrito, 1 unidad' })).toBeVisible()
    await user.click(add)
    expect(screen.getByRole('button', { name: 'Abrir carrito, 2 unidades' })).toBeVisible()
    expect(section.getByRole('link', { name: new RegExp(combo.nombre) })).toHaveAttribute('href', '/combos/7')
    expect(JSON.parse(localStorage.getItem(cartStorage))).toEqual([
      expect.objectContaining({ type: 'combo', comboId: '7', name: current.nombre, quantity: 2, unitPrice: 15000 }),
    ])
  })

  it.each([
    [404, 'Este combo ya no está publicado.'],
    [503, 'No pudimos agregar el combo. Reintentá.'],
  ])('conserva el carrito al fallar la consulta de un combo de Inicio con estado %s', async (status, message) => {
    const user = userEvent.setup()
    getPublicCombos.mockResolvedValue(comboPage([combo], { size: 6 }))
    getPublicCombo.mockRejectedValueOnce(new ApiClientError({ status }))
    renderRoute('/')
    const section = within(screen.getByRole('region', { name: 'Encontrá tu combo ideal' }))
    const add = await section.findByRole('button', { name: 'Agregar al carrito' })
    await user.click(add)
    expect(await section.findByText(message)).toBeVisible()
    expect(add).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Abrir carrito, 0 unidades' })).toBeVisible()
  })

  it('reintenta el bloque de Inicio, permite usar Ofertas y Categorías y se oculta si no hay combos', async () => {
    const user = userEvent.setup()
    getPublicCombos.mockRejectedValueOnce(new ApiClientError())
    renderRoute('/')
    const section = screen.getByRole('region', { name: 'Encontrá tu combo ideal' })
    expect(within(section).getByRole('status')).toHaveTextContent('Cargando combos')
    expect(await within(section).findByRole('alert')).toHaveTextContent('No pudimos cargar los combos')
    expect(screen.getByRole('link', { name: /Ver todas las ofertas/ })).toBeVisible()
    expect(screen.getByRole('link', { name: /Ver todas las categorías/ })).toBeVisible()
    await user.click(within(section).getByRole('button', { name: 'Reintentar' }))
    await waitFor(() => expect(section).not.toBeInTheDocument())
    expect(getPublicCombos).toHaveBeenCalledTimes(2)
    expect(getPublicOffers).toHaveBeenCalledTimes(1)
    expect(getPublicCatalog).toHaveBeenCalledTimes(1)
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    expect(within(nav).getByRole('link', { name: 'Combos' })).toBeVisible()
  })

  it('pagina combos de a veinte y conserva la página en el historial y al abrir una ficha', async () => {
    const user = userEvent.setup()
    const firstPage = Array.from({ length: 20 }, (_, index) => ({ ...combo, id: index + 100, nombre: `Combo ${index + 100}` }))
    getPublicCombos.mockImplementation((page) => Promise.resolve(comboPage(page === 0 ? firstPage : [combo], { page, totalElements: 21 })))
    render(<MemoryRouter initialEntries={['/combos']}><AppRouter /><HistoryBack /></MemoryRouter>)
    expect(screen.getByRole('status')).toHaveTextContent('Cargando combos')
    const main = screen.getByRole('main')
    expect(await within(main).findAllByRole('article')).toHaveLength(20)
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Siguiente' }))
    expect(await screen.findByRole('heading', { name: combo.nombre })).toBeVisible()
    expect(getPublicCombos).toHaveBeenLastCalledWith(1, 20, { signal: expect.any(AbortSignal) })
    expect(screen.getByText('Página 2 de 2')).toBeVisible()
    expect(screen.getByRole('button', { name: 'Siguiente' })).toBeDisabled()
    await user.click(within(main).getByRole('link', { name: new RegExp(combo.nombre) }))
    expect(await screen.findByRole('heading', { name: combo.nombre, level: 1 })).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Volver en historial' }))
    expect(await screen.findByText('Página 2 de 2')).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Anterior' }))
    expect(await screen.findByText('Página 1 de 2')).toBeVisible()
    expect(getPublicCombos).toHaveBeenLastCalledWith(0, 20, { signal: expect.any(AbortSignal) })
  })

  it.each([
    [[combo], combo.nombre],
    [[], 'Por el momento no hay combos disponibles.'],
  ])('reemplaza una página de combos fuera de rango por la primera', async (content, expected) => {
    const user = userEvent.setup()
    getPublicCombos.mockImplementation((page) => Promise.resolve(comboPage(page === 0 ? content : [], { page, totalElements: content.length })))
    render(<MemoryRouter initialEntries={['/contacto', '/combos?page=3']} initialIndex={1}><AppRouter /><HistoryBack /></MemoryRouter>)
    expect(await screen.findByText(expected)).toBeVisible()
    expect(getPublicCombos.mock.calls.map(([page, size]) => [page, size])).toEqual([[3, 20], [0, 20]])
    await user.click(screen.getByRole('button', { name: 'Volver en historial' }))
    expect(await screen.findByRole('heading', { name: 'Encontranos en General Roca' })).toBeVisible()
  })

  it('reintenta la misma página del listado cuando falla la consulta', async () => {
    const user = userEvent.setup()
    getPublicCombos.mockRejectedValueOnce(new ApiClientError({ status: 503 }))
    getPublicCombos.mockResolvedValueOnce(comboPage([combo], { page: 1, totalElements: 21 }))
    renderRoute('/combos?page=1')
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos cargar los combos')
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByText('Página 2 de 2')).toBeVisible()
    expect(getPublicCombos.mock.calls.map(([page]) => page)).toEqual([1, 1])
  })

  it('descarta una respuesta de listado que llega después de navegar a otra página', async () => {
    const user = userEvent.setup()
    let resolvePreviousPage
    getPublicCombos.mockReturnValueOnce(new Promise((resolve) => { resolvePreviousPage = resolve }))
    getPublicCombos.mockResolvedValueOnce(comboPage([combo]))
    renderRoute('/combos?page=1')
    const oldSignal = getPublicCombos.mock.calls[0][2].signal
    const nav = screen.getByRole('navigation', { name: 'Navegación pública' })
    await user.click(within(nav).getByRole('link', { name: 'Combos' }))
    expect(await screen.findByRole('heading', { name: combo.nombre })).toBeVisible()
    expect(oldSignal.aborted).toBe(true)
    await act(async () => resolvePreviousPage(comboPage([{ ...combo, nombre: 'Página anterior' }], { page: 1, totalElements: 21 })))
    expect(screen.queryByText('Página anterior')).not.toBeInTheDocument()
    expect(screen.getByRole('heading', { name: combo.nombre })).toBeVisible()
  })

  it('abre una ficha compartida, protege los SKU y permite seleccionar fotos por teclado', async () => {
    const user = userEvent.setup()
    getPublicCombo.mockResolvedValueOnce({ ...comboDetail, skus: ['SKU-Z', 'SKU-A'] })
    renderRoute('/combos/7')
    expect(screen.getByRole('status')).toHaveTextContent('Cargando combo')
    expect(await screen.findByRole('heading', { name: combo.nombre, level: 1 })).toBeVisible()
    expect(getPublicCombo).toHaveBeenCalledWith('7', { signal: expect.any(AbortSignal) })
    expect(screen.getByText(/12\.345,5/)).toBeVisible()
    expect(screen.getByText('Precio orientativo por combo')).toBeVisible()
    expect(screen.getByText(/Dos bolsas de cemento/).textContent).toBe(comboDetail.descripcion)
    const main = screen.getByRole('main')
    expect(within(main).queryByRole('heading', { name: 'Códigos SKU' })).not.toBeInTheDocument()
    expect(within(main).queryByText(/SKU-[ZA]/)).not.toBeInTheDocument()
    expect(screen.getByRole('img', { name: 'Combo de obra, foto 2' })).toHaveAttribute('src', '/portada.webp')
    const photos = screen.getByRole('group', { name: 'Fotos del combo' })
    const [first, primary] = within(photos).getAllByRole('button')
    expect(primary).toHaveAttribute('aria-current', 'true')
    first.focus()
    await user.keyboard('{Enter}')
    const selected = screen.getByRole('img', { name: 'Combo de obra, foto 1' })
    expect(selected).toHaveAttribute('src', '/segunda.webp')
    expect(first).toHaveAttribute('aria-current', 'true')
    fireEvent.error(selected)
    expect(screen.getByRole('img', { name: 'Imagen no disponible' })).toBeVisible()
    expect(within(main).getByRole('button', { name: 'Agregar al carrito' })).toBeEnabled()
    expect(within(main).getByRole('button', { name: 'Pedir presupuesto' })).toBeEnabled()
  })

  it('distingue un error recuperable de una ficha retirada y permite volver al listado', async () => {
    const user = userEvent.setup()
    getPublicCombo.mockRejectedValueOnce(new ApiClientError())
    getPublicCombo.mockRejectedValueOnce(new ApiClientError({ status: 404 }))
    renderRoute('/combos/7')
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos cargar el combo')
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('heading', { name: 'Combo no disponible' })).toBeVisible()
    expect(getPublicCombo).toHaveBeenCalledTimes(2)
    expect(screen.queryByRole('button', { name: 'Reintentar' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: 'Ver los combos publicados' }))
    expect(await screen.findByText('Por el momento no hay combos disponibles.')).toBeVisible()
  })

  it('cancela una ficha pendiente y reinicia la galería al abrir otro combo', async () => {
    const user = userEvent.setup()
    let resolvePreviousDetail
    getPublicCombo.mockReturnValueOnce(new Promise((resolve) => { resolvePreviousDetail = resolve }))
    getPublicCombo.mockResolvedValueOnce({ ...comboDetail, id: 8, nombre: 'Combo alternativo', images: [] })
    render(<MemoryRouter initialEntries={['/combos/8', '/combos/7']} initialIndex={1}><AppRouter /><HistoryBack /></MemoryRouter>)
    const oldSignal = getPublicCombo.mock.calls[0][1].signal
    await user.click(screen.getByRole('button', { name: 'Volver en historial' }))
    expect(await screen.findByRole('heading', { name: 'Combo alternativo' })).toBeVisible()
    expect(screen.getByRole('img', { name: 'Imagen no disponible' })).toBeVisible()
    expect(oldSignal.aborted).toBe(true)
    await act(async () => resolvePreviousDetail(comboDetail))
    expect(screen.queryByText(combo.nombre)).not.toBeInTheDocument()
  })

  it('conserva un carrito anterior, acumula combos con el mismo ID de un producto y consulta datos vigentes después de recargar', async () => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    localStorage.setItem(cartStorage, JSON.stringify([legacyProductLine]))
    const firstVisit = renderRoute('/combos/7')
    const add = await screen.findByRole('button', { name: 'Agregar al carrito' })
    await user.click(add)
    await user.click(add)
    expect(screen.getByText('Agregado al carrito')).toBeVisible()
    expect(JSON.parse(localStorage.getItem(cartStorage))).toEqual([
      expect.objectContaining({ type: 'product', productId: 7, variantId: 12, quantity: 3 }),
      expect.objectContaining({ type: 'combo', comboId: '7', quantity: 2 }),
    ])

    firstVisit.unmount()
    getPublicProduct.mockResolvedValue({ ...currentCement, variantes: [{ ...currentCement.variantes[0], sku: 'ANTERIOR' }] })
    getPublicCombo.mockResolvedValue({ ...comboDetail, precioReferencia: 2000 })
    renderRoute('/catalog')
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 5 unidades' }))
    const dialog = within(screen.getByRole('dialog', { name: 'Mi carrito' }))
    const requestQuote = dialog.getByRole('button', { name: 'Pedir presupuesto' })
    await waitFor(() => expect(requestQuote).toBeEnabled())
    expect(dialog.getByText(/Subtotal:.*4\.000/)).toBeVisible()
    expect(dialog.getByText(/Subtotal:.*2\.400/)).toBeVisible()
    expect(dialog.getByText(/6\.400/)).toBeVisible()

    getPublicProduct.mockResolvedValue(currentCement)
    getPublicCombo.mockResolvedValue({ ...comboDetail, nombre: 'Verano', precioReferencia: 2500, skus: ['INTERNO'] })
    await user.click(requestQuote)
    expect(new URL(popup.location.href).searchParams.get('text')).toBe('Hola, quisiera pedir un presupuesto:\n\nProducto: Cemento vigente\nPresentación: Peso 50 kg\nCantidad: 3 unidades\nCódigo: CEM-50\n\nCombo: Verano\nCantidad: 2 combos')
    expect(dialog.getByText(/Subtotal:.*5\.000/)).toBeVisible()
    expect(JSON.parse(localStorage.getItem(cartStorage))[1]).toMatchObject({ name: 'Verano', quantity: 2, unitPrice: 2500 })
    expect(popup.opener).toBeNull()
    expect(popup.close).not.toHaveBeenCalled()
  })

  it('limita las cantidades del combo y la acumulación por línea', async () => {
    const user = userEvent.setup()
    renderRoute('/combos/7')
    const add = await screen.findByRole('button', { name: 'Agregar al carrito' })
    const quote = screen.getByRole('button', { name: 'Pedir presupuesto' })
    const quantity = screen.getByRole('spinbutton', { name: 'Cantidad' })
    for (const value of ['', '0', '-1', '1.5', '10000']) {
      fireEvent.change(quantity, { target: { value } })
      expect(add).toBeDisabled()
      expect(quote).toBeDisabled()
    }
    fireEvent.change(quantity, { target: { value: '9999' } })
    await user.click(add)
    fireEvent.change(quantity, { target: { value: '1' } })
    await user.click(add)
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 9999 unidades' }))
    const cartQuantity = within(screen.getByRole('dialog')).getByRole('spinbutton', { name: 'Cantidad' })
    expect(cartQuantity).toHaveValue(9999)
    fireEvent.change(cartQuantity, { target: { value: '10000' } })
    fireEvent.blur(cartQuantity)
    expect(cartQuantity).toHaveValue(9999)
    fireEvent.change(cartQuantity, { target: { value: '1' } })
    expect(screen.getByRole('button', { name: 'Abrir carrito, 1 unidad' })).toBeVisible()
  })

  it('consulta desde la ficha con el nombre vigente y aplica los cambios de la ficha y la portada', async () => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    renderRoute('/combos/7')
    const quote = await screen.findByRole('button', { name: 'Pedir presupuesto' })
    await user.click(screen.getByRole('button', { name: 'Ver foto 1' }))
    fireEvent.change(screen.getByRole('spinbutton', { name: 'Cantidad' }), { target: { value: '2' } })
    const pending = deferred()
    getPublicCombo.mockReturnValueOnce(pending.promise)
    await user.click(quote)
    expect(quote).toBeDisabled()
    expect(popup.location.href).toBe('')
    await act(async () => pending.resolve({ ...comboDetail, nombre: 'Verano & obra', descripcion: 'Composición nueva', precioReferencia: 2000, images: [comboDetail.images[1]], skus: ['INTERNO'] }))

    expect(window.open).toHaveBeenCalledExactlyOnceWith('', '_blank')
    expect(new URL(popup.location.href).origin).toBe('https://wa.me')
    expect(new URL(popup.location.href).searchParams.get('text')).toBe('Hola, quisiera pedir un presupuesto:\n\nCombo: Verano & obra\nCantidad: 2 combos')
    expect(screen.getByRole('heading', { name: 'Verano & obra' })).toBeVisible()
    expect(screen.getByText('Composición nueva')).toBeVisible()
    expect(screen.getByText(/2\.000/)).toBeVisible()
    expect(screen.getByRole('img', { name: 'Verano & obra, foto 1' })).toHaveAttribute('src', '/portada.webp')
    expect(JSON.parse(localStorage.getItem(cartStorage))).toEqual([])
  })

  it('permite reintentar la consulta de la ficha y cierra la apertura cuando el combo fue retirado', async () => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    renderRoute('/combos/7')
    const quote = await screen.findByRole('button', { name: 'Pedir presupuesto' })
    fireEvent.change(screen.getByRole('spinbutton', { name: 'Cantidad' }), { target: { value: '3' } })
    getPublicCombo.mockRejectedValueOnce(new ApiClientError())
    await user.click(quote)
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos actualizar el combo')
    expect(quote).toBeEnabled()
    expect(screen.getByRole('spinbutton', { name: 'Cantidad' })).toHaveValue(3)
    expect(popup.location.href).toBe('')
    expect(popup.close).toHaveBeenCalledOnce()

    const retryPopup = mockQuotePopup()
    getPublicCombo.mockRejectedValueOnce(new ApiClientError({ status: 404 }))
    await user.click(quote)
    expect(await screen.findByRole('heading', { name: 'Combo no disponible' })).toBeVisible()
    expect(screen.queryByRole('button', { name: 'Pedir presupuesto' })).not.toBeInTheDocument()
    expect(retryPopup.location.href).toBe('')
    expect(retryPopup.close).toHaveBeenCalledOnce()
  })

  it('cancela la consulta directa al salir de la ficha y descarta una respuesta tardía', async () => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    renderRoute('/combos/7')
    const quote = await screen.findByRole('button', { name: 'Pedir presupuesto' })
    const pending = deferred()
    getPublicCombo.mockReturnValueOnce(pending.promise)
    await user.click(quote)
    const { signal } = getPublicCombo.mock.lastCall[1]
    await user.click(screen.getByRole('link', { name: 'Volver a combos' }))
    expect(signal.aborted).toBe(true)
    expect(popup.close).toHaveBeenCalledOnce()
    await act(async () => pending.resolve(comboDetail))
    expect(popup.location.href).toBe('')
  })

  it.each([['pausado al abrir', false], ['eliminado antes de enviar', true]])('bloquea el presupuesto con un combo %s hasta quitarlo', async (_, removedAtQuote) => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    localStorage.setItem(cartStorage, JSON.stringify([legacyProductLine, storedComboLine]))
    getPublicProduct.mockResolvedValue(currentCement)
    if (!removedAtQuote) getPublicCombo.mockRejectedValueOnce(new ApiClientError({ status: 404 }))
    renderRoute('/catalog')
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 5 unidades' }))
    const dialog = within(screen.getByRole('dialog'))
    const quote = dialog.getByRole('button', { name: 'Pedir presupuesto' })
    if (removedAtQuote) {
      await waitFor(() => expect(quote).toBeEnabled())
      getPublicCombo.mockRejectedValueOnce(new ApiClientError({ status: 404 }))
      await user.click(quote)
      expect(popup.close).toHaveBeenCalledOnce()
    } else {
      expect(window.open).not.toHaveBeenCalled()
    }
    expect(await dialog.findByText('Ya no está publicado')).toBeVisible()
    expect(popup.location.href).toBe('')
    expect(quote).toBeDisabled()
    expect(dialog.getAllByText(/Subtotal:/)).toHaveLength(1)
    await user.click(dialog.getByRole('button', { name: `Quitar combo ${combo.nombre}` }))
    expect(dialog.getByText('Cemento vigente')).toBeVisible()
    expect(quote).toBeEnabled()
  })

  it('conserva el combo si falla la red al pedir presupuesto y permite revalidar antes de volver a abrir WhatsApp', async () => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    localStorage.setItem(cartStorage, JSON.stringify([storedComboLine]))
    renderRoute('/catalog')
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 2 unidades' }))
    const dialog = within(screen.getByRole('dialog'))
    const quote = dialog.getByRole('button', { name: 'Pedir presupuesto' })
    await waitFor(() => expect(quote).toBeEnabled())
    getPublicCombo.mockRejectedValueOnce(new ApiClientError())
    await user.click(quote)
    expect(await dialog.findByRole('alert')).toHaveTextContent('No pudimos actualizar el carrito')
    expect(popup.close).toHaveBeenCalledOnce()
    expect(popup.location.href).toBe('')
    expect(dialog.getByRole('spinbutton', { name: 'Cantidad' })).toHaveValue(2)
    expect(quote).toBeDisabled()
    await user.click(dialog.getByRole('button', { name: 'Reintentar' }))
    await waitFor(() => expect(quote).toBeEnabled())
    expect(window.open).toHaveBeenCalledOnce()
    const retryPopup = mockQuotePopup()
    await user.click(quote)
    expect(new URL(retryPopup.location.href).searchParams.get('text')).toContain('Cantidad: 2 combos')
  })

  it('revalida un agregado pendiente y respeta una baja y una cantidad editada durante la solicitud', async () => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    const addingProduct = deferred()
    const removedCombo = deferred()
    const addedProduct = { ...product, id: 9, nombre: 'Arena', selectedVariantId: 21 }
    const addedDetail = { ...addedProduct, images: [], variantes: [{ id: 21, disponible: true, precioReferencia: 300 }] }
    localStorage.setItem(cartStorage, JSON.stringify([legacyProductLine, storedComboLine]))
    getPublicProducts.mockResolvedValue({ content: [addedProduct], page: 0, size: 20, totalElements: 1, totalPages: 1 })
    getPublicProduct.mockImplementation(async (id) => id === addedProduct.id ? { ...addedDetail, nombre: 'Arena vigente' } : currentCement)
    getPublicProduct.mockReturnValueOnce(addingProduct.promise)
    renderRoute('/catalog')
    await user.click(await screen.findByRole('button', { name: 'Agregar al carrito' }))
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 5 unidades' }))
    const dialog = within(screen.getByRole('dialog'))
    const quote = dialog.getByRole('button', { name: 'Pedir presupuesto' })
    await waitFor(() => expect(quote).toBeEnabled())
    getPublicCombo.mockReturnValueOnce(removedCombo.promise)

    await user.click(quote)
    await user.click(dialog.getByRole('button', { name: `Quitar combo ${combo.nombre}` }))
    fireEvent.change(dialog.getByRole('spinbutton', { name: 'Cantidad' }), { target: { value: '5' } })
    await act(async () => addingProduct.resolve(addedDetail))
    expect(dialog.getByText('Arena')).toBeVisible()
    expect(popup.location.href).toBe('')
    await act(async () => removedCombo.reject(new ApiClientError({ status: 404 })))

    expect(getPublicProduct.mock.calls.filter(([id]) => id === addedProduct.id)).toHaveLength(2)
    expect(new URL(popup.location.href).searchParams.get('text')).toBe('Hola, quisiera pedir un presupuesto:\n\nProducto: Cemento vigente\nPresentación: Peso 50 kg\nCantidad: 5 unidades\nCódigo: CEM-50\n\nProducto: Arena vigente\nCantidad: 1 unidad')
    expect(dialog.queryByText(combo.nombre)).not.toBeInTheDocument()
    expect(JSON.parse(localStorage.getItem(cartStorage)).map((line) => line.quantity)).toEqual([5, 1])
  })

  it('consulta una sola ficha por producto al refrescar varias variantes', async () => {
    const user = userEvent.setup()
    localStorage.setItem(cartStorage, JSON.stringify([legacyProductLine, { ...legacyProductLine, variantId: 13, quantity: 1 }]))
    renderRoute('/catalog')
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 4 unidades' }))
    const dialog = within(screen.getByRole('dialog'))
    expect(await dialog.findByText('Color: Gris')).toBeVisible()
    expect(dialog.getByText('Color: Blanco')).toBeVisible()
    expect(getPublicProduct).toHaveBeenCalledExactlyOnceWith(7, { signal: expect.any(AbortSignal) })
  })

  it.each([['cerrar el carrito', 'Cerrar carrito'], ['quitar la última línea', `Quitar combo ${combo.nombre}`]])('cancela una consulta pendiente al %s', async (_, button) => {
    const user = userEvent.setup()
    const popup = mockQuotePopup()
    localStorage.setItem(cartStorage, JSON.stringify([storedComboLine]))
    renderRoute('/catalog')
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 2 unidades' }))
    const dialog = within(screen.getByRole('dialog'))
    const quote = dialog.getByRole('button', { name: 'Pedir presupuesto' })
    await waitFor(() => expect(quote).toBeEnabled())
    const pending = deferred()
    getPublicCombo.mockReturnValueOnce(pending.promise)
    await user.click(quote)
    const { signal } = getPublicCombo.mock.lastCall[1]
    await user.click(dialog.getByRole('button', { name: button }))
    expect(signal.aborted).toBe(true)
    expect(popup.close).toHaveBeenCalledOnce()
    await act(async () => pending.resolve(comboDetail))
    expect(popup.location.href).toBe('')
    expect(popup.close).toHaveBeenCalledOnce()
  })

  it('excluye combos de la búsqueda y de las vistas de producto aun cuando coincide su ID', async () => {
    enableMetrics()
    const user = userEvent.setup()
    renderRoute('/combos/7')
    expect(await screen.findByRole('heading', { name: combo.nombre })).toBeVisible()
    expect(instrumentation.sendEvent).not.toHaveBeenCalledWith(expect.objectContaining({ type: 'PRODUCT_VIEW' }), expect.anything())

    await user.type(screen.getByRole('textbox', { name: 'Buscar productos o marcas' }), combo.nombre)
    await user.click(screen.getByRole('button', { name: 'Buscar' }))
    expect(await screen.findByRole('heading', { name: product.nombre })).toBeVisible()
    expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ q: combo.nombre }), expect.anything())
    expect(getPublicCombos).not.toHaveBeenCalled()
    expect(screen.queryByRole('heading', { name: combo.nombre })).not.toBeInTheDocument()
    const result = screen.getByRole('heading', { name: product.nombre }).closest('a')
    await user.click(result)
    await waitFor(() => expect(instrumentation.sendEvent).toHaveBeenCalledWith(expect.objectContaining({ type: 'PRODUCT_VIEW', productId: 7 }), expect.anything()))
    expect(instrumentation.sendEvent.mock.calls.filter(([event]) => event.type === 'PRODUCT_VIEW')).toHaveLength(1)
  })

  it('muestra precio tachado y porcentaje de la variante seleccionada, incluso menor a 1 %', async () => {
    const user = userEvent.setup()
    getPublicProduct.mockResolvedValue({ ...product, images: [], caracteristicas: [], variantes: [
      { id: 12, precioReferencia: 1200, precioOferta: 900, porcentajeDescuento: 25, disponible: true, caracteristicaNombre: 'Color', valor: 'Gris' },
      { id: 13, precioReferencia: 1500, precioOferta: 1499, porcentajeDescuento: 0, disponible: true, caracteristicaNombre: 'Color', valor: 'Blanco' },
      { id: 14, precioReferencia: 2000, precioOferta: null, porcentajeDescuento: null, disponible: true, caracteristicaNombre: 'Color', valor: 'Negro' },
    ] })
    renderRoute('/products/7')
    expect(await screen.findByRole('heading', { name: 'Cemento Portland' })).toBeInTheDocument()
    expect(document.querySelector('.detail-offer-price del')).toHaveTextContent(/1.200/)
    expect(document.querySelector('.detail-offer-price strong')).toHaveTextContent(/900/)
    expect(document.querySelector('.detail-offer-price .offer-discount')).toHaveTextContent('25 %')
    await user.click(screen.getByRole('radio', { name: /Blanco/ }))
    expect(document.querySelector('.detail-offer-price strong')).toHaveTextContent(/1.499/)
    expect(document.querySelector('.detail-offer-price .offer-discount')).toHaveTextContent('<1 %')
    await user.click(screen.getByRole('radio', { name: /Negro/ }))
    expect(document.querySelector('.detail-offer-price')).not.toBeInTheDocument()
    expect(document.querySelector('.detail-price')).toHaveTextContent(/2.000/)
  })

  it('muestra oferta en resultados filtrados y relacionados sin cambiar el precio de productos normales', async () => {
    getPublicProducts.mockResolvedValue({ content: [{ ...product, precioOferta: 900, porcentajeDescuento: 25 }], page: 0, size: 20, totalElements: 1, totalPages: 1 })
    const catalogPage = renderRoute('/catalog?categoriaId=3')
    expect(await screen.findByText('25 % de descuento')).toBeInTheDocument()
    expect(document.querySelector('.product-card del')).toHaveTextContent(/1.200/)
    expect(getPublicProducts).toHaveBeenCalledWith(expect.objectContaining({ categoriaId: '3' }), expect.anything())
    catalogPage.unmount()

    getRelatedProducts.mockResolvedValue({ content: [{ ...product, id: 8, nombre: 'Cal', precioOferta: 1100, porcentajeDescuento: 8 }, { ...product, id: 9, nombre: 'Arena' }] })
    renderRoute('/products/7')
    const related = await screen.findByRole('heading', { name: 'Productos relacionados' })
    const section = related.closest('section')
    expect(within(section).getByText('8 % de descuento')).toBeInTheDocument()
    expect(within(section).getByText('Arena').closest('.product-card').querySelector('del')).toBeNull()
  })

  it('usa el precio vigente al agregar, refrescar y presupuestar después de editar y terminar una oferta', async () => {
    const user = userEvent.setup()
    const popup = { location: { href: '' }, close: vi.fn() }
    vi.stubGlobal('open', vi.fn(() => popup))
    let offerPrice = 900
    getPublicProducts.mockResolvedValue({ content: [{ ...product, precioOferta: 900, porcentajeDescuento: 25 }], page: 0, size: 20, totalElements: 1, totalPages: 1 })
    getPublicProduct.mockImplementation(() => Promise.resolve({ ...product, images: [], variantes: [{ id: 12, precioReferencia: 1200, precioOferta: offerPrice, porcentajeDescuento: offerPrice == null ? null : 25, disponible: true, sku: 'CEM-50' }] }))
    renderRoute('/catalog?categoriaId=3')
    expect(await screen.findByText('25 % de descuento')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Agregar al carrito' }))
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 1 unidad' }))
    const dialog = screen.getByRole('dialog', { name: 'Mi carrito' })
    expect(await within(dialog).findByText(/Subtotal:.*900/)).toBeInTheDocument()
    expect(JSON.parse(localStorage.getItem('glg-public-cart-v1'))[0].unitPrice).toBe(900)
    await user.click(within(dialog).getByRole('button', { name: 'Cerrar carrito' }))

    offerPrice = 800
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 1 unidad' }))
    expect(await within(screen.getByRole('dialog', { name: 'Mi carrito' })).findByText(/Subtotal:.*800/)).toBeInTheDocument()
    await waitFor(() => expect(JSON.parse(localStorage.getItem('glg-public-cart-v1'))[0].unitPrice).toBe(800))
    await user.click(within(screen.getByRole('dialog', { name: 'Mi carrito' })).getByRole('button', { name: 'Cerrar carrito' }))

    offerPrice = null
    await user.click(screen.getByRole('button', { name: 'Abrir carrito, 1 unidad' }))
    expect(await within(screen.getByRole('dialog', { name: 'Mi carrito' })).findByText(/Subtotal:.*1.200/)).toBeInTheDocument()
    await waitFor(() => expect(JSON.parse(localStorage.getItem('glg-public-cart-v1'))[0].unitPrice).toBe(1200))
    await user.click(within(screen.getByRole('dialog', { name: 'Mi carrito' })).getByRole('button', { name: 'Pedir presupuesto' }))
    await waitFor(() => expect(popup.location.href).toContain('https://wa.me/'))
    expect(new URL(popup.location.href).searchParams.get('text')).not.toMatch(/\$|1200|1\.200|800|900/)
  })
})
