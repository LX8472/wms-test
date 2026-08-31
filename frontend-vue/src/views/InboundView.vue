<script setup lang="ts">
/**
 * 入库管理页（任务1）
 *
 * 功能：
 * 1. 供应商名称 + 多行入库明细
 * 2. 每行明细：商品（远程搜索下拉）→ 仓库 → 库位（级联）→ 数量
 * 3. 添加 / 删除明细行
 * 4. 提交调用 POST /api/inbound-orders，成功后展示单号并重置表单
 */
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import {
  createInboundOrder,
  getProducts,
  getWarehouses,
  getLocations,
  type Product,
  type Warehouse,
  type Location,
  type InboundOrderResponse,
} from '@/api'

/** 一行入库明细的本地状态 */
interface InboundRow {
  /** 前端本地唯一 key，用于 v-for 和 locationsMap 的关联（避免用数组下标） */
  key: number
  productId?: number
  warehouseId?: number
  locationCode: string
  quantity: number
}

const supplierName = ref('')
const rows = ref<InboundRow[]>([])
const submitting = ref(false)

// 下拉数据源
const products = ref<Product[]>([])
const productLoading = ref(false)
const warehouses = ref<Warehouse[]>([])
/** 每行明细各自可选的库位列表，key 为行 key */
const locationsMap = ref<Record<number, Location[]>>({})

// 行 key 自增序列
let rowSeq = 0

/** 页面加载：拉取仓库列表 + 初始商品列表（未搜索时也能看到全部商品） */
onMounted(async () => {
  const [whRes] = await Promise.all([getWarehouses(), searchProducts('')])
  warehouses.value = whRes.data
})

/** 商品远程搜索：输入关键字时调用后端模糊搜索，结果写回 products */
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

/** 仓库变化：清空已选库位，按新仓库重新加载库位列表（级联） */
const onWarehouseChange = async (row: InboundRow) => {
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
  if (!supplierName.value.trim()) {
    ElMessage.warning('请输入供应商名称')
    return false
  }
  if (rows.value.length === 0) {
    ElMessage.warning('请至少添加一条入库明细')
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

/** 提交入库单 */
const handleSubmit = async () => {
  if (!validateForm()) return
  submitting.value = true
  try {
    const res = await createInboundOrder({
      supplierName: supplierName.value.trim(),
      items: rows.value.map((r) => ({
        productId: r.productId!,
        quantity: r.quantity,
        locationCode: r.locationCode,
      })),
    })
    const order: InboundOrderResponse = res.data
    ElMessage.success(`入库单创建成功，单号：${order.orderNo}`)
    // 重置表单
    supplierName.value = ''
    rows.value = []
    locationsMap.value = {}
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || '创建入库单失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div>
    <h3>📦 入库管理</h3>

    <el-form label-width="100px" style="max-width: 900px">
      <el-form-item label="供应商名称" required>
        <el-input v-model="supplierName" placeholder="请输入供应商名称" style="width: 300px" />
      </el-form-item>

      <el-form-item label="入库明细">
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
        提交入库单
      </el-button>
    </div>
  </div>
</template>