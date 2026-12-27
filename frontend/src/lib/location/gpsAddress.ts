export interface DetectedAddress {
  streetAddress: string
  ward: string
  district: string
  city: string
  fullStreet: string
  lat?: number
  lon?: number
  displayName?: string
}

export interface GeoCoords {
  lat: number
  lon: number
}

export const DEFAULT_MAP_COORDS: GeoCoords = {
  lat: 10.776889,
  lon: 106.700806,
}

interface NominatimAddressRaw {
  house_number?: string
  road?: string
  pedestrian?: string
  residential?: string
  footway?: string
  quarter?: string
  neighbourhood?: string
  suburb?: string
  village?: string
  hamlet?: string
  town?: string
  city_district?: string
  county?: string
  district?: string
  city?: string
  state?: string
  province?: string
  municipality?: string
  region?: string
}

interface NominatimResponseRaw {
  lat?: string
  lon?: string
  display_name?: string
  address?: NominatimAddressRaw
}

interface BigDataCloudAdminItem {
  name?: string
  adminLevel?: number
  order?: number
}

interface BigDataCloudResponseRaw {
  locality?: string
  city?: string
  principalSubdivision?: string
  localityInfo?: {
    administrative?: BigDataCloudAdminItem[]
  }
}

function firstNonEmpty(candidates: Array<string | undefined | null>, exclude: string[] = []): string {
  const normalizedExclude = new Set(exclude.map(v => v.trim().toLowerCase()).filter(Boolean))
  for (const candidate of candidates) {
    const trimmed = candidate?.trim()
    if (!trimmed) continue
    if (normalizedExclude.has(trimmed.toLowerCase())) continue
    return trimmed
  }
  return ''
}

export function formatCombinedStreet(addr: Pick<DetectedAddress, 'streetAddress' | 'ward' | 'district'>): string {
  return [addr.streetAddress, addr.ward, addr.district].map(s => s.trim()).filter(Boolean).join(', ')
}

export function buildOsmEmbedUrl(lat: number, lon: number, delta = 0.005): string {
  const minLon = (lon - delta).toFixed(6)
  const minLat = (lat - delta).toFixed(6)
  const maxLon = (lon + delta).toFixed(6)
  const maxLat = (lat + delta).toFixed(6)
  const mLat = lat.toFixed(6)
  const mLon = lon.toFixed(6)
  return `https://www.openstreetmap.org/export/embed.html?bbox=${minLon}%2C${minLat}%2C${maxLon}%2C${maxLat}&layer=mapnik&marker=${mLat}%2C${mLon}`
}

export function buildOsmExternalUrl(lat: number, lon: number): string {
  const mLat = lat.toFixed(6)
  const mLon = lon.toFixed(6)
  return `https://www.openstreetmap.org/?mlat=${mLat}&mlon=${mLon}#map=16/${mLat}/${mLon}`
}

export function parseNominatimAddress(data: NominatimResponseRaw, coords?: GeoCoords): DetectedAddress {
  const a = data.address ?? {}
  const city = firstNonEmpty([a.city, a.province, a.state, a.municipality, a.region])
  const district = firstNonEmpty(
    [a.city_district, a.county, a.district, a.town],
    city ? [city] : [],
  )
  const ward = firstNonEmpty(
    [a.suburb, a.quarter, a.village, a.hamlet],
    [city, district].filter(Boolean),
  )

  const roadPart = firstNonEmpty([a.road, a.pedestrian, a.residential, a.footway])
  const houseRoad = [a.house_number?.trim(), roadPart].filter(Boolean).join(' ').trim()
  const fallbackFirstSegment = data.display_name?.split(',')[0]?.trim() || ''
  const streetAddress = firstNonEmpty(
    [houseRoad, a.neighbourhood, fallbackFirstSegment],
    [ward, district, city].filter(Boolean),
  ) || fallbackFirstSegment

  const fullStreet = formatCombinedStreet({ streetAddress, ward, district }) || data.display_name?.trim() || ''
  const parsedLat = coords?.lat ?? (data.lat ? Number(data.lat) : undefined)
  const parsedLon = coords?.lon ?? (data.lon ? Number(data.lon) : undefined)

  return {
    streetAddress,
    ward,
    district,
    city,
    fullStreet,
    lat: Number.isFinite(parsedLat) ? parsedLat : undefined,
    lon: Number.isFinite(parsedLon) ? parsedLon : undefined,
    displayName: data.display_name,
  }
}

