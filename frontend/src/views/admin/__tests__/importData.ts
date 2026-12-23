import { DOMWrapper, flushPromises } from '@vue/test-utils'
import { vi } from 'vitest'
import { problem } from '@/__tests__/testApp'

/** Chooses a file in the form that has the given number on the page and submits it */
export async function importFile(page: DOMWrapper<Element>, form = 0, name = 'people.csv') {
  const input = page.findAll('input[type="file"]')[form]!
  const file = new File(['content'], name)
  Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
  // A click on the button would not submit the form, because jsdom does not see this file
  await new DOMWrapper(input.element.closest('form')!).trigger('submit')
  await flushPromises()
  return file
}

export const invalidFile = () =>
  problem(400, 'IMPORT_INVALID', {
    title: '导入文件不符合要求',
    detail: '导入文件不符合要求',
    errors: [
      { row: 3, field: '学号', reason: '与第 2 行重复' },
      { row: 5, field: '专业', reason: '系统中没有这个专业' },
      { row: null, field: null, reason: '第 1 行缺少表头“班级”' },
    ],
  })

export const errorRows = (page: DOMWrapper<Element>) =>
  page
    .findAll('.el-table--small tbody tr')
    .map((row) => row.findAll('td').map((cell) => cell.text()))

/** Records the files that the page offers for download, with the names given to them */
export function recordDownloads() {
  const downloads: { name: string; blob: Blob }[] = []
  let blob: Blob
  URL.createObjectURL = vi.fn<typeof URL.createObjectURL>((object) => {
    blob = object as Blob
    return 'blob:download'
  })
  URL.revokeObjectURL = vi.fn<typeof URL.revokeObjectURL>()
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
    this: HTMLAnchorElement,
  ) {
    downloads.push({ name: this.download, blob })
  })
  return downloads
}

/** With the BOM, which Blob.text() would leave out */
export async function textOf(blob: Blob) {
  return new TextDecoder('utf-8', { ignoreBOM: true }).decode(await blob.arrayBuffer())
}
