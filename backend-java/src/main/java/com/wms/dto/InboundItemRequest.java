package com.wms.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 入库单明细请求项
 *
 * 注意：模板中此类以「包级私有」类定义在 InboundOrderCreateRequest 内部，
 * 位于 com.wms.dto 包之外的 Service 层无法引用，因此提取为独立公共类。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InboundItemRequest {

    @NotNull(message = "商品ID不能为空")
    private Long productId;

    @Min(value = 1, message = "数量必须大于0")
    private Integer quantity;

    @NotBlank(message = "库位编码不能为空")
    private String locationCode;
}