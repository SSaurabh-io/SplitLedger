import { useEffect, useState } from 'react'
import QRCode from 'qrcode'
import { formatInr, type SimplifiedTransfer } from '../services/api'

type Props = {
  transfer: SimplifiedTransfer | null
  onClose: () => void
  onMarkSettled: (transfer: SimplifiedTransfer) => void
  busy: boolean
}

export default function UpiQrModal({ transfer, onClose, onMarkSettled, busy }: Props) {
  const [dataUrl, setDataUrl] = useState<string>('')
  const [copied, setCopied] = useState(false)

  useEffect(() => {
    if (!transfer?.upiDeepLink) {
      setDataUrl('')
      return
    }
    let active = true
    QRCode.toDataURL(transfer.upiDeepLink, {
      width: 224,
      margin: 2,
      color: { dark: '#0f172a', light: '#ffffff' },
    })
      .then((url) => {
        if (active) setDataUrl(url)
      })
      .catch(() => {
        if (active) setDataUrl('')
      })
    return () => {
      active = false
    }
  }, [transfer])

  if (!transfer || !transfer.upiDeepLink) return null

  async function handleCopy() {
    if (!transfer?.toUpiId) return
    await navigator.clipboard.writeText(transfer.toUpiId)
    setCopied(true)
    setTimeout(() => setCopied(false), 1800)
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="row-between" style={{ marginBottom: 14 }}>
          <div>
            <div className="modal-title">Settle via UPI</div>
            <div className="muted small">
              {transfer.fromName} to {transfer.toName}
            </div>
          </div>
          <button type="button" className="btn btn-sm" onClick={onClose}>
            Close
          </button>
        </div>

        <div className="qr-stage">
          {dataUrl ? (
            <img src={dataUrl} alt="UPI Payment QR Code" width={224} height={224} />
          ) : (
            <div className="muted small">Generating QR...</div>
          )}
        </div>

        <div className="qr-meta">
          <div className="row-between">
            <span className="muted small">Amount</span>
            <strong className="mono">{formatInr(transfer.amountPaise)}</strong>
          </div>
          <div className="row-between">
            <span className="muted small">Payee UPI</span>
            <span className="row" style={{ gap: 6 }}>
              <span className="mono small">{transfer.toUpiId}</span>
              <button type="button" className="btn btn-sm" onClick={handleCopy}>
                {copied ? 'Copied' : 'Copy'}
              </button>
            </span>
          </div>
        </div>

        <p className="muted small" style={{ margin: '12px 0 14px' }}>
          Scan with GPay, PhonePe, or Paytm. Once paid, record the settlement to update the double-entry ledger.
        </p>

        <div className="row">
          <a className="btn" style={{ flex: 1 }} href={transfer.upiDeepLink}>
            Open UPI App
          </a>
          <button
            type="button"
            className="btn btn-primary"
            style={{ flex: 1 }}
            disabled={busy}
            onClick={() => {
              onMarkSettled(transfer)
              onClose()
            }}
          >
            Mark as Paid
          </button>
        </div>
      </div>
    </div>
  )
}
