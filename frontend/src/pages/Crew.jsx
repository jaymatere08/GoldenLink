import { useEffect, useRef, useState } from 'react'
import { Marker, Polyline, Circle } from 'react-leaflet'
import { Navigation, MapPin, Hospital, Users, Radio, RadioTower, Wrench, CheckCircle2, ArrowRight, Home as HomeIc } from 'lucide-react'
import BaseMap, { divIcon, LastMile } from '../components/BaseMap'
import Ring from '../components/Ring'
import { post, watchDeviceLocation, inPune, PROFILE_LABEL, PROFILE_TONE } from '../lib'

const UNIT_KEY = 'gl-unit'

/** What the crew sees and the one action they can take, per status. */
const STEP = {
  AVAILABLE: { title: 'Standing by', tone: 'mint', action: null },
  DISPATCHED: { title: 'Drive to the crash', tone: 'gold', action: 'Arrived on scene' },
  ON_SCENE: { title: 'Treat and load the patient', tone: 'peach', action: 'Patient loaded — leave for hospital' },
  TRANSPORTING: { title: 'Take the patient to hospital', tone: 'coral', action: 'Arrived at hospital' },
  AT_HOSPITAL: { title: 'Hand over the patient', tone: 'coral', action: 'Handover complete' },
  RETURNING: { title: 'Returning to base', tone: 'lilac', action: 'Back at base' },
  OFFLINE: { title: 'Out of service', tone: 'gray', action: null },
}

