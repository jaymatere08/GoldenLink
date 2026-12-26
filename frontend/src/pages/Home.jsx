import { ArrowRight } from 'lucide-react'
import { PAGES } from '../components/Nav'
import { go } from '../lib'

const ABOUT = {
  control: 'See every crash in Pune, pick the best ambulance and hospital, and watch the golden-hour clock.',
  report: 'Saw a crash? Share your location in one tap and tell us what happened.',
  ambulance: 'Crew view: your current job, the route, and one button for each step.',
  hospital: 'Accept or decline incoming patients and keep your available services up to date.',
}
const TONE = { control: 'gold', report: 'coral', ambulance: 'mint', hospital: 'lilac' }

export default function Home({ world }) {
  const open = world?.metrics?.open ?? 0
  return (
    <div className="home">
      <div className="hero">
        <span className="pill gold">Pune · live</span>
        <h2>Emergency care that reaches crash victims in time</h2>
        <p>GoldenLink connects the person who saw the crash, the control room, the ambulance and the hospital — on one live map.</p>
        <div className="hero-stats">
          <div><b className="num">{open}</b><span>open incidents</span></div>
          <div><b className="num">{world?.metrics?.fleetSize ?? 16}</b><span>ambulances</span></div>
          <div><b className="num">{world?.hospitals?.length ?? 22}</b><span>hospitals</span></div>
        </div>
      </div>
      <div className="role-grid">
        {PAGES.map(({ id, label, icon: Icon }) => (
          <button key={id} className={`role-card ${TONE[id]}`} onClick={() => go(id)}>
            <div className="role-ic"><Icon size={26} /></div>
            <h3>{label}</h3>
            <p>{ABOUT[id]}</p>
            <span className="role-go">Open <ArrowRight size={14} /></span>
          </button>
        ))}
      </div>
      <p className="home-note">Prototype: roads are real OpenStreetMap data; hospitals, ambulances and their history are simulated.</p>
    </div>
  )
}
