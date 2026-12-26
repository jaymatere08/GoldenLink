import { useEffect, useState, useCallback } from 'react'
import { Marker, Circle, Polyline } from 'react-leaflet'
import { LocateFixed, MapPin, Milestone, Send, Minus, Plus, WifiOff, CheckCircle2, Ambulance, Hospital, ShieldCheck, Loader2 } from 'lucide-react'
import BaseMap, { divIcon, LastMile } from '../components/BaseMap'
import { post, getDeviceLocation, inPune, STATE_TEXT } from '../lib'

const TYPES = ['Car crash', 'Two-wheeler crash', 'Pedestrian hit', 'Bus / truck crash', 'Vehicle on fire']
const SIGNS = ['Not breathing', 'Heavy bleeding', 'Trapped in vehicle', 'Unconscious']
const QUEUE = 'gl-report-queue'
const MINE = 'gl-my-reports'

const load = (k) => { try { return JSON.parse(localStorage.getItem(k)) || [] } catch { return [] } }
const save = (k, v) => localStorage.setItem(k, JSON.stringify(v))

export default function Reporter({ world, meta, toast }) {
  const [loc, setLoc] = useState(null)          // {lat, lon, accuracy, source}
  const [locating, setLocating] = useState(false)
  const [locError, setLocError] = useState(null)
  const [highway, setHighway] = useState(false)
  const [corridor, setCorridor] = useState('NH48')
  const [km, setKm] = useState('')
  const [type, setType] = useState(TYPES[0])
  const [signs, setSigns] = useState([])
  const [people, setPeople] = useState(1)
  const [queue, setQueue] = useState(load(QUEUE))
  const [mine, setMine] = useState(load(MINE))
  const [view, setView] = useState(load(MINE).length ? 'status' : 'form')
  const [sending, setSending] = useState(false)

  const useMyLocation = () => {
    setLocating(true); setLocError(null)
    getDeviceLocation().then((p) => {
      if (!inPune(p.lat, p.lon)) {
        setLocError('You seem to be outside Pune — GoldenLink only covers Pune right now. Tap the map where the crash is.')
      } else {
        setLoc({ ...p, source: 'device' }); setHighway(false)
      }
    }).catch((e) => setLocError(e.message)).finally(() => setLocating(false))
  }

  const pickOnMap = (lat, lon) => { if (view === 'form') { setLoc({ lat, lon, accuracy: 25, source: 'map' }); setHighway(false); setLocError(null) } }

  // ---- offline queue: retry whenever we are online
  const flush = useCallback(async () => {
    const q = load(QUEUE)
    if (!q.length || !navigator.onLine) return
    const rest = []
    for (const r of q) {
      try {
        await post('/reports', { ...r.body, queuedSeconds: (Date.now() - r.queuedAt) / 1000 })
        const m = [...load(MINE), { key: r.body.reporterKey, at: Date.now() }]
        save(MINE, m); setMine(m)
        toast('Your saved report has been delivered')
      } catch { rest.push(r) }
    }
    save(QUEUE, rest); setQueue(rest)
  }, [toast])
  useEffect(() => {
    flush()
    const h = setInterval(flush, 5000)
    window.addEventListener('online', flush)
    return () => { clearInterval(h); window.removeEventListener('online', flush) }
  }, [flush])

  const send = async () => {
    const description = [type, ...signs].join(' · ')
    const where = highway ? { corridor, km: Number(km) } : { lat: loc.lat, lon: loc.lon, accuracyM: Math.round(loc.accuracy || 25) }
    const body = { ...where, description, victims: people, reporterKey: crypto.randomUUID() }
    setSending(true)
    try {
      if (!navigator.onLine) throw new TypeError('offline')
      await post('/reports', body)
      const m = [...mine, { key: body.reporterKey, at: Date.now() }]
      save(MINE, m); setMine(m); setView('status')
    } catch (e) {
      if (e instanceof TypeError) {           // network failure → keep it and resend later
        const q = [...queue, { body, queuedAt: Date.now() }]
        save(QUEUE, q); setQueue(q); setView('status')
      } else toast(e.message, true)
    } finally { setSending(false) }
  }

  const ready = highway ? km !== '' : !!loc
  const corridors = meta ? Object.entries(meta.corridors) : []
  const myIncidents = (world?.incidents || []).filter((i) => mine.some((m) => m.key === i.reporterKey))
  const latest = myIncidents[0]

  return (
    <div className="mobile-page">
      <div className="mobile-map">
        <BaseMap onClick={pickOnMap} focus={view === 'status' && latest ? [latest.lat, latest.lon] : loc ? [loc.lat, loc.lon] : null} focusZoom={15}
          cursor={view === 'form' ? 'crosshair' : undefined}>
          {view === 'form' && loc && !highway && [
            <Circle key="a" center={[loc.lat, loc.lon]} radius={loc.accuracy || 25} pathOptions={{ color: '#f07167', weight: 1, fillOpacity: 0.1 }} />,
            <Marker key="m" position={[loc.lat, loc.lon]} icon={divIcon('<div class="pin"><span></span></div>')} />,
          ]}
          {view === 'status' && latest && <StatusMapLayers inc={latest} world={world} />}
        </BaseMap>
        {view === 'form' && !loc && !highway && <div className="map-tip">Tap the map to drop a pin where the crash is</div>}
      </div>

      <div className="sheet">
        {view === 'form' ? (
          <>
            <h2>Report a crash</h2>
            <p className="sub">Stay safe first. This takes less than a minute.</p>

            <div className="step-t"><b>1</b> Where is it?</div>
            {!highway && (
              <>
                <button className="btn coral block big" onClick={useMyLocation} disabled={locating}>
                  {locating ? <Loader2 size={18} className="spin" /> : <LocateFixed size={18} />}
                  {locating ? 'Finding you…' : loc?.source === 'device' ? 'Update my location' : 'Use my current location'}
                </button>
                {loc && (
                  <div className="loc-ok">
                    <MapPin size={15} />
                    <span>{loc.source === 'device' ? `Your location · accurate to ${Math.round(loc.accuracy)} m` : 'Pin dropped on the map'}</span>
                  </div>
                )}
                {locError && <div className="loc-err">{locError}</div>}
              </>
            )}
            <button className="link-btn" onClick={() => setHighway(!highway)}>
              <Milestone size={14} /> {highway ? 'Use my location or a map pin instead' : 'On a highway? Use the kilometre stone'}
            </button>
            {highway && (
              <div className="grid2" style={{ marginTop: 6 }}>
                <select className="inp" value={corridor} onChange={(e) => setCorridor(e.target.value)}>
                  {corridors.map(([k, ms]) => <option key={k} value={k}>{ms[0].label}</option>)}
                </select>
                <input className="inp" type="number" inputMode="decimal" placeholder="km, e.g. 14.2" value={km} onChange={(e) => setKm(e.target.value)} />
              </div>
            )}

            <div className="step-t"><b>2</b> What happened?</div>
            <div className="choice">
              {TYPES.map((t) => <button key={t} className={type === t ? 'on' : ''} onClick={() => setType(t)}>{t}</button>)}
            </div>
            <div className="choice" style={{ marginTop: 8 }}>
              {SIGNS.map((s) => (
                <button key={s} className={`${signs.includes(s) ? 'on coral' : ''}`} onClick={() => setSigns(signs.includes(s) ? signs.filter((x) => x !== s) : [...signs, s])}>{s}</button>
              ))}
            </div>

            <div className="step-t"><b>3</b> How many people are hurt?</div>
            <div className="stepper">
              <button onClick={() => setPeople(Math.max(1, people - 1))}><Minus size={16} /></button>
              <b className="num">{people}</b>
              <button onClick={() => setPeople(Math.min(30, people + 1))}><Plus size={16} /></button>
            </div>

            <button className="btn gold block big" style={{ marginTop: 18 }} disabled={!ready || sending} onClick={send}>
              <Send size={17} /> {sending ? 'Sending…' : 'Send report'}
            </button>
            <div className="note" style={{ textAlign: 'center' }}>No signal? We’ll save it and send it automatically.</div>
            {mine.length > 0 && <button className="link-btn" onClick={() => setView('status')}>See my reports</button>}
          </>
        ) : (
          <ReportStatus inc={latest} queued={queue.length} world={world} onNew={() => { setView('form'); setLoc(null); setSigns([]); setPeople(1) }} />
        )}
      </div>
    </div>
  )
}