export default function Crew({ world, toast }) {
  const ambs = world?.ambulances || []
  const [unit, setUnit] = useState(localStorage.getItem(UNIT_KEY) || 'A-01')
  const [sharing, setSharing] = useState(false)
  const [fix, setFix] = useState(null)
  const [gpsError, setGpsError] = useState(null)
  const lastSent = useRef(0)
  const a = ambs.find((x) => x.id === unit)
  const inc = a?.incidentId ? world.incidents.find((i) => i.id === a.incidentId) : null
  const hosp = inc?.active ? world.hospitals.find((h) => h.id === inc.active.hospitalId) : null
  const req = inc ? world.requests.find((r) => r.id === inc.requestId) : null

  useEffect(() => { localStorage.setItem(UNIT_KEY, unit) }, [unit])

  // live device GPS → telemetry (throttled to one fix every 3 s)
  useEffect(() => {
    if (!sharing) return
    setGpsError(null)
    const stop = watchDeviceLocation((p) => {
      setFix(p)
      if (!inPune(p.lat, p.lon)) { setGpsError('Your device is outside Pune, so its position is not sent. The simulator keeps driving this unit.'); return }
      setGpsError(null)
      if (Date.now() - lastSent.current < 3000) return
      lastSent.current = Date.now()
      post(`/ambulances/${unit}/telemetry`, { lat: p.lat, lon: p.lon, accuracy: p.accuracy }).catch(() => {})
    }, (e) => { setGpsError(e.message); setSharing(false) })
    return () => { stop(); post(`/ambulances/${unit}/telemetry/stop`).catch(() => {}) }
  }, [sharing, unit])

  if (!a) return <div className="empty">Loading…</div>
  const step = STEP[a.status] || STEP.AVAILABLE
  const etaMin = a.etaS ? Math.max(1, Math.round(a.etaS / 60)) : null
  const next = () => post(`/ambulances/${a.id}/advance`).then(() => toast('Status updated')).catch((e) => toast(e.message, true))
  const breakdown = () => {
    if (!window.confirm(`Report ${a.id} as broken down? The control room will send another ambulance.`)) return
    post(`/ambulances/${a.id}/unavailable`).then(() => toast('Breakdown reported — control room is reassigning')).catch((e) => toast(e.message, true))
  }
  const target = a.status === 'TRANSPORTING' || a.status === 'AT_HOSPITAL' ? hosp : null
  const destination = a.routeKind === 'TO_SCENE' ? inc && [inc.lat, inc.lon] : a.routeKind === 'TO_HOSPITAL' ? hosp && [hosp.lat, hosp.lon] : null

  return (
    <div className="split-page">
      <div className="split-map">
        <BaseMap focus={[a.lat, a.lon]} focusZoom={14}>
          {a.route && <Polyline positions={a.route} pathOptions={{ color: a.routeKind === 'TO_HOSPITAL' ? '#f07167' : a.routeKind === 'TO_BASE' ? '#9b8afb' : '#e3a63b', weight: 6 }} />}
          {inc && inc.state !== 'CLOSED' && <LastMile inc={inc} />}
          {inc && inc.state !== 'CLOSED' && <Marker position={[inc.lat, inc.lon]} icon={divIcon('<div class="pin"><span></span></div>')} />}
          {hosp && <Marker position={[hosp.lat, hosp.lon]} icon={divIcon('<div class="hosp-marker target">+</div>')} />}
          {fix && sharing && <Circle center={[fix.lat, fix.lon]} radius={fix.accuracy} pathOptions={{ color: '#2bb89a', weight: 1, fillOpacity: 0.12 }} />}
          <Marker position={[a.lat, a.lon]} zIndexOffset={1000} icon={divIcon(`<div class="amb-marker ${a.status} big"><span class="dot">✚</span>${a.id}</div>`)} />
        </BaseMap>
        {destination && etaMin && (
          <div className="map-eta glass"><Navigation size={16} /> <b className="num">{etaMin} min</b> to {a.routeKind === 'TO_SCENE' ? 'crash' : 'hospital'}</div>
        )}
      </div>

      <div className="split-panel">
        <div className="panel-top">
          <label className="f" style={{ marginTop: 0 }}>Your ambulance</label>
          <select className="inp" value={unit} onChange={(e) => { setSharing(false); setUnit(e.target.value) }}>
            {ambs.map((x) => <option key={x.id} value={x.id}>{x.id} · {x.type} · {x.base}</option>)}
          </select>
        </div>

        <div className={`job-card ${step.tone}`}>
          <span className={`pill ${step.tone}`}>{a.status.replace('_', ' ')}</span>
          <h2>{step.title}</h2>
          {a.status === 'AVAILABLE' && <p>At {a.base}. You’ll see your next job here.</p>}
          {a.status === 'RETURNING' && <p>Heading back to {a.base}.</p>}
          {a.status === 'OFFLINE' && <p>This unit is marked unavailable.</p>}
          {inc && a.status === 'DISPATCHED' && <p><MapPin size={14} /> {inc.chainageLabel || 'Pinned location'}{etaMin ? ` · about ${etaMin} min` : ''}</p>}
          {target && <p><Hospital size={14} /> {target.name}{etaMin && a.status === 'TRANSPORTING' ? ` · about ${etaMin} min` : ''}</p>}
          {step.action && <button className="btn gold block big" onClick={next}><CheckCircle2 size={18} /> {step.action}</button>}
          {a.status === 'OFFLINE' && <button className="btn mint block big" onClick={() => post(`/ambulances/${a.id}/restore`)}><Wrench size={16} /> Back in service</button>}
        </div>

        {inc && inc.state !== 'CLOSED' && (
          <div className="card">
            <div style={{ display: 'flex', gap: 12, alignItems: 'center' }}>
              <Ring inc={inc} t={world.clock.t} size={64} />
              <div style={{ flex: 1 }}>
                <b>#{inc.id}</b> <span className={`pill ${PROFILE_TONE[inc.profile]}`}>{PROFILE_LABEL[inc.profile]}</span>
                <div className="note" style={{ marginTop: 3 }}>{inc.description}</div>
                <div className="note"><Users size={12} /> {inc.victims} hurt · needs {inc.capabilities.join(', ')}</div>
              </div>
            </div>
            {hosp && (
              <div className="hosp-line">
                <Hospital size={15} color="#f07167" /> <b>{hosp.name}</b>
                <ArrowRight size={12} />
                <span className={`pill ${req?.status === 'ACCEPTED' ? 'mint' : req?.status === 'DECLINED' ? 'coral' : 'gold'}`}>
                  {req?.status === 'ACCEPTED' ? 'Expecting you' : req?.status === 'DECLINED' ? 'Declined — new hospital coming' : 'Waiting for reply'}
                </span>
              </div>
            )}
          </div>
        )}

        <div className="card">
          <div className="row-between">
            <div>
              <b>{sharing ? <><RadioTower size={15} color="#2bb89a" /> Sharing live location</> : <><Radio size={15} /> Share my live location</>}</b>
              <div className="note" style={{ marginTop: 2 }}>
                {sharing && fix ? `Device GPS · accurate to ${Math.round(fix.accuracy)} m` : 'Use this phone’s GPS instead of the simulator for this ambulance.'}
              </div>
            </div>
            <label className="switch"><input type="checkbox" checked={sharing} onChange={(e) => setSharing(e.target.checked)} /><span /></label>
          </div>
          {gpsError && <div className="loc-err">{gpsError}</div>}
        </div>

        {a.status !== 'OFFLINE' && a.status !== 'AVAILABLE' && (
          <button className="btn block" onClick={breakdown}><Wrench size={15} /> Report vehicle breakdown</button>
        )}
        {a.status === 'AVAILABLE' && <div className="note" style={{ textAlign: 'center' }}><HomeIc size={12} /> {a.crew}</div>}
      </div>
    </div>
  )
}
