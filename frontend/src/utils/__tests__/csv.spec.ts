import { describe, expect, it } from 'vitest'
import { toCsv } from '../csv'

describe('CSV', () => {
  it.each(['=1+1', '+1', '-1', '@SUM(A1)', '＝1+1', '\t=1'])(
    '电子表格不会把 %j 当作公式执行',
    (text) => {
      expect(toCsv([[text]])).toBe(`'${text}\r\n`)
    },
  )

  it('含逗号、引号或换行的单元格加引号，其他文字不变', () => {
    expect(toCsv([['张三', 'a,b', '说"好"', '1\n2'], ['=A1,B1']])).toBe(
      '张三,"a,b","说""好""","1\n2"\r\n"\'=A1,B1"\r\n',
    )
  })
})
