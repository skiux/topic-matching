import { describe, expect, it } from 'vitest'
import { stageName } from '../batch'

describe('阶段的名称', () => {
  it.each([
    [{ roundNo: 1, stage: 'FILLING' }, '第 1 轮填报'],
    [{ roundNo: 3, stage: 'PREF_FILLING' }, '第 3 轮调剂志愿填报'],
    [{ roundNo: 3, stage: 'COMMITTED' }, '第 3 轮调剂已提交'],
    [{ roundNo: null, stage: 'COMMITTED' }, '已提交'],
  ] as const)('%o 是“%s”', (stage, name) => {
    expect(stageName(stage)).toBe(name)
  })
})
