package com.wms.controller;

import com.wms.common.ApiResponse;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import com.wms.service.OutboundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 出库单 Controller（选做A）
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class OutboundController {

    private final OutboundService outboundService;

    /** 创建出库单：POST /api/outbound-orders，成功返回 201 */
    @PostMapping("/outbound-orders")
    public ResponseEntity<ApiResponse<OutboundOrderResponse>> createOutboundOrder(
            @Valid @RequestBody OutboundOrderCreateRequest request) {
        OutboundOrderResponse response = outboundService.createOutboundOrder(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(201, "出库单创建成功", response));
    }
}