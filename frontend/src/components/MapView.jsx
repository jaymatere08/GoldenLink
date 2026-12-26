import { useEffect, useMemo } from 'react'
import { MapContainer, TileLayer, Marker, Polyline, Circle, CircleMarker, Tooltip, useMap, useMapEvents } from 'react-leaflet'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { Construction, MousePointerClick, X } from 'lucide-react'
import { pct } from '../lib'
import { LastMile, AutoResize } from './BaseMap'

const icon = (html, cls = '') => L.divIcon({ className: cls, html, iconSize: [0, 0] })

function ClickCatcher({ mode, onPick }) {
  useMapEvents({ click: (e) => mode && onPick(e.latlng.lat, e.latlng.lng) })
  return null
}

function FlyTo({ inc }) {
  const map = useMap()
  const id = inc?.id
  useEffect(() => {
    if (inc) map.flyTo([inc.lat, inc.lon], Math.max(map.getZoom(), 13), { duration: 0.8 })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id])
  return null
}

const casing = { color: '#ffffff', weight: 9, opacity: 0.95 }

export default function MapView({ world, meta, selected, onSelect, mode, setMode, onPick }) {
  const t = world?.clock?.t ?? 0
  const incs = world?.incidents || []
  const sel = incs.find((i) => i.id === selected)
  const ambs = world?.ambulances || []
  const hospitals = world?.hospitals || []
  const activeAmb = sel?.active ? ambs.find((a) => a.id === sel.active.ambulanceId) : null
  const targetHosp = sel?.active?.hospitalId || sel?.ranking?.[0]?.hospitalId

  const corridorDots = useMemo(() => {
    if (!meta) return []
    const out = []
    Object.values(meta.corridors).forEach((ms) => ms.forEach((m) => out.push(m)))
    return out
  }, [meta])

  const showCandidates = sel && sel.state !== 'CLOSED' && (!sel.active || ['VERIFIED', 'CLAIMED', 'REPORTED'].includes(sel.state))
  const candidates = showCandidates ? (sel.ranking || []).slice(0, 3) : []

  return (
    <div className="map-wrap">
      <MapContainer center={[18.545, 73.85]} zoom={12} zoomControl={false} preferCanvas={false}
        style={{ cursor: mode ? 'crosshair' : undefined }} minZoom={10} maxBounds={[[18.25, 73.5], [18.85, 74.25]]}>
        <AutoResize />
        <TileLayer
          url="https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}"
          attribution='Tiles &copy; Esri — Esri, HERE, Garmin, &copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> · routing on OSM (ODbL) · hospitals &amp; history synthetic'
          maxZoom={16} className="base-tiles" />
        <TileLayer
          url="https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Reference/MapServer/tile/{z}/{y}/{x}"
          maxZoom={16} className="label-tiles" />
        <ClickCatcher mode={mode} onPick={onPick} />
        <FlyTo inc={sel} />

        {/* chainage markers */}
        {corridorDots.map((m) => (
          <CircleMarker key={m.corridor + m.km} center={[m.lat, m.lon]} radius={m.km % 5 === 0 ? 3.5 : 2}
            pathOptions={{ color: '#d9a443', fillColor: '#fff6e0', fillOpacity: 1, weight: 1.5 }}>
            <Tooltip className="gl-tip" direction="top">{m.corridor} km {m.km}</Tooltip>
          </CircleMarker>
        ))}
        {corridorDots.filter((m) => m.km % 10 === 0).map((m) => (
          <Marker key={'l' + m.corridor + m.km} position={[m.lat, m.lon]} interactive={false}
            icon={icon(`<div class="km-label">${m.corridor} km ${m.km}</div>`)} />
        ))}

        {/* road closures */}
        {(world?.closures || []).map((s, i) => (
          <Polyline key={'c' + i} positions={[[s[0], s[1]], [s[2], s[3]]]} pathOptions={{ color: '#e0453b', weight: 5, dashArray: '4 6', opacity: 0.85 }} />
        ))}

        {/* candidate routes for the selected incident (before dispatch) */}
        {candidates.slice().reverse().map((c, idx) => {
          const rank = c.rank
          const color = rank === 1 ? '#e3a63b' : '#9b8afb'
          return [
            c.geomToScene && <Polyline key={c.id + 's'} positions={c.geomToScene} pathOptions={{ color, weight: rank === 1 ? 5 : 3, opacity: rank === 1 ? 0.95 : 0.6, dashArray: rank === 1 ? null : '6 8' }} />,
            c.geomToHospital && <Polyline key={c.id + 'h'} positions={c.geomToHospital} pathOptions={{ color: rank === 1 ? '#f07167' : '#c4b8ff', weight: rank === 1 ? 4 : 3, opacity: rank === 1 ? 0.85 : 0.55, dashArray: '2 8' }} />,
          ]
        })}

        {/* contingency previews */}
        {sel?.active && sel.state !== 'HANDOVER' && sel.state !== 'CLOSED' && sel.backupAmbulanceFail?.geomToScene && (
          <Polyline positions={sel.backupAmbulanceFail.geomToScene} pathOptions={{ color: '#2bb89a', weight: 3, dashArray: '5 8', opacity: 0.7 }} />
        )}

        {/* active routes of all ambulances on a job */}
        {ambs.filter((a) => a.route && a.incidentId).map((a) => {
          const isSel = a.incidentId === selected
          const toScene = a.routeKind === 'TO_SCENE'
          return [
            isSel && <Polyline key={a.id + 'k'} positions={a.route} pathOptions={casing} />,
            <Polyline key={a.id + 'r'} positions={a.route}
              pathOptions={{ color: toScene ? '#e3a63b' : '#f07167', weight: isSel ? 6 : 4, opacity: isSel ? 1 : 0.55 }} />,
          ]
        })}
        {sel?.active && sel.state === 'DISPATCHED' && sel.active.geomToHospital && (
          <Polyline positions={sel.active.geomToHospital} pathOptions={{ color: '#f07167', weight: 4, opacity: 0.7, dashArray: '2 9' }} />
        )}

        {/* hospitals */}
        {hospitals.map((h) => (
          <Marker key={h.id} position={[h.lat, h.lon]}
            icon={icon(`<div class="hosp-marker ${h.level} ${h.id === targetHosp ? 'target' : ''}">+</div>`)}>
            <Tooltip className="gl-tip" direction="top" offset={[0, -14]}>
              <b>{h.name}</b><br />
              <span style={{ color: '#9a8e83' }}>{h.capabilities.join(' · ')}</span><br />
              Usually accepts <b>{pct(h.pAccept)}</b>
            </Tooltip>
          </Marker>
        ))}

        {/* incidents */}
        {incs.filter((i) => i.state !== 'CLOSED' || i.id === selected).map((i) => [
          <Circle key={i.id + 'acc'} center={[i.lat, i.lon]} radius={i.accuracyM}
            pathOptions={{ color: '#f07167', weight: 1, fillColor: '#f07167', fillOpacity: 0.08, dashArray: '3 4' }} />,
            <LastMile key={i.id + 'lm'} inc={i} />,
          <Marker key={i.id} position={[i.lat, i.lon]} zIndexOffset={1000}
            eventHandlers={{ click: () => onSelect(i.id) }}
            icon={icon(`<div class="inc-marker ${i.id === selected ? 'sel' : ''} ${i.state === 'HANDOVER' || i.state === 'CLOSED' ? 'done' : ''}"><div class="pulse"></div><div class="core"></div></div><div class="inc-label">#${i.id}</div>`)} />,
        ])}

        {/* ambulances */}
        {ambs.map((a) => (
          <Marker key={a.id} position={[a.lat, a.lon]} zIndexOffset={a.incidentId ? 2000 : 500}
            icon={icon(`<div class="amb-marker ${a.status} ${!a.telemetryOk ? 'silent' : ''}"><span class="dot">✚</span>${a.id}</div>`)}>
            <Tooltip className="gl-tip" direction="top" offset={[10, -10]}>
              <b>{a.id}</b> · {a.base}{a.gpsMode ? ' · live GPS' : ''}<br />
              {a.status}{a.incidentId ? ` → #${a.incidentId}` : ''}{a.etaS ? ` · ETA ${Math.round(a.etaS / 60)} min` : ''}
              {!a.telemetryOk && <><br /><b style={{ color: '#d9534a' }}>Telemetry silent {a.telemetryAgeS}s</b></>}
            </Tooltip>
          </Marker>
        ))}
        {activeAmb && <CircleMarker center={[activeAmb.lat, activeAmb.lon]} radius={16} pathOptions={{ color: '#e3a63b', weight: 2, fillOpacity: 0.05 }} />}
      </MapContainer>

      {mode && (
        <div className="map-overlay map-hint glass">
          {mode === 'pick' ? <MousePointerClick size={16} /> : <Construction size={16} />}
          {mode === 'pick' ? 'Click where the crash is' : 'Click a road to close it'}
          <button className="btn sm ghost" onClick={() => setMode(null)}><X size={13} /></button>
        </div>
      )}
      <div className="map-overlay map-tools">
        <button className={`btn sm ${mode === 'closure' ? 'coral' : ''}`} onClick={() => setMode(mode === 'closure' ? null : 'closure')}><Construction size={14} /> Road closure</button>
        {(world?.closures || []).length > 0 && <button className="btn sm" onClick={() => fetch('/api/roads/open-all', { method: 'POST' })}>Reopen roads</button>}
      </div>
      <div className="map-overlay legend glass">
        <span><i style={{ background: '#2bb89a' }} />Free ambulance</span>
        <span><i style={{ background: '#e3a63b' }} />Going to crash</span>
        <span><i style={{ background: '#f07167' }} />Going to hospital</span>
        <span><i style={{ background: '#fff', border: '2px solid #f07167' }} />Hospital</span>
      </div>
    </div>
  )
}
