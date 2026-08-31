<script setup lang="ts">
/**
 * 库存查询页（任务2）
 *
 * 功能：
 * 1. 搜索栏：商品名称/SKU 模糊搜索（300ms 防抖）+ 仓库下拉筛选
 * 2. 表格：商品名称、SKU、库位编码、仓库、库存数量、更新时间
 * 3. 库存数量 < 10 的行整行红色高亮
 * 4. 后端分页（页码变化触发重新请求）
 */
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage } from 'element-plus'
import { getInventory, getWarehouses, type InventoryItem, type Warehouse } from '@/api'
import { isLowStock, formatDate } from '@/utils/inventory'

const keyword = ref('')
const warehouseId = ref<number | undefined>()
const loading = ref(false)
const inventoryList = ref<InventoryItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const warehouses = ref<Warehouse[]>([])

/** 请求库存列表（后端分页，条件变化时重新拉取当前页） */
const loadInventory = async () => {
  loading.value = true
  try {
    const res = await getInventory({
      keyword: keyword.value || undefined,   // 空串转 undefined（axios 忽略 undefined 参数）
      warehouseId: warehouseId.value,
      page: page.value,
      pageSize: pageSize.value,
    })
    inventoryList.value = res.data.list
    total.value = res.data.total
  } catch (e: any) {
    ElMessage.error('加载失败: ' + (e.response?.data?.message || e.message))
  } finally {
    loading.value = false
  }
}

// —— 防抖搜索（考核点）：停止输入 300ms 后才真正发请求，避免每个字符都打一次接口 ——
let debounceTimer: ReturnType<typeof setTimeout> | undefined
const onKeywordInput = () => {
  if (debounceTimer) clearTimeout(debounceTimer)   // 每次输入先取消上一次未触发的定时器
  debounceTimer = setTimeout(() => {               // 重新计时
    page.value = 1                                 // 新搜索条件从第 1 页开始
    loadInventory()
  }, 300)
}

/** 仓库筛选变化：立即查询，页码重置为 1 */
const onWarehouseChange = () => {
  page.value = 1
  loadInventory()
}

/** 点「查询」按钮 / 回车 / 清空输入框：立即查询（不走防抖） */
const handleSearch = () => {
  if (debounceTimer) clearTimeout(debounceTimer) // 取消未触发的防抖，避免清空时发出重复请求
  page.value = 1
  loadInventory()
}

/** 翻页：直接按新页码重新请求 */
const handlePageChange = () => loadInventory()

/** 低库存行红色高亮：判定逻辑在 utils/inventory.ts（isLowStock，有单测覆盖） */
const getRowStyle = ({ row }: { row: InventoryItem }) => {
  if (isLowStock(row.quantity)) {
    return { color: '#f56c6c', fontWeight: 'bold' }
  }
  return {}
}

onMounted(async () => {
  const whRes = await getWarehouses()   // 加载仓库下拉选项
  warehouses.value = whRes.data
  await loadInventory()                 // 加载第一页库存
})

onBeforeUnmount(() => {
  if (debounceTimer) clearTimeout(debounceTimer)  // 离开页面时清掉未触发的防抖定时器，防止内存泄漏
})
</script>

<template>
  <div>
    <h3>📦 库存查询</h3>

    <!-- 搜索栏 -->
    <div style="display: flex; gap: 12px; margin-bottom: 16px">
      <el-input
        v-model="keyword"
        placeholder="搜索商品名称/SKU..."
        style="width: 300px"
        clearable
        @input="onKeywordInput"
        @clear="handleSearch"
        @keyup.enter="handleSearch"
      />
      <el-select
        v-model="warehouseId"
        placeholder="选择仓库"
        clearable
        style="width: 200px"
        @change="onWarehouseChange"
      >
        <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
      </el-select>
      <el-button type="primary" @click="handleSearch">查询</el-button>
    </div>

    <!-- 表格：:row-style 绑定红色高亮逻辑 -->
    <el-table :data="inventoryList" v-loading="loading" border stripe :row-style="getRowStyle">
      <el-table-column prop="productName" label="商品名称" />
      <el-table-column prop="sku" label="SKU" width="150" />
      <el-table-column prop="locationCode" label="库位编码" width="150" />
      <el-table-column prop="warehouseName" label="仓库" width="120" />
      <el-table-column prop="quantity" label="库存数量" width="100" />
      <el-table-column label="更新时间" width="180">
        <template #default="{ row }">{{ formatDate(row.updatedAt) }}</template>
      </el-table-column>
    </el-table>

    <!-- 分页：total 来自后端 count，翻页触发 handlePageChange -->
    <div style="margin-top: 16px; text-align: right">
      <el-pagination
        v-model:current-page="page"
        :page-size="pageSize"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="handlePageChange"
      />
    </div>

    <el-empty v-if="!loading && inventoryList.length === 0" description="暂无库存数据" />
  </div>
</template>