import { useEffect, useState } from 'react'
import { BellRing, Check, X, Ambulance, Users, Clock, ShieldCheck, Bot, RefreshCw } from 'lucide-react'
import Ring from '../components/Ring'
import { post, pct, PROFILE_LABEL, PROFILE_TONE, STATE_TEXT } from '../lib'

const KEY = 'gl-hospital'
const CAP_TEXT = { TRAUMA: 'Trauma', CT: 'CT scan', NEURO: 'Neurosurgery', CARDIAC: 'Cardiac', BURNS: 'Burns', ORTHO: 'Orthopaedics', PAEDS: 'Children', ICU: 'ICU bed' }

export default function HospitalPage({ world, toast }) {
  const hs = world?.hospitals || []
  const [hid, setHid] = useState(localStorage.getItem(KEY) || 'H01')
  useEffect(() => { localStorage.setItem(KEY, hid) }, [hid])
  const h = hs.find((x) => x.id === hid)
  if (!h) return <div className="empty">Loading…</div>

  const t = world.clock.t
  const incOf = (r) => world.incidents.find((i) => i.id === r.incidentId)
  const pending = world.requests.filter((r) => r.hospitalId === h.id && r.status === 'PENDING')
  const coming = world.requests.filter((r) => r.hospitalId === h.id && r.status === 'ACCEPTED')
    .filter((r) => { const i = incOf(r); return i && !['HANDOVER', 'CLOSED'].includes(i.state) && i.requestId === r.id })

  const respond = (r, accept) => post(`/hospitals/${h.id}/requests/${r.id}/respond`, { accept })
    .then(() => toast(accept ? `Accepted #${r.incidentId}` : `Declined #${r.incidentId} — control room will find another hospital`))
    .catch((e) => toast(e.message, true))
  const toggle = (c) => post(`/hospitals/${h.id}/declared`, { capability: c, available: !h.declared[c] })
  const confirmAll = () => post(`/hospitals/${h.id}/declared`, {}).then(() => toast('Thanks — availability confirmed'))

  return (
    <div className="center-page">
      <div className="center-col">
        <div className="hosp-head glass">
          <div style={{ flex: 1, minWidth: 0 }}>
            <select className="inp title-select" value={hid} onChange={(e) => setHid(e.target.value)}>
              {hs.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
            </select>
            <div className="note">{h.locality} · {h.beds} beds · can take {h.capacity} emergency case{h.capacity > 1 ? 's' : ''} at a time</div>
          </div>
          <div className="score">
            <b className="num">{pct(h.pAccept)}</b>
            <span>of requests usually accepted</span>
          </div>
        </div>

        {world.autoRespond && (
          <div className="banner">
            <Bot size={16} /> Replies are being simulated automatically for every hospital.
            <button className="btn sm" onClick={() => post('/sim/autorespond', { enabled: false })}>I’ll answer myself</button>
          </div>
        )}

        <div className="section-t"><BellRing size={13} /> Needs your answer {pending.length > 0 && <span className="count-dot">{pending.length}</span>}</div>
        {pending.length === 0 && <div className="quiet">No requests waiting. New ones appear here instantly.</div>}
        {pending.map((r) => {
          const inc = incOf(r)
          const waiting = Math.round(t - r.sentAt)
          return (
            <div key={r.id} className="request-card">
              <div className="req-top">
                {inc && <Ring inc={inc} t={t} size={60} />}
                <div style={{ flex: 1, minWidth: 0 }}>
                  <h3>#{r.incidentId} {inc && <span className={`pill ${PROFILE_TONE[inc.profile]}`}>{PROFILE_LABEL[inc.profile]}</span>}</h3>
                  {inc && <p>{inc.description}</p>}
                  <div className="req-meta">
                    {inc && <span><Users size={13} /> {inc.victims} patient{inc.victims > 1 ? 's' : ''}</span>}
                    <span><Clock size={13} /> waiting {waiting < 60 ? `${waiting}s` : `${Math.floor(waiting / 60)} min`}</span>
                    {inc?.active && <span><Ambulance size={13} /> {inc.active.ambulanceId}</span>}
                  </div>
                  <div className="caps" style={{ marginTop: 8 }}>
                    {r.capabilities.map((c) => <span key={c} className={`cap ${h.declared[c] ? 'on' : 'off'}`}>{CAP_TEXT[c] || c}</span>)}
                    {r.reconfirmCt && <span className="pill lilac">Please confirm CT is working</span>}
                  </div>
                </div>
              </div>
              <div className="req-actions">
                <button className="btn mint big" onClick={() => respond(r, true)}><Check size={18} /> Accept patient</button>
                <button className="btn big" onClick={() => respond(r, false)}><X size={18} /> Can’t take</button>
              </div>
            </div>
          )
        })}

        <div className="section-t"><Ambulance size={13} /> Patients on the way</div>
        {coming.length === 0 && <div className="quiet">No accepted patients on the way.</div>}
        {coming.map((r) => {
          const inc = incOf(r)
          const amb = world.ambulances.find((a) => a.id === inc.active?.ambulanceId)
          const eta = amb?.routeKind === 'TO_HOSPITAL' && amb.etaS ? Math.max(1, Math.round(amb.etaS / 60)) : null
          return (
            <div key={r.id} className="coming-row">
              <Ambulance size={18} color="#f07167" />
              <div style={{ flex: 1 }}>
                <b>#{inc.id}</b> · {inc.description}
                <div className="note">{STATE_TEXT[inc.state]} · {inc.victims} patient{inc.victims > 1 ? 's' : ''} · needs {inc.capabilities.map((c) => CAP_TEXT[c] || c).join(', ')}</div>
              </div>
              <div className="eta-chip">{eta ? <><b className="num">{eta}</b> min</> : inc.state === 'AT_HOSPITAL' ? 'Arrived' : 'Picking up'}</div>
            </div>
          )
        })}

        <div className="section-t"><ShieldCheck size={13} /> What can you take right now?</div>
        <div className="card">
          <div className="cap-grid">
            {h.capabilities.map((c) => (
              <button key={c} className={`cap-toggle ${h.declared[c] ? 'on' : ''}`} onClick={() => toggle(c)}>
                <span className="tick">{h.declared[c] ? <Check size={14} /> : <X size={14} />}</span>
                {CAP_TEXT[c] || c}
              </button>
            ))}
          </div>
          <div className="row-between" style={{ marginTop: 12 }}>
            <span className="note" style={{ margin: 0 }}>Last updated {h.declaredAgeMin} min ago. Fresh updates help ambulances choose you.</span>
            <button className="btn sm" onClick={confirmAll}><RefreshCw size={13} /> Still correct</button>
          </div>
        </div>
      </div>
    </div>
  )
}
