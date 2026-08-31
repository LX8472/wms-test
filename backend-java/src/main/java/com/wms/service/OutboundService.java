package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.common.OrderNoGenerator;
import com.wms.dto.OutboundItemRequest;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import com.wms.entity.Inventory;
import com.wms.entity.OutboundOrder;
import com.wms.entity.OutboundOrderItem;
import com.wms.entity.Product;
import com.wms.repository.InventoryRepository;
import com.wms.repository.LocationRepository;
import com.wms.repository.OutboundOrderItemRepository;
import com.wms.repository.OutboundOrderRepository;
import com.wms.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 出库单 Service（选做A）
 *
 * 并发控制方案：原子 UPDATE 扣减（见 InventoryRepository.deductStock）
 * 把「库存是否充足」的判断放进 UPDATE 的 WHERE 条件里，由数据库行锁保证
 * 并发请求串行执行，天然防超卖，不需要额外加锁或重试。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboundService {

    private final OutboundOrderRepository outboundOrderRepository;
    private final OutboundOrderItemRepository outboundOrderItemRepository;
    private final InventoryRepository inventoryRepository;
    private final ProductRepository productRepository;
    private final LocationRepository locationRepository;

    /**
     * 出库单创建：校验 → 生成单号 → 保存主表 → 原子扣库存 + 保存明细
     * 扣减失败（库存不足）抛异常，整个事务回滚（单据也不会落库）
     */
    @Transactional
    public OutboundOrderResponse createOutboundOrder(OutboundOrderCreateRequest request) {
        // 1. 校验商品/库位存在，合并相同「商品+库位」的明细行
        List<OutboundItemRequest> mergedItems = validateAndMergeItems(request.getItems());

        // 2. 生成出库单号 OUT-YYYYMMDD-XXX
        String orderNo = OrderNoGenerator.generate("OUT-", outboundOrderRepository::findMaxOrderNoWithPrefix);

        // 3. 保存主表
        OutboundOrder order = outboundOrderRepository.save(OutboundOrder.builder()
                .orderNo(orderNo)
                .customerName(request.getCustomerName())
                .status("COMPLETED")
                .build());

        // 4. 逐行：原子扣库存 + 保存明细
        List<OutboundOrderResponse.OutboundOrderItemResponse> responseItems = new ArrayList<>();
        for (OutboundItemRequest item : mergedItems) {
            Product product = productRepository.findById(item.getProductId())
                    .orElseThrow(() -> new BusinessException(404, "商品不存在: id=" + item.getProductId()));

            // 原子扣减：返回 1 = 成功；0 = 无库存记录或数量不足
            int deducted = inventoryRepository.deductStock(
                    item.getProductId(), item.getLocationCode(), item.getQuantity());
            if (deducted == 0) {
                // 区分「从未有过库存」与「库存不足」，给出更准确的错误提示
                Inventory inv = inventoryRepository.findByProductIdAndLocationCode(
                        item.getProductId(), item.getLocationCode()).orElse(null);
                throw new BusinessException(inv == null
                        ? "库位 " + item.getLocationCode() + " 无该商品库存"
                        : "库存不足: 库位 " + item.getLocationCode() + " 当前 " + inv.getQuantity()
                                + "，需要 " + item.getQuantity());
            }

            outboundOrderItemRepository.save(OutboundOrderItem.builder()
                    .orderId(order.getId())
                    .productId(item.getProductId())
                    .quantity(item.getQuantity())
                    .locationCode(item.getLocationCode())
                    .build());

            responseItems.add(OutboundOrderResponse.OutboundOrderItemResponse.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .quantity(item.getQuantity())
                    .locationCode(item.getLocationCode())
                    .build());
        }

        log.info("创建出库单成功: orderNo={}, 明细行数={}", orderNo, mergedItems.size());
        return OutboundOrderResponse.builder()
                .id(order.getId())
                .orderNo(order.getOrderNo())
                .customerName(order.getCustomerName())
                .status(order.getStatus())
                .items(responseItems)
                .createdAt(order.getCreatedAt())
                .build();
    }

    /**
     * 逐行校验商品/库位存在，合并相同「商品+库位」的行（数量相加）
     */
    private List<OutboundItemRequest> validateAndMergeItems(List<OutboundItemRequest> items) {
        Map<String, OutboundItemRequest> merged = new LinkedHashMap<>();
        for (OutboundItemRequest item : items) {
            if (!productRepository.existsById(item.getProductId())) {
                throw new BusinessException(404, "商品不存在: id=" + item.getProductId());
            }
            if (!locationRepository.existsByCode(item.getLocationCode())) {
                throw new BusinessException(404, "库位不存在: " + item.getLocationCode());
            }
            String key = item.getProductId() + "|" + item.getLocationCode();
            OutboundItemRequest existing = merged.get(key);
            if (existing == null) {
                merged.put(key, new OutboundItemRequest(
                        item.getProductId(), item.getQuantity(), item.getLocationCode()));
            } else {
                existing.setQuantity(existing.getQuantity() + item.getQuantity());
            }
        }
        return new ArrayList<>(merged.values());
    }
}