/** Spreadsheets run a cell that starts with one of these as a formula, and the texts come from files */
const FORMULA = /^[=+\-@＝＋－＠\t\r\n]/

function toCell(text: string): string {
  const safe = FORMULA.test(text) ? `'${text}` : text
  return /[",;\r\n]/.test(safe) ? `"${safe.replaceAll('"', '""')}"` : safe
}

export function toCsv(rows: string[][]): string {
  return rows.map((row) => row.map(toCell).join(',') + '\r\n').join('')
}

/** With a BOM, without which Excel does not recognise UTF-8 */
export function downloadCsv(name: string, rows: string[][]) {
  const url = URL.createObjectURL(new Blob(['\uFEFF', toCsv(rows)], { type: 'text/csv' }))
  const link = document.createElement('a')
  link.href = url
  link.download = name
  link.click()
  URL.revokeObjectURL(url)
}