export function parseBigDataCloudAddress(data: BigDataCloudResponseRaw, coords?: GeoCoords): DetectedAddress {
  const admins = data.localityInfo?.administrative ?? []
  const city = firstNonEmpty([data.city, data.principalSubdivision])
  const adminDistrict = admins.find(item => item.adminLevel === 6 || item.adminLevel === 5)?.name
  const district = firstNonEmpty([adminDistrict], city ? [city] : [])
  const ward = firstNonEmpty([data.locality], [city, district].filter(Boolean))
  const streetAddress = firstNonEmpty([data.locality, district, city])
  const fullStreet = formatCombinedStreet({ streetAddress: '', ward, district }) || city

  return {
    streetAddress,
    ward,
    district,
    city,
    fullStreet,
    lat: coords?.lat,
    lon: coords?.lon,
  }
}

export function getBrowserPosition(options: PositionOptions = { enableHighAccuracy: true, timeout: 10000, maximumAge: 60000 }): Promise<GeoCoords> {
  return new Promise((resolve, reject) => {
    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      reject(new Error('Trình duyệt của bạn không hỗ trợ định vị GPS.'))
      return
    }
    navigator.geolocation.getCurrentPosition(
      pos => resolve({ lat: pos.coords.latitude, lon: pos.coords.longitude }),
      err => {
        if (err.code === err.PERMISSION_DENIED) {
          reject(new Error('Bạn đã từ chối quyền truy cập vị trí. Vui lòng cho phép quyền vị trí trên trình duyệt để tự động điền địa chỉ.'))
          return
        }
        if (err.code === err.TIMEOUT) {
          reject(new Error('Hết thời gian chờ lấy vị trí GPS. Vui lòng thử lại hoặc nhập địa chỉ thủ công.'))
          return
        }
        reject(new Error('Không thể xác định vị trí hiện tại. Vui lòng kiểm tra GPS hoặc kết nối mạng.'))
      },
      options,
    )
  })
}

export async function reverseGeocodeCoords(lat: number, lon: number): Promise<DetectedAddress> {
  try {
    const nominatimUrl = `https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=${encodeURIComponent(lat)}&lon=${encodeURIComponent(lon)}&accept-language=vi&addressdetails=1`
    const res = await fetch(nominatimUrl, { headers: { Accept: 'application/json' } })
    if (res.ok) {
      const json = (await res.json()) as NominatimResponseRaw
      const parsed = parseNominatimAddress(json, { lat, lon })
      if (parsed.fullStreet || parsed.city) {
        return parsed
      }
    }
  } catch {
    // Chuyen sang nguon du phong ben duoi
  }

  const bdcUrl = `https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=${encodeURIComponent(lat)}&longitude=${encodeURIComponent(lon)}&localityLanguage=vi`
  const fallbackRes = await fetch(bdcUrl, { headers: { Accept: 'application/json' } })
  if (!fallbackRes.ok) {
    throw new Error('Không thể tra cứu địa chỉ từ tọa độ GPS. Vui lòng thử lại sau.')
  }
  const fallbackJson = (await fallbackRes.json()) as BigDataCloudResponseRaw
  const parsed = parseBigDataCloudAddress(fallbackJson, { lat, lon })
  if (!parsed.fullStreet && !parsed.city) {
    throw new Error('Không tìm thấy thông tin địa chỉ cho vị trí hiện tại.')
  }
  return parsed
}

export async function forwardGeocodeAddress(addressText: string): Promise<GeoCoords | null> {
  const trimmed = addressText.trim()
  if (!trimmed) return null
  const url = `https://nominatim.openstreetmap.org/search?format=jsonv2&q=${encodeURIComponent(trimmed)}&countrycodes=vn&limit=1`
  const res = await fetch(url, { headers: { Accept: 'application/json' } })
  if (!res.ok) return null
  const list = (await res.json()) as NominatimResponseRaw[]
  const first = list[0]
  if (!first?.lat || !first?.lon) return null
  const lat = Number(first.lat)
  const lon = Number(first.lon)
  if (!Number.isFinite(lat) || !Number.isFinite(lon)) return null
  return { lat, lon }
}

export async function detectCurrentAddress(): Promise<DetectedAddress> {
  const coords = await getBrowserPosition()
  return reverseGeocodeCoords(coords.lat, coords.lon)
}
