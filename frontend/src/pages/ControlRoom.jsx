import { useEffect, useState } from 'react'
import { Pause, Play, FastForward, Plus, Sparkles, RotateCcw, ChevronDown } from 'lucide-react'
import { IncidentList, AlertFeed } from '../components/Sidebar'
import MapView from '../components/MapView'
import IncidentPanel from '../components/IncidentPanel'
import ReportModal from '../components/ReportModal'
import { post, pct } from '../lib'

const SCENARIOS = [
  { id: 'demo', title: 'One crash on NH48', sub: 'Car vs truck near Warje' },
  { id: 'pileup', title: 'Pile-up: 3 crashes', sub: 'Crashes compete for the same ambulance' },
  { id: 'single-solapur', title: 'Tanker on Solapur Road', sub: 'Near Hadapsar' },
  { id: 'reset', title: 'Clear everything', sub: 'Fleet back to base' },
]

export default function ControlRoom({ world, meta, toast }) {
  const [selected, setSelected] = useState(null)
  const [reportOpen, setReportOpen] = useState(false)
  const [picked, setPicked] = useState(null)
  const [mode, setMode] = useState(null)
  const [menu, setMenu] = useState(false)

  useEffect(() => {
    if (!world) return
    if (!selected || !world.incidents.some((i) => i.id === selected)) {
      const first = world.incidents.find((i) => i.state !== 'CLOSED')
      setSelected(first ? first.id : null)
    }
  }, [world, selected])

  const onPick = (lat, lon) => {
    if (mode === 'pick') { setPicked({ lat, lon }); setMode(null); setReportOpen(true) }
    else if (mode === 'closure') {
      post('/roads/close', { lat, lon, radiusM: 350 }).then(() => toast('Road closed — routes updated')).catch((e) => toast(e.message, true))
      setMode(null)
    }
  }
  const c = world?.clock
  const m = world?.metrics || {}
  const run = (id) => post(`/sim/scenario/${id}`).then(() => toast(id === 'reset' ? 'Cleared' : 'Scenario loaded')).catch((e) => toast(e.message, true))

  return (
    <div className="control">
      <div className="toolbar">
        <div className="seg" title="Simulation speed">
          <button className={c?.paused ? 'on' : ''} onClick={() => post('/sim/speed', { paused: !c?.paused })}>{c?.paused ? <Play size={13} /> : <Pause size={13} />}</button>
          {[1, 5, 20, 60].map((s) => (
            <button key={s} className={!c?.paused && c?.speed === s ? 'on' : ''} onClick={() => post('/sim/speed', { speed: s, paused: false })}>{s}×</button>
          ))}
          <button onClick={() => post('/sim/fastforward', { seconds: 300 })} title="Skip ahead 5 minutes"><FastForward size={13} /> 5m</button>
        </div>
        <div className="tb-stat"><b className="num">{m.open ?? 0}</b> open</div>
        <div className="tb-stat"><b className="num">{m.fleetSize ? m.fleetSize - (m.fleetBusy ?? 0) : '–'}</b> ambulances free</div>
        {m.goldenHourMetRate >= 0 && <div className="tb-stat"><b className="num" style={{ color: 'var(--mint-deep)' }}>{pct(m.goldenHourMetRate)}</b> on time</div>}
        <div className="spacer" />
        <div className="menu">
          <button className="btn" onClick={() => setMenu(!menu)}><Sparkles size={15} color="#e3a63b" /> Demo <ChevronDown size={13} /></button>
          {menu && (
            <div className="menu-pop glass" onMouseLeave={() => setMenu(false)}>
              {SCENARIOS.map((s) => (
                <button key={s.id} onClick={() => { run(s.id); setMenu(false) }}>
                  {s.id === 'reset' ? <RotateCcw size={16} color="#9a8e83" /> : <Sparkles size={16} color="#e3a63b" />}
                  <div><b>{s.title}</b><small>{s.sub}</small></div>
                </button>
              ))}
            </div>
          )}
        </div>
        <button className="btn gold" onClick={() => { setPicked(null); setReportOpen(true) }}><Plus size={16} /> New incident</button>
      </div>

      <div className="main">
        <div className="col">
          <IncidentList world={world} selected={selected} onSelect={setSelected} />
          <AlertFeed world={world} onSelect={setSelected} />
        </div>
        <MapView world={world} meta={meta} selected={selected} onSelect={setSelected} mode={mode} setMode={setMode} onPick={onPick} />
        <div className="col">
          <IncidentPanel world={world} selected={selected} toast={toast} />
        </div>
      </div>

      {reportOpen && (
        <ReportModal meta={meta} picked={picked} toast={toast}
          onPickOnMap={() => { setReportOpen(false); setMode('pick') }}
          onClose={() => setReportOpen(false)}
          onCreated={(id) => { setReportOpen(false); setSelected(id) }} />
      )}
    </div>
  )
}
