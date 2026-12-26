import { countdown, mmss, ZONE_COLOR } from '../lib'

/** Golden-Hour countdown ring: green → amber → red → flashing red, +MM:SS once exceeded. */
export default function Ring({ inc, t, size = 56, stroke = 6, showLabel = true }) {
  const c = countdown(inc, t)
  const r = (size - stroke) / 2
  const circ = 2 * Math.PI * r
  const frac = Math.max(0, Math.min(1, c.f))
  const color = c.frozen ? (inc.goldenMet ? ZONE_COLOR.GREEN : ZONE_COLOR.RED) : ZONE_COLOR[c.zone]
  const exceeded = c.remaining < 0
  return (
    <div className={`ring ${!c.frozen ? c.zone : ''}`} style={{ width: size, height: size }}>
      <svg width={size} height={size}>
        <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke="#f3ebe0" strokeWidth={stroke} />
        <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke={color} strokeWidth={stroke}
          strokeLinecap="round" strokeDasharray={circ} strokeDashoffset={circ * (1 - frac)}
          style={{ transition: 'stroke-dashoffset .5s linear, stroke .3s' }} />
      </svg>
      {showLabel && (
        <div className="lbl">
          <b style={{ fontSize: size * 0.24, color: exceeded ? ZONE_COLOR.FLASH : 'var(--ink)' }}>
            {exceeded ? '+' : ''}{mmss(c.remaining)}
          </b>
          <span>{c.frozen ? (inc.goldenMet ? 'MET' : 'MISSED') : exceeded ? 'OVER' : 'LEFT'}</span>
        </div>
      )}
    </div>
  )
}
