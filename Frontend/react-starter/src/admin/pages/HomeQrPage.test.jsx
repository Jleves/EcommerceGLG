import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import QRCode from 'qrcode'
import { expect, it, vi } from 'vitest'
import { HomeQrPage } from './HomeQrPage.jsx'

vi.mock('qrcode', () => ({ default: { toDataURL: vi.fn() } }))

const pngUrl = 'data:image/png;base64,cG5n'

it('codifica el inicio del origen actual y ofrece el mismo PNG para vista previa y descarga', async () => {
  const previousUrl = window.location.href
  window.history.replaceState(null, '', '/app/admin/qr?ref=gestion#vista')
  QRCode.toDataURL.mockResolvedValueOnce(pngUrl)

  try {
    render(<HomeQrPage />)
    const homeUrl = `${window.location.origin}/`
    expect(screen.getByRole('link', { name: homeUrl })).toHaveAttribute('href', homeUrl)
    expect(screen.queryByRole('link', { name: 'Descargar PNG' })).not.toBeInTheDocument()
    expect(QRCode.toDataURL).not.toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Generar QR' }))

    expect(QRCode.toDataURL).toHaveBeenCalledWith(homeUrl, expect.objectContaining({ type: 'image/png', margin: 4 }))
    expect(screen.getByRole('img', { name: 'Código QR de la página de inicio' })).toHaveAttribute('src', pngUrl)
    const download = screen.getByRole('link', { name: 'Descargar PNG' })
    expect(download).toHaveAttribute('href', pngUrl)
    expect(download).toHaveAttribute('download', 'glg-corralon-qr.png')
  } finally {
    window.history.replaceState(null, '', previousUrl)
  }
})

it('muestra un error de generación y permite volver a generar el QR', async () => {
  QRCode.toDataURL.mockRejectedValueOnce(new Error('No se pudo dibujar')).mockResolvedValueOnce(pngUrl)
  render(<HomeQrPage />)

  const generate = screen.getByRole('button', { name: 'Generar QR' })
  await userEvent.click(generate)

  expect(screen.getByRole('alert')).toHaveTextContent('No se pudo generar el código QR')
  expect(screen.queryByRole('link', { name: 'Descargar PNG' })).not.toBeInTheDocument()
  expect(generate).toBeEnabled()

  await userEvent.click(generate)
  expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  expect(screen.getByRole('link', { name: 'Descargar PNG' })).toBeInTheDocument()
})
