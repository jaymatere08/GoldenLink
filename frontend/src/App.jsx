import { useEffect, useState, useCallback } from 'react'
import { CheckCircle2, AlertTriangle } from 'lucide-react'
import Nav from './components/Nav'
import Home from './pages/Home'
import ControlRoom from './pages/ControlRoom'
import Reporter from './pages/Reporter'
import Crew from './pages/Crew'
import HospitalPage from './pages/HospitalPage'
import { useWorld, useRoute, get } from './lib'

export default function App() {
  const { world, live } = useWorld()
  const route = useRoute()
  const [meta, setMeta] = useState(null)
  const [toastMsg, setToastMsg] = useState(null)

  useEffect(() => { get('/meta').then(setMeta).catch(() => {}) }, [])
  const toast = useCallback((msg, err = false) => setToastMsg({ msg, err, id: Date.now() }), [])
  useEffect(() => {
    if (!toastMsg) return
    const h = setTimeout(() => setToastMsg(null), 3200)
    return () => clearTimeout(h)
  }, [toastMsg])

  const props = { world, meta, toast }
  const page = {
    control: <ControlRoom {...props} />,
    report: <Reporter {...props} />,
    ambulance: <Crew {...props} />,
    hospital: <HospitalPage {...props} />,
  }[route] ?? <Home world={world} />

  return (
    <div className="app">
      <Nav route={route} world={world} live={live} />
      <div className="page">{world || route === 'home' ? page : <div className="empty">Connecting to GoldenLink…</div>}</div>
      {toastMsg && (
        <div className={`toast ${toastMsg.err ? 'err' : ''}`} key={toastMsg.id}>
          {toastMsg.err ? <AlertTriangle size={16} /> : <CheckCircle2 size={16} color="#2bb89a" />} {toastMsg.msg}
        </div>
      )}
    </div>
  )
}
