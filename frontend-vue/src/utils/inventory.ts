/**
 * 库存列表的展示/筛选逻辑
 * 从 InventoryView 抽取为纯函数，便于单元测试（选做B）
 */

/** 低库存判定：数量 < 10 视为低库存（表格整行红色高亮的筛选条件） */
export const isLowStock = (quantity: number): boolean => quantity < 10

/** 时间格式化：ISO 字符串（2026-08-31T21:03:06.152528）→ YYYY-MM-DD HH:mm:ss */
export const formatDate = (iso: string): string => (iso ? iso.replace('T', ' ').slice(0, 19) : '-')