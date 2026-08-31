/**
 * 库存列表筛选逻辑单元测试（选做B）
 */
import { describe, it, expect } from 'vitest'
import { isLowStock, formatDate } from '../inventory'

describe('库存筛选逻辑 isLowStock', () => {
  it('库存 9 判定为低库存（红色高亮）', () => {
    expect(isLowStock(9)).toBe(true)
  })

  it('库存 0 判定为低库存', () => {
    expect(isLowStock(0)).toBe(true)
  })

  it('库存 10 不判定为低库存（边界值）', () => {
    expect(isLowStock(10)).toBe(false)
  })

  it('库存 300 不判定为低库存', () => {
    expect(isLowStock(300)).toBe(false)
  })
})

describe('库存列表时间格式化 formatDate', () => {
  it('ISO 时间转换为 YYYY-MM-DD HH:mm:ss', () => {
    expect(formatDate('2026-08-31T21:03:06.152528')).toBe('2026-08-31 21:03:06')
  })

  it('空串返回占位符 -', () => {
    expect(formatDate('')).toBe('-')
  })
})