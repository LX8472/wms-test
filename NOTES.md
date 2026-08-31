# NOTES.md — 开发说明

## 技术栈选择

- 后端：**Java 17 + Spring Boot 3.2.5**（JPA + H2 内存库）
- 前端：**Vue 3 + TypeScript + Element Plus**（Vite 5、Pinia、Axios）

---

## 一、AI 工具使用

### 使用了哪些工具、如何使用

主要使用 **Claude Code（Anthropic Claude）** 全程协作，按「需求拆解 → AI 生成初版 → 逐行审查 → 编译/冒烟测试 → 小步提交」的流程推进：

| 场景 | 使用方式 |
|------|----------|
| 样板代码生成 | 给出实体、DTO、既有 Service 风格作为上下文，要求生成入库/出库/库存查询全套代码 |
| 方案讨论 | 「出库防超卖用什么并发控制方案？」对比悲观锁/乐观锁/原子 UPDATE 后选定方案 |
| 代码审查 | 让 AI 逐行解释生成代码，确认事务边界、校验逻辑、边界条件 |
| 调试辅助 | 后端 500、Windows 孤儿进程占端口等问题，把错误日志喂给 AI 辅助定位 |
| 测试生成 | 让 AI 按给定业务场景生成 Mockito/vitest 用例，再人工核对断言是否真实覆盖业务 |

### 例子 1：AI 帮我解决了什么问题

**库存查询的三表 JOIN 分页设计。** 我一开始的想法是先查库存分页、再逐行补商品名/仓库名，AI 指出这是 N+1 查询并给出「一条 JPQL 三表 JOIN + 构造器表达式 + Pageable」的方案：

```java
SELECT new com.wms.dto.InventoryResponse(
        i.productId, p.name, p.sku, i.locationCode, w.name, i.quantity, i.updatedAt)
FROM Inventory i
JOIN Product p ON p.id = i.productId
JOIN Location l ON l.code = i.locationCode
JOIN Warehouse w ON w.id = l.warehouseId
```

一次往返取全所有展示字段，count 查询由 Spring Data 自动生成。这让我避免了最容易踩的性能坑，也顺便把 `location_code`、`warehouse_id` 索引补上了。

### 例子 2：AI 生成的代码有什么问题，我是如何发现和修复的

**① 全局异常处理不覆盖「坏请求体」场景。** AI 初版的 `GlobalExceptionHandler` 只处理了业务异常和参数校验异常。联调时我故意用 Windows 下按 GBK 编码的中文 JSON 请求接口，结果返回 **500**「服务器内部错误」（Jackson 抛 `HttpMessageNotReadableException` 未被捕获）。修复：补上该异常的处理器，坏 JSON 统一返回 **400「请求体格式错误」**，并用同样手段回归验证。

**② 测试夹具写错库位导致「假失败」。** 出库冒烟测试时接口报「库位无库存」，一度以为业务代码有 bug；对照种子数据核对后确认是我测试 JSON 里写错了库位编码（`WH-A-02-01` 应为 `WH-A-01-01`）。教训：失败时先核对测试输入本身，再怀疑业务代码。

---

## 二、遇到的问题与解决

1. **模板 `InboundItemRequest` 是包级私有类**，定义在 `InboundOrderCreateRequest` 内部，`com.wms.service` 包无法引用，编译直接失败 → 提取为独立 public DTO 类。
2. **vite 代理指向 8000（FastAPI 端口）**，与所选 Java 后端（8080）不符 → 改为 8080。
3. **Windows 下后台重启服务的孤儿进程**：`mvn spring-boot:run` / `npm run dev` 被终止后，fork 出的 JVM / node 子进程仍占着端口，导致旧代码「假服务」、新进程启动失败。解决：重启前 `netstat -ano | grep :端口` 确认归属，`taskkill //F //PID` 清理后再启动。
4. **并发压测验证**：不靠嘴上保证，用 `xargs -P 10` 模拟 10 个并发出库请求实测（见选做 A）。

