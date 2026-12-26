import { LayoutDashboard, PhoneCall, Ambulance, Hospital } from 'lucide-react'
import { go } from '../lib'

export const PAGES = [
  { id: 'control', label: 'Control room', icon: LayoutDashboard },
  { id: 'report', label: 'Report a crash', icon: PhoneCall },
  { id: 'ambulance', label: 'Ambulance', icon: Ambulance },
  { id: 'hospital', label: 'Hospital', icon: Hospital },
]

export default function Nav({ route, world, live }) {
  return (
    <header className="nav">
      <button className="brand" onClick={() => go('home')}>
        <div className="brand-mark"><span /></div>
        <h1>Golden<em>Link</em> <small>Pune</small></h1>
      </button>
      <nav className="nav-tabs">
        {PAGES.map(({ id, label, icon: Icon }) => (
          <button key={id} className={route === id ? 'on' : ''} onClick={() => go(id)}>
            <Icon size={16} /> <span>{label}</span>
          </button>
        ))}
      </nav>
      <div className="nav-clock" title={live ? 'Live connection' : 'Reconnecting…'}>
        <span className={`conn ${live ? '' : 'off'}`} />
        <span className="num">{world?.clock?.label?.slice(0, 5) ?? '--:--'}</span>
      </div>
    </header>
  )
}
