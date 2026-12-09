import { useEffect, useState } from 'react'

interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>
}

export function InstallAppButton() {
  const [deferredPrompt, setDeferredPrompt] = useState<BeforeInstallPromptEvent | null>(null)
  const [isInstalled, setIsInstalled] = useState(false)
  const [platform, setPlatform] = useState<'ios' | 'android' | 'desktop'>('desktop')
  const [showHint, setShowHint] = useState(false)

  useEffect(() => {
    const standalone =
      window.matchMedia('(display-mode: standalone)').matches ||
      (window.navigator as Navigator & { standalone?: boolean }).standalone === true
    if (standalone) {
      setIsInstalled(true)
      return
    }

    const ua = window.navigator.userAgent
    if (/iPhone|iPad|iPod/i.test(ua)) {
      setPlatform('ios')
    } else if (/Android/i.test(ua)) {
      setPlatform('android')
    } else {
      setPlatform('desktop')
    }

    const onBeforeInstall = (e: Event) => {
      e.preventDefault()
      setDeferredPrompt(e as BeforeInstallPromptEvent)
    }
    const onInstalled = () => {
      setIsInstalled(true)
      setDeferredPrompt(null)
      setShowHint(false)
    }

    window.addEventListener('beforeinstallprompt', onBeforeInstall)
    window.addEventListener('appinstalled', onInstalled)
    return () => {
      window.removeEventListener('beforeinstallprompt', onBeforeInstall)
      window.removeEventListener('appinstalled', onInstalled)
    }
  }, [])

  if (isInstalled) {
    return null
  }

  async function handleInstall() {
    if (deferredPrompt) {
      await deferredPrompt.prompt()
      const choice = await deferredPrompt.userChoice
      if (choice.outcome === 'accepted') {
        setIsInstalled(true)
      }
      setDeferredPrompt(null)
      return
    }
    setShowHint((v) => !v)
  }

  const hintText =
    platform === 'ios'
      ? 'Tap Share (↑) then Add to Home Screen.'
      : platform === 'android'
        ? 'Tap the browser menu (⋮) then Install app or Add to Home screen.'
        : 'In Safari, click Share → Add to Dock. In Chrome, click the Install icon in the address bar.'

  return (
    <span style={{ position: 'relative', display: 'inline-flex', alignItems: 'center' }}>
      <button type="button" className="btn btn-sm" onClick={() => void handleInstall()}>
        Install App
      </button>
      {showHint && (
        <span
          role="status"
          style={{
            position: 'absolute',
            top: 'calc(100% + 6px)',
            right: 0,
            zIndex: 50,
            width: '235px',
            padding: '8px 10px',
            borderRadius: '8px',
            fontSize: '12px',
            lineHeight: 1.45,
            background: '#0F172A',
            color: '#F8FAFC',
            boxShadow: '0 8px 24px rgba(15, 23, 42, 0.28)',
          }}
        >
          {hintText}
        </span>
      )}
    </span>
  )
}
