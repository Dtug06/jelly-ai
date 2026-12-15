import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'

function App() {
  const [connection, setConnection] = useState('Checking')
  const [health, setHealth] = useState('Unknown')
  const [error, setError] = useState('None')
  useEffect(() => {
    const controller = new AbortController()
    fetch(`${import.meta.env.VITE_API_BASE_URL ?? ''}/actuator/health`, { signal: controller.signal })
      .then(async response => {
        setConnection('Connected')
        const body: unknown = await response.json()
        if (typeof body !== 'object' || body === null || !('status' in body) || typeof body.status !== 'string') throw new Error('Invalid health response')
        setHealth(body.status)
        if (!response.ok) setError(`Health request failed (HTTP ${response.status})`)
      }).catch((err: unknown) => {
        if (controller.signal.aborted) return
        setConnection('Unavailable')
        setError(err instanceof Error ? err.message : 'Request failed')
      })
    return () => controller.abort()
  }, [])
  return <main><h1>Jelly AI</h1><p>Backend: {connection}</p><p>Health: {health}</p><p>Error: {error}</p></main>
}

createRoot(document.getElementById('root')!).render(<App />)
