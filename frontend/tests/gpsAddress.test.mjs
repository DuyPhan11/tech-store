import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

let server
let gpsModule
let addressMapModule

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
  ;[gpsModule, addressMapModule] = await Promise.all([
    server.ssrLoadModule('/src/lib/location/gpsAddress.ts'),
    server.ssrLoadModule('/src/components/ui/AddressMapPanel.tsx'),
  ])
})

after(async () => server?.close())

test('parseNominatimAddress extracts Vietnamese street, ward, district, city and combined street cleanly', () => {
  const { parseNominatimAddress } = gpsModule
  const parsed = parseNominatimAddress({
    display_name: '123 Đường Nguyễn Huệ, Phường Bến Nghé, Quận 1, Thành phố Hồ Chí Minh, Việt Nam',
    address: {
      house_number: '123',
      road: 'Đường Nguyễn Huệ',
      suburb: 'Phường Bến Nghé',
      city_district: 'Quận 1',
      city: 'Thành phố Hồ Chí Minh',
    },
  }, { lat: 10.774, lon: 106.703 })

  assert.equal(parsed.streetAddress, '123 Đường Nguyễn Huệ')
  assert.equal(parsed.ward, 'Phường Bến Nghé')
  assert.equal(parsed.district, 'Quận 1')
  assert.equal(parsed.city, 'Thành phố Hồ Chí Minh')
  assert.equal(parsed.fullStreet, '123 Đường Nguyễn Huệ, Phường Bến Nghé, Quận 1')
  assert.equal(parsed.lat, 10.774)
  assert.equal(parsed.lon, 106.703)
})

test('parseBigDataCloudAddress maps fallback administrative fields without duplicating district', () => {
  const { parseBigDataCloudAddress } = gpsModule
  const parsed = parseBigDataCloudAddress({
    locality: 'Phường Dịch Vọng Hậu',
    city: 'Hà Nội',
    localityInfo: {
      administrative: [
        { name: 'Việt Nam', adminLevel: 2 },
        { name: 'Hà Nội', adminLevel: 4 },
        { name: 'Quận Cầu Giấy', adminLevel: 6 },
      ],
    },
  })

  assert.equal(parsed.ward, 'Phường Dịch Vọng Hậu')
  assert.equal(parsed.district, 'Quận Cầu Giấy')
  assert.equal(parsed.city, 'Hà Nội')
  assert.equal(parsed.fullStreet, 'Phường Dịch Vọng Hậu, Quận Cầu Giấy')
})

test('buildOsmEmbedUrl and buildOsmExternalUrl produce marker URLs for given coordinates', () => {
  const { buildOsmEmbedUrl, buildOsmExternalUrl } = gpsModule
  const embed = buildOsmEmbedUrl(10.776889, 106.700806)
  const external = buildOsmExternalUrl(10.776889, 106.700806)
  assert.match(embed, /openstreetmap\.org\/export\/embed\.html/)
  assert.match(embed, /marker=10\.776889%2C106\.700806/)
  assert.match(external, /mlat=10\.776889&mlon=106\.700806/)
})

test('AddressMapPanel renders GPS trigger, map iframe and external link safely in SSR', () => {
  const { AddressMapPanel } = addressMapModule
  const html = renderToStaticMarkup(
    createElement(AddressMapPanel, {
      onResolved: () => {},
      gpsLabel: 'Lấy địa chỉ GPS',
    }),
  )
  assert.match(html, /Lấy địa chỉ GPS/)
  assert.match(html, /Xem từ địa chỉ/)
  assert.match(html, /<iframe[^>]*title="Bản đồ vị trí địa chỉ"/)
  assert.match(html, /Mở bản đồ/)
})