---

## 三、任务 3 Bug 修复说明

### Bug 1（后端）：商品删除未校验关联库存

**定位**：`ProductService.delete()` 只检查商品存在就删除；库存表用普通 `product_id` 列保存（实体间无 JPA 关联、H2 不建外键），删除后产生孤儿库存数据。

**修复**：删除前校验——存在库存记录则抛「该商品存在关联库存，无法删除，请先清空相关库存」；同时把同类问题的历史入库/出库明细校验一并补上，避免孤儿单据明细。

### Bug 2（前端）：编辑商品后页码跳回第 1 页

**定位**：`ProductsView.vue` 的 `handleSubmit` 里写死 `currentPage.value = 1`，编辑提交后必回第 1 页。

**修复**：提交前记录 `isEdit`——编辑只刷新列表并保留页码（越界时回退）；新增跳到末页（新商品按 id 排末尾）；删除后页码越界回退、搜索重置到第 1 页。另把散落在文件中间的 `import { computed }` 归位到顶部。

---

## 四、选做 A：出库单 + 库存扣减的并发控制方案

### 方案：原子 UPDATE（条件扣减）

```sql
UPDATE inventory
SET quantity = quantity - :quantity, updated_at = CURRENT_TIMESTAMP
WHERE product_id = :productId AND location_code = :locationCode
  AND quantity >= :quantity
```

把「检查库存充足」和「扣减」合并进**同一条 UPDATE**，由数据库行锁保证并发串行，天然防超卖；返回受影响行数 0 时再查询一次区分「无库存记录」与「库存不足」两种提示。

### 为什么不用另外两种方案

| 方案 | 问题 |
|------|------|
| 悲观锁（SELECT ... FOR UPDATE） | 可行，但读-改-写期间一直持锁，锁窗口比单条 UPDATE 长，代码也更啰嗦 |
| 乐观锁（@Version + 重试） | 高并发下大量版本冲突重试，实现复杂；且「扣到负数」需要额外的业务判断 |

### 压测验证

库存 100，`xargs -P 10` 并发 10 个请求各出库 20（总需求 200）：

- 结果：**恰好 5 个 201 成功、5 个 400 被拒，最终库存精确为 0**，无超卖。

---

## 五、选做 B：单元测试

- **后端**（Mockito，5 例，`mvn test` 全过）：`InventoryServiceTest` 覆盖——已有库存累加数量、无库存记录新建、商品不存在抛异常且不写库、库位不存在抛异常、相同商品+库位合并数量且库存只累加一次。
- **前端**（vitest，6 例，`npm test` 全过）：把库存列表的低库存判定与时间格式化抽取为纯函数 `utils/inventory.ts`，覆盖 `isLowStock` 的边界值（9/0 → true，10/300 → false）与 `formatDate` 的常规/空值输入。

## 六、选做 C：前端性能优化

任务 2 的库存页已实现其中两种方案：**后端分页**（数据只传当前页，500+ 条也不会卡）与**300ms 防抖搜索**（连续输入只发一次请求）。虚拟滚动与后端分页互斥（分页后每页仅 20 条），未采用。

---

## 七、如果还有更多时间

1. **单号生成**：当前 MAX+1 靠唯一约束兜底并发撞号，生产环境改用数据库序列表或发号器
2. 按 API 规范补**入库单/出库单的列表与详情接口**（3.2/3.3）
3. 库存扣减后更新对应库位状态、库存流水表（审计出入库历史）
4. 切 MySQL 验证 DDL/索引，关键词搜索换**全文索引**（前导通配 LIKE 用不上 B-Tree）
5. 前端补 **E2E 测试**（Playwright）覆盖完整出入库流程；出库页与入库页抽取共享组件
6. 部署：Docker Compose 一键起前后端，README 补充一键启动脚本