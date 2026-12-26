import { useEffect, useRef } from 'react'
import { MapContainer, TileLayer, Polyline, useMap, useMapEvents } from 'react-leaflet'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'

export const divIcon = (html) => L.divIcon({ className: '', html, iconSize: [0, 0] })

function Clicks({ onClick }) {
  useMapEvents({ click: (e) => onClick && onClick(e.latlng.lat, e.latlng.lng) })
  return null
}

/**
 * Keep `focus` ([lat, lon]) in view. Jumps there the first time; afterwards only pans when the point
 * nears the edge. (Re-flying on every 0.5 s position update cancelled each animation before it
 * finished, so Leaflet never redrew the route lines and they showed in the wrong place.)
 */
function Focus({ focus, zoom }) {
  const map = useMap()
  const placed = useRef(false)
  const key = focus ? focus.map((v) => v.toFixed(5)).join(',') : ''
  useEffect(() => {
    if (!focus) return
    if (!placed.current) {
      placed.current = true
      map.setView(focus, zoom ?? Math.max(map.getZoom(), 14), { animate: false })
    } else if (!map.getBounds().pad(-0.25).contains(focus)) {
      map.panTo(focus, { animate: true, duration: 0.5 })
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key])
  return null
}

/** Re-measure the map whenever its box changes size (page layout, pane resize, phone rotation). */
export function AutoResize() {
  const map = useMap()
  useEffect(() => {
    const el = map.getContainer()
    const ro = new ResizeObserver(() => map.invalidateSize({ pan: false }))
    ro.observe(el)
    return () => ro.disconnect()
  }, [map])
  return null
}

/** Light, warm-tinted Pune basemap shared by every page. */
export default function BaseMap({ children, onClick, focus, focusZoom, center = [18.545, 73.85], zoom = 12, cursor }) {
  return (
    <MapContainer center={center} zoom={zoom} zoomControl={false} minZoom={10}
      maxBounds={[[18.25, 73.5], [18.85, 74.25]]} style={{ cursor }}>
      <TileLayer
        url="https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}"
        attribution='Tiles &copy; Esri · &copy; OpenStreetMap contributors · hospitals are fictional'
        maxZoom={16} className="base-tiles" />
      <TileLayer
        url="https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Reference/MapServer/tile/{z}/{y}/{x}"
        maxZoom={16} className="label-tiles" />
      <Clicks onClick={onClick} />
      <AutoResize />
      <Focus focus={focus} zoom={focusZoom} />
      {children}
    </MapContainer>
  )
}

/** Dashed "last bit" from the nearest drivable road to the exact pin (lane, compound, or on foot). */
export function LastMile({ inc }) {
  if (!inc?.roadLat || !inc.snapDistanceM || inc.snapDistanceM < 12) return null
  return (
    <Polyline positions={[[inc.roadLat, inc.roadLon], [inc.lat, inc.lon]]}
      pathOptions={{ color: '#d9534a', weight: 4, dashArray: '2 7', lineCap: 'round', opacity: 0.9 }} />
  )
}
