import { useEffect, useState } from 'react'

interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>
}

type InstallWindow = Window & { __slInstallPrompt?: BeforeInstallPromptEvent | null }

export function InstallAppButton({ size = 'sm' }: { size?: 'sm' | 'md' }) {
  const [deferredPrompt, setDeferredPrompt] = useState<BeforeInstallPromptEvent | null>(
    () => (window as InstallWindow).__slInstallPrompt ?? null,
  )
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

    const syncPrompt = () => {
      const captured = (window as InstallWindow).__slInstallPrompt ?? null
      if (captured) setDeferredPrompt(captured)
    }
    syncPrompt()

    const onBeforeInstall = (e: Event) => {
      e.preventDefault()
      const evt = e as BeforeInstallPromptEvent
      ;(window as InstallWindow).__slInstallPrompt = evt
      setDeferredPrompt(evt)
    }
    const onInstalled = () => {
      setIsInstalled(true)
      ;(window as InstallWindow).__slInstallPrompt = null
      setDeferredPrompt(null)
      setShowHint(false)
    }

    window.addEventListener('sl-install-ready', syncPrompt)
    window.addEventListener('beforeinstallprompt', onBeforeInstall)
    window.addEventListener('appinstalled', onInstalled)
    return () => {
      window.removeEventListener('sl-install-ready', syncPrompt)
      window.removeEventListener('beforeinstallprompt', onBeforeInstall)
      window.removeEventListener('appinstalled', onInstalled)
    }
  }, [])

  if (isInstalled) {
    return null
  }

  async function handleInstall() {
    const promptEvent = deferredPrompt ?? (window as InstallWindow).__slInstallPrompt ?? null
    if (promptEvent) {
      await promptEvent.prompt()
      const choice = await promptEvent.userChoice
      if (choice.outcome === 'accepted') {
        setIsInstalled(true)
      }
      ;(window as InstallWindow).__slInstallPrompt = null
      setDeferredPrompt(null)
      return
    }
    setShowHint((v) => !v)
  }

  const hintText =
    platform === 'ios'
      ? 'In Safari, tap Share then Add to Home Screen.'
      : platform === 'android'
        ? 'Tap the browser menu (⋮) then Install app or Add to Home screen.'
        : 'In Safari, click Share → Add to Dock. In Chrome, click the Install icon in the address bar.'

  return (
    <span style={{ position: 'relative', display: 'inline-flex', alignItems: 'center' }}>
      <button
        type="button"
        className={size === 'md' ? 'btn' : 'btn btn-sm'}
        style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', whiteSpace: 'nowrap' }}
        onClick={() => void handleInstall()}
      >
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="M12 3v12" />
          <path d="m7 10 5 5 5-5" />
          <path d="M5 21h14" />
        </svg>
        Install App
      </button>
      {showHint && (
        <span
          role="status"
          style={{
            position: 'absolute',
            top: 'calc(100% + 8px)',
            right: 0,
            zIndex: 60,
            width: '240px',
            padding: '9px 11px',
            borderRadius: '8px',
            fontSize: '12px',
            lineHeight: 1.45,
            background: '#0F172A',
            color: '#F8FAFC',
            boxShadow: '0 10px 26px rgba(15, 23, 42, 0.28)',
          }}
        >
          {hintText}
        </span>
      )}
    </span>
  )
}
