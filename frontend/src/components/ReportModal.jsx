import { useState } from 'react'
import { MapPin, Milestone, WifiOff, Send, MousePointerClick } from 'lucide-react'
import { post } from '../lib'

/** Reporter flow (S1–S3): GPS pick or highway chainage, optional offline-queue simulation. */
export default function ReportModal({ meta, picked, onPickOnMap, onClose, onCreated, toast }) {
  const [mode, setMode] = useState(picked ? 'gps' : 'chainage')
  const [corridor, setCorridor] = useState('NH48')
  const [km, setKm] = useState(12.4)
  const [desc, setDesc] = useState('Car overturned, two occupants injured')
  const [victims, setVictims] = useState(2)
  const [offline, setOffline] = useState(false)
  const corridors = meta ? Object.entries(meta.corridors) : []
  const maxKm = corridors.find(([k]) => k === corridor)?.[1]?.slice(-1)[0]?.km ?? 40

  const submit = () => {
    const body = {
      description: desc, victims: Number(victims), reporterKey: crypto.randomUUID(),
      queuedSeconds: offline ? 70 : null,
      ...(mode === 'gps' ? { lat: picked.lat, lon: picked.lon, accuracyM: 30 } : { corridor, km: Number(km) }),
    }
    post('/reports', body).then((inc) => { toast(`Incident #${inc.id} created · provisional plan ready`); onCreated(inc.id) }).catch((e) => toast(e.message, true))
  }

  return (
    <div className="modal-bg" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()}>
        <h2>New incident</h2>
        <p className="sub">For calls taken in the control room. Witnesses can use the “Report a crash” page.</p>
        <div className="choice">
          <button className={mode === 'chainage' ? 'on' : ''} onClick={() => setMode('chainage')}><Milestone size={13} /> Highway chainage</button>
          <button className={mode === 'gps' ? 'on' : ''} onClick={() => setMode('gps')}><MapPin size={13} /> GPS / map pin</button>
        </div>

        {mode === 'chainage' ? (
          <>
            <label className="f">Corridor</label>
            <select className="inp" value={corridor} onChange={(e) => setCorridor(e.target.value)}>
              {corridors.map(([k, ms]) => <option key={k} value={k}>{ms[0].label}</option>)}
            </select>
            <label className="f">Kilometre stone · <span className="num" style={{ color: 'var(--gold-deep)' }}>km {Number(km).toFixed(1)}</span></label>
            <input className="range" type="range" min={0} max={maxKm} step={0.1} value={km} onChange={(e) => setKm(e.target.value)} />
            
          </>
        ) : (
          <>
            <label className="f">Location</label>
            {picked ? (
              <div className="inp num" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                {picked.lat.toFixed(5)}, {picked.lon.toFixed(5)}
                <button className="btn sm" onClick={onPickOnMap}><MousePointerClick size={12} /> Re-pick</button>
              </div>
            ) : (
              <button className="btn block" onClick={onPickOnMap}><MousePointerClick size={14} /> Pick on the map</button>
            )}
          </>
        )}

        <div className="grid2">
          <div>
            <label className="f">What happened</label>
            <input className="inp" value={desc} onChange={(e) => setDesc(e.target.value)} />
          </div>
          <div>
            <label className="f">Victims</label>
            <input className="inp" type="number" min={1} max={30} value={victims} onChange={(e) => setVictims(e.target.value)} />
          </div>
        </div>
        <div className="foot">
          <button className="btn ghost" onClick={onClose}>Cancel</button>
          <button className="btn gold" disabled={mode === 'gps' && !picked} onClick={submit}><Send size={14} /> Create incident</button>
        </div>
      </div>
    </div>
  )
}
