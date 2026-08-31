package com.wms.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 入库单创建响应（对应 API_SPEC 3.1 的 Response 结构）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InboundOrderResponse {

    private Long id;
    private String orderNo;
    private String supplierName;
    private String status;
    private List<InboundOrderItemResponse> items;
    private LocalDateTime createdAt;

    /**
     * 明细行响应：相比请求多补充了商品名称，方便前端直接展示
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InboundOrderItemResponse {
        private Long productId;
        private String productName;
        private Integer quantity;
        private String locationCode;
    }
}