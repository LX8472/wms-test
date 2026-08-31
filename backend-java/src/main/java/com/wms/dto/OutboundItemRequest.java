package com.wms.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 出库单明细请求项（选做A）
 * 与 InboundItemRequest 结构一致，独立成类便于两端校验规则分别演进
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OutboundItemRequest {

    @NotNull(message = "商品ID不能为空")
    private Long productId;

    @Min(value = 1, message = "数量必须大于0")
    private Integer quantity;

    @NotBlank(message = "库位编码不能为空")
    private String locationCode;
}