import { useState } from 'react'
import { Ambulance, ArrowRight, Check, ChevronDown, ChevronUp, Hospital, MapPin, RefreshCw, Shuffle, Siren, WifiOff, Wifi, XCircle, Zap, ShieldAlert, Ban } from 'lucide-react'
import { BarChart, Bar, XAxis, YAxis, ResponsiveContainer, Tooltip as RTooltip, Cell } from 'recharts'
import Ring from './Ring'
import { post, pct, relTone, mmss, countdown, minsFromNow, PROFILE_LABEL, PROFILE_TONE, STATE_TONE, STATE_TEXT } from '../lib'

const CAPS = ['TRAUMA', 'CT', 'NEURO', 'CARDIAC', 'BURNS', 'ORTHO', 'PAEDS', 'ICU']
const PROFILES = [
  { id: 'PLATINUM_10', name: 'Platinum', why: 'Not breathing / heavy bleeding' },
  { id: 'GOLDEN_60', name: 'Golden Hour', why: 'Major trauma, head injury' },
  { id: 'STANDARD', name: 'Standard', why: 'Everything else' },
]

export default function IncidentPanel({ world, selected, toast }) {
  const inc = (world?.incidents || []).find((i) => i.id === selected)
  const [tab, setTab] = useState('plan')
  const [warn, setWarn] = useState(null)
  if (!inc) return <EmptyPanel />
  const t = world.clock.t
  const sugg = world.suggestions?.[inc.id]
  const req = (world.requests || []).find((r) => r.id === inc.requestId)

  const act = (p, ok) => p.then((d) => { if (ok) toast(ok); return d }).catch((e) => toast(e.message, true))
  const confirm = (plan, force = false) => act(post(`/incidents/${inc.id}/confirm`, { planId: plan.id, force })).then((d) => {
    if (!d) return
    if (d.ok) { setWarn(null); toast(`${inc.active ? 'Switched to' : 'Sent'} ${plan.ambulanceId} → ${plan.hospitalName}`) }
    else setWarn({ plan, ...d })
  })

  return (
    <div className="glass panel" style={{ height: '100%' }}>
      <div className="detail-h">
        <Ring inc={inc} t={t} size={88} stroke={8} />
        <div style={{ minWidth: 0 }}>
          <h2>#{inc.id} <span className={`pill ${STATE_TONE[inc.state]}`}>{STATE_TEXT[inc.state]}</span></h2>
          <div className="desc">{inc.description} · {inc.victims} hurt</div>
          <div className="row">
            <span className={`pill ${PROFILE_TONE[inc.profile]}`}>{PROFILE_LABEL[inc.profile]}</span>
            {inc.urgency > 1.05 && <span className="ubadge" title="As time runs out, GoldenLink reacts faster to delays">Urgency ×{inc.urgency.toFixed(1)}</span>}
            <span className="loc-mini"><MapPin size={12} /> {inc.chainageLabel || 'Map pin'}</span>
          </div>
        </div>
      </div>

      {sugg && ['REPORTED', 'CLAIMED', 'VERIFIED'].includes(inc.state) && <SwapCard sugg={sugg} inc={inc} toast={toast} />}
      {warn && <ConfirmWarning warn={warn} inc={inc} onForce={() => confirm(warn.plan, true)} onClose={() => setWarn(null)} toast={toast} />}

      <div className="tabs">
        {[['plan', 'Plan'], ['cont', 'Backups'], ['ready', 'Hospitals'], ['tl', 'Log']].map(([k, l]) => (
          <button key={k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>{l}</button>
        ))}
      </div>
      <div className="tab-body">
        {tab === 'plan' && <PlanTab inc={inc} world={world} req={req} confirm={confirm} act={act} />}
        {tab === 'cont' && <ContingencyTab inc={inc} t={t} confirm={confirm} />}
        {tab === 'ready' && <ReadinessTab inc={inc} world={world} />}
        {tab === 'tl' && <TimelineTab inc={inc} />}
      </div>
    </div>
  )
}

function EmptyPanel() {
  return (
    <div className="glass panel" style={{ height: '100%' }}>
      <div className="empty">
        <div>
          <div className="art" style={{ margin: '0 auto 14px' }}><Siren size={44} color="#f07167" /></div>
          <h3>Select an incident</h3>
          <div style={{ maxWidth: 260 }}>Pick a crash on the left or on the map to see the best ambulance and hospital.</div>
        </div>
      </div>
    </div>
  )
}

/* ------------------------------------------------------------------ operator review */
function ReviewCard({ inc, act }) {
  const [profile, setProfile] = useState(inc.profile)
  const [caps, setCaps] = useState(inc.capabilities)
  const toggle = (c) => setCaps(caps.includes(c) ? caps.filter((x) => x !== c) : [...caps, c])
  return (
    <div className="card review">
      <div className="section-t" style={{ marginTop: 0 }}>How urgent is it?</div>
      <div className="profile-opt">
        {PROFILES.map((p) => (
          <button key={p.id} className={`${profile === p.id ? 'on' : ''} ${p.id}`} onClick={() => setProfile(p.id)}>
            <b>{p.name}</b><small>{p.why}</small>
          </button>
        ))}
      </div>
      <div className="section-t">Care needed</div>
      <div className="choice">
        {CAPS.map((c) => <button key={c} className={caps.includes(c) ? 'on' : ''} onClick={() => toggle(c)}>{c}</button>)}
      </div>
      <button className="btn gold block" style={{ marginTop: 12 }}
        onClick={() => act(post(`/incidents/${inc.id}/verify`, { operator: inc.operator || 'Operator 1', profile, capabilities: caps }), 'Plans updated')}>
        <Check size={14} /> {inc.state === 'VERIFIED' ? 'Update plans' : 'Confirm details & plan'}
      </button>
    </div>
  )
}

/* ------------------------------------------------------------------ plan tab */
const STEPS = [['DISPATCHED', 'Sent'], ['ON_SCENE', 'On scene'], ['TRANSPORTING', 'To hospital'], ['AT_HOSPITAL', 'Arrived'], ['HANDOVER', 'Handed over']]
const ORDER = ['REPORTED', 'CLAIMED', 'VERIFIED', 'DISPATCHED', 'ON_SCENE', 'TRANSPORTING', 'AT_HOSPITAL', 'HANDOVER', 'CLOSED']
const REQ_TEXT = { PENDING: 'Waiting for reply', ACCEPTED: 'Accepted', DECLINED: 'Declined', CANCELLED: 'Cancelled', NO_RESPONSE: 'No reply' }

function PlanTab({ inc, world, req, confirm, act }) {
  const before = ['REPORTED', 'CLAIMED', 'VERIFIED'].includes(inc.state)
  const amb = inc.active && world.ambulances.find((a) => a.id === inc.active.ambulanceId)
  const stage = ORDER.indexOf(inc.state)
  const t = world.clock.t
  const finished = ['HANDOVER', 'CLOSED'].includes(inc.state)
  return (
    <>
      {before && <ReviewCard key={inc.id + inc.state + inc.profile} inc={inc} act={act} />}

      {inc.active && (
        <div className={`card ${inc.disrupted ? 'disrupted' : ''}`}>
          <div className="steps">
            {STEPS.map(([s, l], i) => {
              const idx = ORDER.indexOf(s)
              const cls = stage > idx || inc.state === 'CLOSED' ? 'done' : stage === idx ? 'now' : ''
              return <div key={s} className={`step ${cls}`}><div className="d">{cls === 'done' ? <Check size={12} /> : i + 1}</div>{l}</div>
            })}
          </div>
          <div className="mission-line">
            <Ambulance size={18} color="#e3a63b" /><b>{inc.active.ambulanceId}</b>
            <ArrowRight size={14} color="#9a8e83" /><Hospital size={16} color="#f07167" /><b style={{ flex: 1 }}>{inc.active.hospitalName}</b>
          </div>
          <div className="kv">
            <span>Hospital</span>
            <b>{req ? <span className={`pill ${req.status === 'ACCEPTED' ? 'mint' : req.status === 'DECLINED' ? 'coral' : 'gold'}`}>{REQ_TEXT[req.status]}</span> : '—'}</b>
            {!finished && <><span>Expected handover</span><b>in ~{minsFromNow(inc, inc.projectedHandover, t)} min</b></>}
            {!finished && <><span>Chance of success</span><b>{pct(inc.currentReliability)}</b></>}
            {amb && !finished && <><span>Ambulance</span><b>{amb.etaS ? `${Math.max(1, Math.round(amb.etaS / 60))} min to ${amb.routeKind === 'TO_SCENE' ? 'crash' : 'hospital'}` : STATE_TEXT[inc.state]} {amb.telemetryOk ? <Wifi size={12} color="#2bb89a" /> : <WifiOff size={12} color="#d9534a" />}</b></>}
            {inc.goldenMet != null && <><span>Target</span><b style={{ color: inc.goldenMet ? 'var(--mint-deep)' : 'var(--coral-deep)' }}>{inc.goldenMet ? 'Met' : 'Missed'}</b></>}
          </div>
          {inc.disrupted && (
            <div className="conf bad"><XCircle size={14} /> <b>{inc.disruptionReason}.</b></div>
          )}
          {amb && !finished && inc.state !== 'AT_HOSPITAL' && (
            <div style={{ display: 'flex', gap: 6, marginTop: 10, flexWrap: 'wrap' }}>
              {amb.telemetryOk && amb.incidentId === inc.id && !amb.gpsMode && <button className="btn sm ghost" onClick={() => act(post(`/ambulances/${amb.id}/fail`), `${amb.id} went silent (test)`)}><WifiOff size={13} /> Test: ambulance goes silent</button>}
              {!amb.telemetryOk && amb.incidentId === inc.id && <button className="btn sm coral" onClick={() => act(post(`/ambulances/${amb.id}/unavailable`), `${amb.id} marked unavailable`)}><Ban size={13} /> Mark {amb.id} unavailable</button>}
            </div>
          )}
        </div>
      )}

      {inc.disrupted && <DisruptionFix inc={inc} confirm={confirm} t={t} />}

      {!finished && (
        <>
          <div className="section-t" style={{ justifyContent: 'space-between' }}>
            <span>{inc.active ? 'Other options' : 'Best options'}</span>
            <button className="btn sm ghost" onClick={() => act(post(`/incidents/${inc.id}/replan`), 'Plans refreshed')}><RefreshCw size={12} /> Refresh</button>
          </div>
          {(inc.ranking || []).slice(0, inc.active ? 3 : 4).map((p) => (
            <PlanRow key={p.id} p={p} inc={inc} t={t}
              isActive={inc.active && p.ambulanceId === inc.active.ambulanceId && p.hospitalId === inc.active.hospitalId} confirm={confirm} />
          ))}
        </>
      )}
      {inc.state === 'HANDOVER' && (
        <button className="btn mint block" style={{ marginTop: 8 }} onClick={() => act(post(`/incidents/${inc.id}/close`), 'Incident closed')}><Check size={14} /> Close incident</button>
      )}
    </>
  )
}

function DisruptionFix({ inc, confirm, t }) {
  const c = inc.disruptionReason?.includes('declined') ? inc.backupHospitalDecline : inc.backupAmbulanceFail
  const fallback = c || inc.ranking?.[0]
  if (!fallback) return null
  return (
    <div className="card fix">
      <div className="section-t" style={{ marginTop: 0, color: 'var(--mint-deep)' }}><Shuffle size={12} /> Ready backup</div>
      <div className="mission-line">
        <b>{fallback.ambulanceId}</b><ArrowRight size={13} /><b style={{ flex: 1 }}>{fallback.hospitalName}</b>
        <span className="num">~{minsFromNow(inc, fallback.etaP50, t)} min</span>
      </div>
      <button className="btn mint block" style={{ marginTop: 10 }} onClick={() => confirm(fallback)}><Shuffle size={14} /> Switch now</button>
    </div>
  )
}

function PlanRow({ p, inc, t, isActive, confirm }) {
  const [open, setOpen] = useState(false)
  const faster = p.flags?.includes('FASTER_OPTION')
  return (
    <div className={`plan ${p.rank === 1 && !inc.active ? 'top' : ''} ${faster ? 'faster' : ''}`}>
      <div className="ph">
        <div className="rank">{p.rank}</div>
        <div className="who">
          <b>{p.ambulanceId}</b> <ArrowRight size={11} /> <b>{p.hospitalName}</b>
          <small>Ambulance reaches crash in {Math.round(p.legToSceneS / 60)} min · hospital {Math.round(p.legToHospitalS / 60)} min drive</small>
        </div>
        {isActive ? <span className="pill mint">CURRENT</span> : (
          <button className={`btn sm ${p.rank === 1 && !inc.active ? 'gold' : ''}`} onClick={() => confirm(p)}>{inc.active ? 'Switch' : 'Send'}</button>
        )}
      </div>
      <div className="stats3">
        <div className="stat"><small>Chance of success</small><b>{pct(p.reliability)}</b><div className={`bar ${relTone(p.reliability)}`}><i style={{ width: pct(p.reliability) }} /></div></div>
        <div className="stat"><small>Handover in</small><b>~{minsFromNow(inc, p.etaP50, t)}<em> min</em></b></div>
        <div className="stat"><small>Worst case</small><b>{minsFromNow(inc, p.etaP90, t)}<em> min</em></b></div>
      </div>
      {faster && <div className="badges"><span className="pill solid-gold"><Zap size={10} /> FASTER OPTION</span></div>}
      {p.conflicts?.map((c) => <div key={c} className="conf"><ShieldAlert size={13} /> {c}</div>)}
      <button className="link-btn" onClick={() => setOpen(!open)}>
        {open ? <ChevronUp size={12} /> : <ChevronDown size={12} />} Why this plan?
      </button>
      {open && (
        <ul className="why-list">
          <li>Hospital accepts about <b>{pct(p.pAccept)}</b> of similar requests at this time of day.</li>
          <li>Its listed services are <b>{p.pCap >= 0.8 ? 'recently confirmed' : p.pCap >= 0.5 ? 'a little out of date' : 'uncertain'}</b> (updated {p.evidence.declaredAgeMin} min ago).</li>
          <li>Hospital usually replies in about <b>{Math.max(1, Math.round(p.evidence.medianResponseS / 60))} min</b>.</li>
          <li>Ambulance is available <b>{pct(p.ambReliability)}</b> of the time on similar jobs.</li>
          {p.evidence.hospitalLoad > 0 && <li>Hospital is already handling <b>{p.evidence.hospitalLoad}</b> other case(s).</li>}
          <li className="dim">Based on {p.evidence.samples} simulated runs of traffic and hospital replies.</li>
        </ul>
      )}
    </div>
  )
}

/* ------------------------------------------------------------------ backups */
function ContingencyTab({ inc, t, confirm }) {
  const rows = [
    ['If the ambulance breaks down', inc.backupAmbulanceFail, 'mint'],
    ['If the hospital says no', inc.backupHospitalDecline, 'lilac'],
  ]
  return (
    <>
      <div className="note" style={{ marginTop: 0, marginBottom: 10 }}>GoldenLink keeps a backup ready for each thing that can go wrong, so switching takes one click.</div>
      {rows.map(([title, p, tone]) => (
        <div key={title} className="card">
          <div className="section-t" style={{ marginTop: 0 }}><span className={`pill ${tone}`}>{title}</span></div>
          {p ? (
            <>
              <div className="mission-line">
                <Ambulance size={16} color="#e3a63b" /><b>{p.ambulanceId}</b><ArrowRight size={13} /><Hospital size={15} color="#f07167" /><b style={{ flex: 1 }}>{p.hospitalName}</b>
              </div>
              <div className="note">Chance of success {pct(p.reliability)} · handover in ~{minsFromNow(inc, p.etaP50, t)} min</div>
              {inc.active && !['HANDOVER', 'CLOSED'].includes(inc.state) && (
                <button className="btn sm mint" style={{ marginTop: 8 }} onClick={() => confirm(p)}><Shuffle size={12} /> Switch to this</button>
              )}
            </>
          ) : <div className="note">No backup available right now.</div>}
        </div>
      ))}
    </>
  )
}

/* ------------------------------------------------------------------ hospitals */
function ReadinessTab({ inc, world }) {
  const ids = [...new Set((inc.ranking || []).map((p) => p.hospitalId))]
  const hs = ids.map((id) => world.hospitals.find((h) => h.id === id)).filter(Boolean)
  const [focus, setFocus] = useState(hs[0]?.id)
  const fh = hs.find((h) => h.id === focus) || hs[0]
  const LABEL = { NIGHT: 'Night', DAY: 'Day', EVENING: 'Evening' }
  const data = fh ? ['NIGHT', 'DAY', 'EVENING'].map((b) => ({ band: LABEL[b], key: b, p: Math.round(fh.profile[b].pAccept * 100) })) : []
  return (
    <>
      {fh && (
        <div className="card">
          <div className="section-t" style={{ marginTop: 0 }}>{fh.name} · how often it says yes</div>
          <div className="mini-chart">
            <ResponsiveContainer>
              <BarChart data={data} margin={{ top: 4, right: 4, bottom: 0, left: -24 }}>
                <XAxis dataKey="band" tick={{ fontSize: 11, fill: '#9a8e83' }} axisLine={false} tickLine={false} />
                <YAxis domain={[0, 100]} tick={{ fontSize: 10, fill: '#9a8e83' }} axisLine={false} tickLine={false} unit="%" />
                <RTooltip formatter={(v) => [`${v}%`, 'Accepts']} contentStyle={{ borderRadius: 12, border: '1px solid #efe5d8' }} />
                <Bar dataKey="p" radius={[8, 8, 4, 4]}>
                  {data.map((d) => <Cell key={d.key} fill={d.key === world.clock.band ? '#e3a63b' : '#f3dcb0'} />)}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      )}
      {hs.map((h) => (
        <div key={h.id} className={`hosp ${h.id === fh?.id ? 'sel' : ''}`} onClick={() => setFocus(h.id)}>
          <div className="top"><Hospital size={15} color="#f07167" /><b>{h.name}</b></div>
          <div className="stats3" style={{ marginTop: 8 }}>
            <div className="stat"><small>Usually accepts</small><b>{pct(h.pAccept)}</b></div>
            <div className="stat"><small>Ready now</small><b>{pct(h.pReady)}</b></div>
            <div className="stat"><small>Replies in</small><b>~{Math.max(1, Math.round(h.medianResponseS / 60))}<em> min</em></b></div>
          </div>
          <div className="note">{h.activeCases > 0 ? `${h.activeCases} active case(s) · ` : ''}services updated {h.declaredAgeMin} min ago</div>
        </div>
      ))}
    </>
  )
}

/* ------------------------------------------------------------------ log */
const HIDE = new Set(['URGENCY_REPLAN', 'REPLANNED', 'PLAN_PROVISIONAL', 'LOCATED', 'GOLDEN_HOUR_PROFILE'])
function TimelineTab({ inc }) {
  const kind = (ty) => ty.startsWith('ALERT') || ty.includes('DISRUPT') || ty.includes('DECLIN') || ty.includes('REJECT') ? 'ALERT'
    : ty.startsWith('GOLDEN') ? 'GOLDEN'
      : ty.includes('CONFLICT') || ty.includes('JOINT') ? 'CONFLICT'
        : ty.includes('HANDOVER') || ty.includes('ACCEPTED') || ty.includes('CLOSED') ? 'OK' : ''
  return (
    <div className="tl">
      {[...inc.timeline].reverse().filter((e) => !HIDE.has(e.type)).map((e, i) => (
        <div key={i} className={`tl-item ${kind(e.type)}`}>
          <span className="t">+{mmss(e.t - inc.createdAt)}</span>
          <p><b>{e.actor}</b> · {e.message}</p>
        </div>
      ))}
    </div>
  )
}

/* ------------------------------------------------------------------ deconfliction */
function SwapCard({ sugg, inc, toast }) {
  const mine = sugg.suggested.find((r) => r.incidentId === inc.id)
  if (!mine) return null
  const accept = () => post(`/incidents/${inc.id}/accept-suggestion`).then((d) => toast(d.ok ? `Sent ${mine.ambulanceId} → ${mine.hospitalName}` : d.reason, !d.ok)).catch((e) => toast(e.message, true))
  return (
    <div className="swap">
      <h4><ShieldAlert size={15} /> {sugg.resourceId} is wanted by {sugg.incidentIds.length} crashes</h4>
      <div className="why">Suggested split so every crash gets help:</div>
      <table>
        <tbody>
          {sugg.suggested.map((r) => (
            <tr key={r.incidentId} className={r.incidentId === inc.id ? 'me' : ''}>
              <td>#{r.incidentId.slice(3)}</td>
              <td><span className={`pill ${PROFILE_TONE[r.profile]}`} style={{ fontSize: 9 }}>{PROFILE_LABEL[r.profile]}</span></td>
              <td className="ok">{r.ambulanceId} → {r.hospitalName.split(' ').slice(0, 2).join(' ')}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="acts">
        <button className="btn sm gold" onClick={accept}><Check size={13} /> Send {mine.ambulanceId} for #{inc.id.slice(3)}</button>
        <span className="note" style={{ margin: 0, alignSelf: 'center' }}>or pick any option below</span>
      </div>
    </div>
  )
}

function ConfirmWarning({ warn, inc, onForce, onClose, toast }) {
  const mine = warn.suggestion?.suggested?.find((r) => r.incidentId === inc.id)
  const useSugg = () => post(`/incidents/${inc.id}/accept-suggestion`).then((d) => { toast(d.ok ? 'Suggested option sent' : d.reason, !d.ok); onClose() })
  return (
    <div className="swap warn">
      <h4><ShieldAlert size={15} /> Wait — {warn.reason || (warn.conflicts || [])[0]?.message}</h4>
      {mine && <div className="why">Better: send <b>{mine.ambulanceId}</b> to <b>{mine.hospitalName}</b>.</div>}
      <div className="acts">
        {mine && <button className="btn sm gold" onClick={useSugg}>Use suggestion</button>}
        {warn.warning && <button className="btn sm" onClick={onForce}>Send anyway</button>}
        <button className="btn sm ghost" onClick={onClose}>Cancel</button>
      </div>
    </div>
  )
}
