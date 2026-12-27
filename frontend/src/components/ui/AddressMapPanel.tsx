import { useState } from 'react'
import {
  DEFAULT_MAP_COORDS,
  buildOsmEmbedUrl,
  buildOsmExternalUrl,
  detectCurrentAddress,
  forwardGeocodeAddress,
  type DetectedAddress,
  type GeoCoords,
} from '../../lib/location/gpsAddress'
import styles from './ui.module.css'

interface AddressMapPanelProps {
  onResolved: (address: DetectedAddress) => void
  addressQuery?: string
  gpsLabel?: string
  height?: number
}

export function AddressMapPanel({
  onResolved,
  addressQuery = '',
  gpsLabel = 'Lấy vị trí bằng GPS',
  height = 220,
}: AddressMapPanelProps) {
  const [coords, setCoords] = useState<GeoCoords>(DEFAULT_MAP_COORDS)
  const [sourceType, setSourceType] = useState<'default' | 'gps' | 'search'>('default')
  const [busyMode, setBusyMode] = useState<'gps' | 'search' | null>(null)
  const [feedback, setFeedback] = useState<{ type: 'success' | 'error'; text: string } | null>(null)

  const handleDetectGps = async () => {
    if (busyMode) return
    setBusyMode('gps')
    setFeedback(null)
    try {
      const detected = await detectCurrentAddress()
      if (detected.lat != null && detected.lon != null) {
        setCoords({ lat: detected.lat, lon: detected.lon })
        setSourceType('gps')
      }
      onResolved(detected)
      const summary = [detected.fullStreet, detected.city].filter(Boolean).join(', ')
      setFeedback({
        type: 'success',
        text: summary ? `Đã điền từ GPS: ${summary}` : 'Đã ghim vị trí hiện tại từ GPS.',
      })
    } catch (err: unknown) {
      setFeedback({
        type: 'error',
        text: (err as Error)?.message || 'Không thể lấy địa chỉ từ GPS.',
      })
    } finally {
      setBusyMode(null)
    }
  }

  const handleLocateTypedAddress = async () => {
    if (busyMode) return
    const query = addressQuery.trim()
    if (!query) {
      setFeedback({
        type: 'error',
        text: 'Vui lòng nhập địa chỉ trước khi tìm trên bản đồ.',
      })
      return
    }
    setBusyMode('search')
    setFeedback(null)
    try {
      const found = await forwardGeocodeAddress(query)
      if (!found) {
        setFeedback({
          type: 'error',
          text: 'Chưa định vị được địa chỉ này trên bản đồ. Bạn có thể bấm lấy vị trí GPS hoặc nhập rõ tên đường/quận.',
        })
        return
      }
      setCoords(found)
      setSourceType('search')
      setFeedback({
        type: 'success',
        text: 'Đã cập nhật ghim bản đồ theo địa chỉ đã nhập.',
      })
    } catch {
      setFeedback({
        type: 'error',
        text: 'Không thể kết nối dịch vụ bản đồ lúc này.',
      })
    } finally {
      setBusyMode(null)
    }
  }

  const embedUrl = buildOsmEmbedUrl(coords.lat, coords.lon)
  const externalUrl = buildOsmExternalUrl(coords.lat, coords.lon)

  return (
    <div className={styles.mapPanel}>
      <div className={styles.mapActionsRow}>
        <button
          type="button"
          className={styles.gpsBtn}
          onClick={() => void handleDetectGps()}
          disabled={busyMode !== null}
        >
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M12 22s-7-6.2-7-12a7 7 0 1 1 14 0c0 5.8-7 12-7 12z" />
            <circle cx="12" cy="10" r="2.5" />
          </svg>
          <span>{busyMode === 'gps' ? 'Đang định vị GPS...' : gpsLabel}</span>
        </button>

        <button
          type="button"
          className={styles.mapLocateBtn}
          onClick={() => void handleLocateTypedAddress()}
          disabled={busyMode !== null}
          title="Định vị ghim bản đồ theo địa chỉ đã nhập"
        >
          {busyMode === 'search' ? 'Đang tìm...' : 'Xem từ địa chỉ'}
        </button>
      </div>

      <div className={styles.mapFrameBox} style={{ height: `${height}px` }}>
        <iframe
          title="Bản đồ vị trí địa chỉ"
          src={embedUrl}
          className={styles.mapIframe}
          loading="lazy"
          referrerPolicy="no-referrer-when-downgrade"
        />
      </div>

      <div className={styles.mapMetaRow}>
        <span className={styles.mapCoordText}>
          {sourceType === 'gps'
            ? `Ghim GPS: ${coords.lat.toFixed(5)}, ${coords.lon.toFixed(5)}`
            : sourceType === 'search'
              ? `Vị trí tìm kiếm: ${coords.lat.toFixed(5)}, ${coords.lon.toFixed(5)}`
              : 'Mặc định: TP. Hồ Chí Minh — Bấm GPS để ghim'}
        </span>
        <a
          href={externalUrl}
          target="_blank"
          rel="noopener noreferrer"
          className={styles.mapExternalLink}
        >
          Mở bản đồ ↗
        </a>
      </div>

      {feedback && (
        <span
          className={feedback.type === 'success' ? styles.gpsSuccess : styles.gpsError}
          role={feedback.type === 'error' ? 'alert' : 'status'}
        >
          {feedback.text}
        </span>
      )}
    </div>
  )
}
