import { Ambulance, ArrowRight, Siren, ShieldAlert, Activity, CheckCircle2 } from 'lucide-react'
import Ring from './Ring'
import { PROFILE_LABEL, PROFILE_TONE, STATE_TONE, STATE_TEXT } from '../lib'

export function IncidentList({ world, selected, onSelect }) {
  const incs = world?.incidents || []
  const open = incs.filter((i) => i.state !== 'CLOSED')
  const closed = incs.filter((i) => i.state === 'CLOSED')
  const t = world?.clock?.t ?? 0
  const alertCount = (id) => (world?.alerts || []).filter((a) => a.incidentId === id && a.status !== 'RESOLVED').length
  const conflictFor = (id) => (world?.conflicts || []).some((c) => c.incidentId === id && c.severity !== 'INFO')

  const card = (inc) => (
    <div key={inc.id} className={`inc-card ${selected === inc.id ? 'sel' : ''}`} onClick={() => onSelect(inc.id)}>
      <Ring inc={inc} t={t} size={58} />
      <div style={{ minWidth: 0 }}>
        <div className="id">#{inc.id}</div>
        <div className="loc">{inc.chainageLabel || 'Map pin'} · {inc.victims} hurt</div>
        <div style={{ display: 'flex', gap: 5, flexWrap: 'wrap', marginBottom: 6 }}>
          <span className={`pill ${PROFILE_TONE[inc.profile]}`}>{PROFILE_LABEL[inc.profile]}</span>
          <span className={`pill ${STATE_TONE[inc.state]}`}>{STATE_TEXT[inc.state]}</span>
          {inc.disrupted && <span className="pill solid-coral">DISRUPTED</span>}
        </div>
        {inc.active ? (
          <div className="assign"><Ambulance size={13} color="#e3a63b" /> <b>{inc.active.ambulanceId}</b> <ArrowRight size={11} /> <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{inc.active.hospitalName}</span></div>
        ) : inc.ranking?.[0] ? (
          <div className="assign" style={{ color: 'var(--coral-deep)', fontWeight: 700 }}>Needs an ambulance</div>
        ) : null}
      </div>
      <div className="flags">
        {conflictFor(inc.id) && <span className="pill lilac" title="Cross-incident resource conflict"><ShieldAlert size={11} /></span>}
        {alertCount(inc.id) > 0 && <span className="pill coral"><Siren size={11} /> {alertCount(inc.id)}</span>}
      </div>
    </div>
  )

  return (
    <div className="glass panel" style={{ flex: 1.3 }}>
      <div className="panel-h">
        <h3><Activity size={15} color="#f07167" /> Incidents <span className="count">{open.length}</span></h3>
      </div>
      <div className="scroll">
        {open.length === 0 && (
          <div className="empty" style={{ height: 'auto', padding: '30px 10px' }}>
            <div className="art" style={{ width: 84, height: 84 }}><CheckCircle2 size={34} color="#2bb89a" /></div>
            <h3>All quiet across Pune</h3>
            <div>Start a scenario or file a new report.</div>
          </div>
        )}
        {open.map(card)}
        {closed.length > 0 && <div className="section-t" style={{ margin: '10px 4px 8px' }}>Closed</div>}
        {closed.slice(0, 6).map(card)}
      </div>
    </div>
  )
}

export function AlertFeed({ world, onSelect }) {
  const alerts = (world?.alerts || []).filter((a) => a.status !== 'RESOLVED')
  const openN = alerts.length
  return (
    <div className="glass panel" style={{ flex: 1 }}>
      <div className="panel-h">
        <h3><Siren size={15} color="#e3a63b" /> Alerts <span className="count">{openN}</span></h3>
      </div>
      <div className="scroll">
        {alerts.length === 0 && <div className="note" style={{ padding: '4px 6px' }}>All good — nothing needs attention.</div>}
        {alerts.map((a) => (
          <div key={a.key + a.openedAt} className={`alert ${a.status === 'RESOLVED' ? 'RESOLVED' : a.severity}`} onClick={() => a.incidentId && onSelect(a.incidentId)} style={{ cursor: 'pointer' }}>
            <div className="bar" />
            <div>
              <h4>{a.title}</h4>
              <p>{a.message}{a.incidentId ? ` · #${a.incidentId}` : ''}</p>
              {a.status !== 'RESOLVED' && a.action && <div className="act">→ {a.action}</div>}
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}
