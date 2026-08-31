<script setup lang="ts">
/**
 * 出库管理页（选做A）
 *
 * 与入库页结构一致：客户名称 + 多行明细（商品远程搜索 → 仓库 → 库位级联 → 数量）。
 * 差异点：提交调用 createOutboundOrder；库存不足时后端返回中文错误（如
 * 「库存不足: 库位 WH-A-01-01 当前 5，需要 10」），直接在页面提示。
 */
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import {
  createOutboundOrder,
  getProducts,
  getWarehouses,
  getLocations,
  type Product,
  type Warehouse,
  type Location,
  type OutboundOrderResponse,
} from '@/api'

/** 一行出库明细的本地状态 */
interface OutboundRow {
  /** 前端本地唯一 key，用于 v-for 和 locationsMap 的关联 */
  key: number
  productId?: number
  warehouseId?: number
  locationCode: string
  quantity: number
}

const customerName = ref('')
const rows = ref<OutboundRow[]>([])
const submitting = ref(false)

const products = ref<Product[]>([])
const productLoading = ref(false)
const warehouses = ref<Warehouse[]>([])
const locationsMap = ref<Record<number, Location[]>>({})

let rowSeq = 0

/** 页面加载：仓库列表 + 初始商品列表 */
onMounted(async () => {
  const [whRes] = await Promise.all([getWarehouses(), searchProducts('')])
  warehouses.value = whRes.data
})

/** 商品远程搜索 */
const searchProducts = async (query: string) => {
  productLoading.value = true
  try {
    const res = await getProducts(query || undefined)
    products.value = res.data
  } finally {
    productLoading.value = false
  }
}

/** 添加一行明细 */
const addRow = () => {
  rows.value.push({ key: ++rowSeq, locationCode: '', quantity: 1 })
}

/** 删除一行明细，同时清理该行已加载的库位列表 */
const removeRow = (index: number) => {
  const row = rows.value[index]
  if (row) delete locationsMap.value[row.key]
  rows.value.splice(index, 1)
}

/** 仓库变化：清空已选库位，按新仓库加载库位列表（级联） */
const onWarehouseChange = async (row: OutboundRow) => {
  row.locationCode = ''
  if (row.warehouseId == null) {
    locationsMap.value[row.key] = []
    return
  }
  const res = await getLocations(row.warehouseId)
  locationsMap.value[row.key] = res.data
}

/** 提交前本地校验 */
const validateForm = (): boolean => {
  if (!customerName.value.trim()) {
    ElMessage.warning('请输入客户名称')
    return false
  }
  if (rows.value.length === 0) {
    ElMessage.warning('请至少添加一条出库明细')
    return false
  }
  for (const row of rows.value) {
    if (!row.productId) {
      ElMessage.warning('请为每行明细选择商品')
      return false
    }
    if (!row.warehouseId || !row.locationCode) {
      ElMessage.warning('请为每行明细选择仓库和库位')
      return false
    }
    if (!row.quantity || row.quantity < 1) {
      ElMessage.warning('数量必须大于0')
      return false
    }
  }
  return true
}

/** 提交出库单 */
const handleSubmit = async () => {
  if (!validateForm()) return
  submitting.value = true
  try {
    const res = await createOutboundOrder({
      customerName: customerName.value.trim(),
      items: rows.value.map((r) => ({
        productId: r.productId!,
        quantity: r.quantity,
        locationCode: r.locationCode,
      })),
    })
    const order: OutboundOrderResponse = res.data
    ElMessage.success(`出库单创建成功，单号：${order.orderNo}`)
    customerName.value = ''
    rows.value = []
    locationsMap.value = {}
  } catch (e: any) {
    // 库存不足等业务错误由后端返回，直接展示
    ElMessage.error(e.response?.data?.message || '创建出库单失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div>
    <h3>🚚 出库管理</h3>

    <el-form label-width="100px" style="max-width: 900px">
      <el-form-item label="客户名称" required>
        <el-input v-model="customerName" placeholder="请输入客户名称" style="width: 300px" />
      </el-form-item>

      <el-form-item label="出库明细">
        <el-button type="primary" @click="addRow">+ 添加明细</el-button>
      </el-form-item>
    </el-form>

    <el-table
      :data="rows"
      border
      style="max-width: 900px"
      empty-text="暂无明细，请点击「添加明细」按钮"
    >
      <el-table-column label="商品" min-width="220">
        <template #default="{ row }">
          <el-select
            v-model="row.productId"
            filterable
            remote
            :remote-method="searchProducts"
            :loading="productLoading"
            placeholder="搜索并选择商品"
            style="width: 100%"
          >
            <el-option
              v-for="p in products"
              :key="p.id"
              :label="`${p.name}（${p.sku}）`"
              :value="p.id"
            />
          </el-select>
        </template>
      </el-table-column>

      <el-table-column label="仓库" width="170">
        <template #default="{ row }">
          <el-select
            v-model="row.warehouseId"
            placeholder="选择仓库"
            style="width: 100%"
            @change="() => onWarehouseChange(row)"
          >
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </template>
      </el-table-column>

      <el-table-column label="库位" width="180">
        <template #default="{ row }">
          <el-select
            v-model="row.locationCode"
            placeholder="选择库位"
            style="width: 100%"
            :disabled="!row.warehouseId"
          >
            <el-option
              v-for="l in locationsMap[row.key] || []"
              :key="l.code"
              :label="`${l.code}（${l.status === 'FREE' ? '空闲' : '已占用'}）`"
              :value="l.code"
            />
          </el-select>
        </template>
      </el-table-column>

      <el-table-column label="数量" width="140">
        <template #default="{ row }">
          <el-input-number v-model="row.quantity" :min="1" style="width: 100%" />
        </template>
      </el-table-column>

      <el-table-column label="操作" width="80">
        <template #default="{ $index }">
          <el-button type="danger" size="small" @click="removeRow($index)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div style="margin-top: 16px">
      <el-button
        type="success"
        :loading="submitting"
        :disabled="rows.length === 0"
        @click="handleSubmit"
      >
        提交出库单
      </el-button>
    </div>
  </div>
</template>