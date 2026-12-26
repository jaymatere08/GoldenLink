import { useEffect, useRef, useState } from 'react'
import { Client } from '@stomp/stompjs'

/** Backend address. Empty = same host (local dev through the Vite proxy).
 *  On Vercel set VITE_API_BASE, e.g. https://your-space.hf.space */
export const API_BASE = (import.meta.env.VITE_API_BASE || '').replace(/\/+$/, '')
const WS_URL = API_BASE
  ? API_BASE.replace(/^http/, 'ws') + '/ws'
  : `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`

export async function post(path, body = {}) {
  const r = await fetch(API_BASE + '/api' + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  const d = await r.json().catch(() => ({}))
  if (!r.ok) throw new Error(d.reason || r.statusText)
  return d
}

export async function get(path) {
  const r = await fetch(API_BASE + '/api' + path)
  return r.json()
}

/** Live world snapshot over STOMP (/topic/world), with HTTP polling fallback. */
export function useWorld() {
  const [world, setWorld] = useState(null)
  const [live, setLive] = useState(false)
  const lastMsg = useRef(0)

  useEffect(() => {
    const client = new Client({
      brokerURL: WS_URL,
      reconnectDelay: 2000,
      onConnect: () => {
        setLive(true)
        client.subscribe('/topic/world', (m) => {
          lastMsg.current = Date.now()
          setWorld(JSON.parse(m.body))
        })
      },
      onWebSocketClose: () => setLive(false),
    })
    client.activate()
    get('/world').then(setWorld).catch(() => {})
    const poll = setInterval(() => {
      if (Date.now() - lastMsg.current > 2500) get('/world').then(setWorld).catch(() => {})
    }, 1500)
    return () => { clearInterval(poll); client.deactivate() }
  }, [])
  return { world, live, refresh: () => get('/world').then(setWorld) }
}

export const PROFILE_TARGET = { PLATINUM_10: 600, GOLDEN_60: 3600, STANDARD: 2400 }
export const PROFILE_LABEL = { PLATINUM_10: 'Platinum', GOLDEN_60: 'Golden Hour', STANDARD: 'Standard' }
export const PROFILE_TONE = { PLATINUM_10: 'coral', GOLDEN_60: 'gold', STANDARD: 'mint' }

export const STATE_TONE = {
  REPORTED: 'peach', CLAIMED: 'peach', VERIFIED: 'lilac', DISPATCHED: 'gold', ON_SCENE: 'peach',
  TRANSPORTING: 'coral', AT_HOSPITAL: 'coral', HANDOVER: 'mint', CLOSED: 'gray',
}

export const mmss = (s) => {
  const v = Math.round(Math.abs(s))
  return `${String(Math.floor(v / 60)).padStart(2, '0')}:${String(v % 60).padStart(2, '0')}`
}
export const mins = (s) => `${(s / 60).toFixed(1)}`
export const pct = (p) => `${Math.round(p * 100)}%`
export const relTone = (r) => (r >= 0.6 ? '' : r >= 0.35 ? 'mid' : 'low')

/** Countdown state for an incident at sim time t (frozen at handover). */
export function countdown(inc, t) {
  const target = PROFILE_TARGET[inc.profile]
  const end = inc.handoverAt >= 0 ? inc.handoverAt : t
  const elapsed = end - inc.createdAt
  const remaining = target - elapsed
  const f = remaining / target
  const zone = f <= 0.1 ? 'FLASH' : f < 0.3 ? 'RED' : f <= 0.6 ? 'AMBER' : 'GREEN'
  return { target, elapsed, remaining, f, zone, frozen: inc.handoverAt >= 0 }
}

export const ZONE_COLOR = { GREEN: '#2bb89a', AMBER: '#e3a63b', RED: '#f07167', FLASH: '#e0453b' }

/* ------------------------------------------------------------------ routing */
export function useRoute() {
  const read = () => (location.hash.replace(/^#\/?/, '').split('?')[0] || 'home')
  const [route, setRoute] = useState(read())
  useEffect(() => {
    const on = () => setRoute(read())
    window.addEventListener('hashchange', on)
    return () => window.removeEventListener('hashchange', on)
  }, [])
  return route
}
export const go = (r) => { location.hash = '/' + r }

/* ------------------------------------------------------------------ device location */
export const PUNE_BBOX = [18.40, 73.70, 18.72, 74.05]
export const inPune = (lat, lon) => lat >= PUNE_BBOX[0] && lat <= PUNE_BBOX[2] && lon >= PUNE_BBOX[1] && lon <= PUNE_BBOX[3]

const GEO_ERRORS = {
  1: 'Location permission was denied. Allow location for this site in your browser settings, or pick the spot on the map.',
  2: 'Your device could not find its location. Try again outdoors, or pick the spot on the map.',
  3: 'Finding your location took too long. Try again, or pick the spot on the map.',
}

/** One-shot high-accuracy fix from the device (browser Geolocation API). */
export function getDeviceLocation() {
  return new Promise((resolve, reject) => {
    if (!('geolocation' in navigator)) return reject(new Error('This browser cannot share location. Pick the spot on the map instead.'))
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ lat: p.coords.latitude, lon: p.coords.longitude, accuracy: p.coords.accuracy }),
      (e) => reject(new Error(GEO_ERRORS[e.code] || e.message)),
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 10000 },
    )
  })
}

/** Continuous device location; returns a stop() function. */
export function watchDeviceLocation(onFix, onError) {
  if (!('geolocation' in navigator)) { onError(new Error('This browser cannot share location.')); return () => {} }
  const id = navigator.geolocation.watchPosition(
    (p) => onFix({ lat: p.coords.latitude, lon: p.coords.longitude, accuracy: p.coords.accuracy }),
    (e) => onError(new Error(GEO_ERRORS[e.code] || e.message)),
    { enableHighAccuracy: true, timeout: 20000, maximumAge: 5000 },
  )
  return () => navigator.geolocation.clearWatch(id)
}

/** Minutes from now until a plan's arrival (plan times are seconds since the crash). */
export const minsFromNow = (inc, tSinceCrash, now) => Math.max(0, Math.round((tSinceCrash - (now - inc.createdAt)) / 60))

export const STATE_TEXT = {
  REPORTED: 'New report', CLAIMED: 'Being reviewed', VERIFIED: 'Reviewed', DISPATCHED: 'Ambulance on the way',
  ON_SCENE: 'Crew on scene', TRANSPORTING: 'Going to hospital', AT_HOSPITAL: 'At hospital', HANDOVER: 'Handed over', CLOSED: 'Closed',
}
