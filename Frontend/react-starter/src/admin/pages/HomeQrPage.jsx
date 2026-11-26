import { useState } from 'react'

export function HomeQrPage() {
  const homeUrl = new URL('/', window.location.origin).href
  const [qr, setQr] = useState({ status: 'idle' })
  const generating = qr.status === 'generating'

  async function generateQr() {
    setQr({ status: 'generating' })
    try {
      const { default: QRCode } = await import('qrcode')
      const imageUrl = await QRCode.toDataURL(homeUrl, { type: 'image/png', width: 1024, margin: 4 })
      setQr({ status: 'ready', imageUrl })
    } catch {
      setQr({ status: 'error' })
    }
  }

  return (
    <section className="mx-auto max-w-3xl">
      <h1 className="text-3xl font-bold">Código QR</h1>
      <div className="mt-6 rounded-xl border border-slate-200 bg-white p-4 sm:p-6">
        <p className="font-bold">Dirección de inicio</p>
        <a className="mt-1 inline-block text-emerald-700 underline [overflow-wrap:anywhere]" href={homeUrl}>
          {homeUrl}
        </a>

        <div className="mt-5">
          <button className="min-h-11 w-full rounded-lg bg-emerald-700 px-4 py-2 font-bold text-white disabled:opacity-50 sm:w-auto"
            type="button" disabled={generating} onClick={generateQr}>
            {generating ? 'Generando QR…' : 'Generar QR'}
          </button>
        </div>

        {qr.status === 'error' && <p className="mt-4 text-red-800" role="alert">No se pudo generar el código QR. Volvé a intentarlo.</p>}
        {qr.status === 'ready' && (
          <figure className="mt-6 flex flex-col items-start gap-4">
            <img className="block h-auto w-64 max-w-full border border-slate-200" width="1024" height="1024"
              src={qr.imageUrl} alt="Código QR de la página de inicio" />
            <a className="flex min-h-11 w-full items-center justify-center rounded-lg border border-slate-300 px-4 py-2 font-bold text-slate-900 hover:bg-slate-100 hover:no-underline sm:w-auto"
              href={qr.imageUrl} download="glg-corralon-qr.png">
              Descargar PNG
            </a>
          </figure>
        )}
      </div>
    </section>
  )
}
