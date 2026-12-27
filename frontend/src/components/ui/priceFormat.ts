/** Chuẩn hóa chuỗi nhập giá về các chữ số nguyên không âm (bỏ dấu chấm phân cách). */
export function parsePriceDigits(raw: string): string {
  const digits = raw.replace(/\D/g, '')
  if (!digits) return ''
  return digits.replace(/^0+(?=\d)/, '')
}

/** Định dạng chuỗi số thành dạng tách hàng nghìn bằng dấu chấm (vd: 10000000 -> 10.000.000). */
export function formatPriceDigits(raw: string): string {
  const digits = parsePriceDigits(raw)
  if (!digits) return ''
  return digits.replace(/\B(?=(\d{3})+(?!\d))/g, '.')
}

export const FILTER_PRICE_PRESETS: ReadonlyArray<{ label: string; value: string }> = [
  { label: '0 ₫', value: '0' },
  { label: '5.000.000 ₫', value: '5000000' },
  { label: '10.000.000 ₫', value: '10000000' },
  { label: '15.000.000 ₫', value: '15000000' },
  { label: '20.000.000 ₫', value: '20000000' },
  { label: '30.000.000 ₫', value: '30000000' },
  { label: '40.000.000 ₫', value: '40000000' },
  { label: '50.000.000 ₫', value: '50000000' },
  { label: '70.000.000 ₫', value: '70000000' },
]

export const ADMIN_PRICE_PRESETS: ReadonlyArray<{ label: string; value: string }> = [
  { label: '500.000 ₫', value: '500000' },
  { label: '1.000.000 ₫', value: '1000000' },
  { label: '2.000.000 ₫', value: '2000000' },
  { label: '5.000.000 ₫', value: '5000000' },
  { label: '10.000.000 ₫', value: '10000000' },
  { label: '15.000.000 ₫', value: '15000000' },
  { label: '20.000.000 ₫', value: '20000000' },
  { label: '25.000.000 ₫', value: '25000000' },
  { label: '30.000.000 ₫', value: '30000000' },
  { label: '40.000.000 ₫', value: '40000000' },
  { label: '50.000.000 ₫', value: '50000000' },
]
