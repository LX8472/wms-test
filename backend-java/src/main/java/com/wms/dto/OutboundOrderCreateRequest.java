package com.wms.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 出库单创建请求（选做A，对应 API_SPEC 5）
 */
@Data
public class OutboundOrderCreateRequest {

    @NotBlank(message = "客户名称不能为空")
    private String customerName;

    @NotEmpty(message = "出库明细不能为空")
    @Valid
    private List<OutboundItemRequest> items;
}