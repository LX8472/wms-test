package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.common.PageResult;
import com.wms.dto.InboundItemRequest;
import com.wms.dto.InboundOrderCreateRequest;
import com.wms.dto.InboundOrderResponse;
import com.wms.dto.InventoryResponse;
import com.wms.entity.InboundOrder;
import com.wms.entity.InboundOrderItem;
import com.wms.entity.Inventory;
import com.wms.entity.Product;
import com.wms.repository.InboundOrderItemRepository;
import com.wms.repository.InboundOrderRepository;
import com.wms.repository.InventoryRepository;
import com.wms.repository.LocationRepository;
import com.wms.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 入库 / 库存 Service
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final InboundOrderRepository inboundOrderRepository;
    private final InboundOrderItemRepository inboundOrderItemRepository;
    private final ProductRepository productRepository;
    private final LocationRepository locationRepository;

    /**
     * 入库单创建（任务1）
     * 一个事务内完成：校验 → 生成单号 → 保存主表 → 保存明细 → 累加库存
     * 任一步抛异常，前面所有写入都会回滚
     */
    @Transactional
    public InboundOrderResponse createInboundOrder(InboundOrderCreateRequest request) {
        // 1. 校验商品/库位存在，并合并相同「商品+库位」的明细行
        List<InboundItemRequest> mergedItems = validateAndMergeItems(request.getItems());

        // 2. 生成当天递增的入库单号
        String orderNo = generateOrderNo();

        // 3. 保存主表（创建即入库完成，状态置为 COMPLETED）
        InboundOrder order = inboundOrderRepository.save(InboundOrder.builder()
                .orderNo(orderNo)
                .supplierName(request.getSupplierName())
                .status("COMPLETED")
                .build());

        // 4. 保存明细行 + 累加库存
        List<InboundOrderResponse.InboundOrderItemResponse> responseItems = new ArrayList<>();
        for (InboundItemRequest item : mergedItems) {
            Product product = productRepository.findById(item.getProductId())
                    .orElseThrow(() -> new BusinessException(404, "商品不存在: id=" + item.getProductId()));

            inboundOrderItemRepository.save(InboundOrderItem.builder()
                    .orderId(order.getId())
                    .productId(item.getProductId())
                    .quantity(item.getQuantity())
                    .locationCode(item.getLocationCode())
                    .build());

            increaseInventory(item.getProductId(), item.getLocationCode(), item.getQuantity());

            responseItems.add(InboundOrderResponse.InboundOrderItemResponse.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .quantity(item.getQuantity())
                    .locationCode(item.getLocationCode())
                    .build());
        }

        log.info("创建入库单成功: orderNo={}, 明细行数={}", orderNo, mergedItems.size());
        return InboundOrderResponse.builder()
                .id(order.getId())
                .orderNo(order.getOrderNo())
                .supplierName(order.getSupplierName())
                .status(order.getStatus())
                .items(responseItems)
                .createdAt(order.getCreatedAt())
                .build();
    }

    /**
     * 逐行校验商品/库位是否存在，并把相同「商品+库位」的行合并（数量相加），
     * 保证每个 (productId, locationCode) 组合只做一次库存 upsert
     */
    private List<InboundItemRequest> validateAndMergeItems(List<InboundItemRequest> items) {
        Map<String, InboundItemRequest> merged = new LinkedHashMap<>();
        for (InboundItemRequest item : items) {
            if (!productRepository.existsById(item.getProductId())) {
                throw new BusinessException(404, "商品不存在: id=" + item.getProductId());
            }
            if (!locationRepository.existsByCode(item.getLocationCode())) {
                throw new BusinessException(404, "库位不存在: " + item.getLocationCode());
            }
            String key = item.getProductId() + "|" + item.getLocationCode();
            InboundItemRequest existing = merged.get(key);
            if (existing == null) {
                merged.put(key, new InboundItemRequest(
                        item.getProductId(), item.getQuantity(), item.getLocationCode()));
            } else {
                existing.setQuantity(existing.getQuantity() + item.getQuantity());
            }
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 生成入库单号 IN-YYYYMMDD-XXX：
     * 查询当天最大单号，序号 +1。
     * order_no 有数据库唯一约束兜底：极端并发下若两个事务算出相同序号，
     * 后提交者会因约束冲突回滚（单机演示环境足够，生产可改用序列表/发号器）
     */
    private String generateOrderNo() {
        String prefix = "IN-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        int seq = inboundOrderRepository.findMaxOrderNoWithPrefix(prefix + "%")
                .map(orderNo -> {
                    try {
                        return Integer.parseInt(orderNo.substring(orderNo.length() - 3));
                    } catch (NumberFormatException e) {
                        return 0;
                    }
                })
                .orElse(0) + 1;
        return prefix + "-" + String.format("%03d", seq);
    }

    /**
     * 库存累加（upsert）：该商品+库位已有库存记录则加数量，没有则新建
     */
    private void increaseInventory(Long productId, String locationCode, int quantity) {
        Inventory inventory = inventoryRepository.findByProductIdAndLocationCode(productId, locationCode)
                .orElse(Inventory.builder()
                        .productId(productId)
                        .locationCode(locationCode)
                        .quantity(0)
                        .build());
        inventory.setQuantity(inventory.getQuantity() + quantity);
        inventoryRepository.save(inventory);
    }

    /**
     * 库存查询（任务2）
     * 支持商品名称/SKU 模糊搜索、仓库筛选、库位编码筛选，后端分页
     */
    public PageResult<InventoryResponse> queryInventory(String keyword, Long warehouseId,
                                                         String locationCode, int page, int pageSize) {
        // 页码最小 1（前端可能传 0），pageSize 限幅 1~100（API 规范要求最大 100）
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), 100);
        // 空串归一为 null，按「未筛选」处理，避免 LIKE '' 等边界情况
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        String loc = (locationCode == null || locationCode.isBlank()) ? null : locationCode.trim();

        // PageRequest 页码从 0 开始，业务页码从 1 开始，所以要 -1
        Page<InventoryResponse> result = inventoryRepository.searchInventory(
                kw, warehouseId, loc, PageRequest.of(safePage - 1, safeSize));
        return new PageResult<>(result.getContent(), result.getTotalElements(), safePage, safeSize);
    }
}