function StatusMapLayers({ inc, world }) {
  const amb = inc.active && world.ambulances.find((a) => a.id === inc.active.ambulanceId)
  return (
    <>
      <LastMile inc={inc} />
      <Marker position={[inc.lat, inc.lon]} icon={divIcon('<div class="pin"><span></span></div>')} />
      {amb?.route && amb.incidentId === inc.id && <Polyline positions={amb.route} pathOptions={{ color: '#e3a63b', weight: 5 }} />}
      {amb && <Marker position={[amb.lat, amb.lon]} icon={divIcon(`<div class="amb-marker ${amb.status}"><span class="dot">✚</span>${amb.id}</div>`)} />}
    </>
  )
}

function ReportStatus({ inc, queued, world, onNew }) {
  if (!inc) {
    return (
      <div className="status-box">
        {queued > 0 ? (
          <>
            <div className="status-ic peach"><WifiOff size={30} /></div>
            <h2>Saved — waiting for signal</h2>
            <p className="sub">Your report is stored on this phone and will be sent automatically as soon as you’re back online.</p>
          </>
        ) : (
          <>
            <div className="status-ic gold"><Loader2 size={30} className="spin" /></div>
            <h2>Sending…</h2>
          </>
        )}
        <button className="btn block" onClick={onNew}>Report another crash</button>
      </div>
    )
  }
  const amb = inc.active && world.ambulances.find((a) => a.id === inc.active.ambulanceId)
  const done = ['HANDOVER', 'CLOSED'].includes(inc.state)
  const etaMin = amb?.etaS && amb.routeKind === 'TO_SCENE' ? Math.max(1, Math.round(amb.etaS / 60)) : null
  return (
    <div className="status-box">
      <div className={`status-ic ${done ? 'mint' : 'gold'}`}>{done ? <CheckCircle2 size={30} /> : <Ambulance size={30} />}</div>
      <h2>{inc.active ? STATE_TEXT[inc.state] : 'Help is being arranged'}</h2>
      <p className="sub">Report #{inc.id} received.{etaMin ? ` The ambulance is about ${etaMin} min away.` : ''}</p>
      {inc.active && (
        <div className="card">
          <div className="kv">
            <span><Ambulance size={13} /> Ambulance</span><b>{inc.active.ambulanceId}</b>
            <span><Hospital size={13} /> Hospital</span><b>{inc.active.hospitalName}</b>
          </div>
        </div>
      )}
      {!done && (
        <div className="tips">
          <div><ShieldCheck size={15} /> Move to a safe place and switch on hazard lights.</div>
          <div><ShieldCheck size={15} /> Don’t move injured people unless there is fire or danger.</div>
          <div><ShieldCheck size={15} /> Keep your phone on — the crew may call you.</div>
        </div>
      )}
      <button className="btn block" onClick={onNew}>Report another crash</button>
    </div>
  )
}
