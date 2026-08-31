package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.dto.InboundItemRequest;
import com.wms.dto.InboundOrderCreateRequest;
import com.wms.dto.InboundOrderResponse;
import com.wms.entity.InboundOrder;
import com.wms.entity.Inventory;
import com.wms.entity.Product;
import com.wms.repository.InboundOrderItemRepository;
import com.wms.repository.InboundOrderRepository;
import com.wms.repository.InventoryRepository;
import com.wms.repository.LocationRepository;
import com.wms.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 入库单创建 Service 层单元测试（选做B）
 * 纯 Mockito 单测：mock 所有 Repository，验证业务逻辑而不依赖数据库
 */
@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryRepository inventoryRepository;
    @Mock
    private InboundOrderRepository inboundOrderRepository;
    @Mock
    private InboundOrderItemRepository inboundOrderItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private LocationRepository locationRepository;

    @InjectMocks
    private InventoryService inventoryService;

    /** 构造单行明细的请求 */
    private InboundOrderCreateRequest requestWith(Long productId, int qty, String locationCode) {
        InboundOrderCreateRequest req = new InboundOrderCreateRequest();
        req.setSupplierName("供应商A");
        req.setItems(List.of(new InboundItemRequest(productId, qty, locationCode)));
        return req;
    }

    @Test
    void createInboundOrder_已有库存_累加数量并生成单号() {
        // 前置：商品、库位存在；当天无单号 → 序号从 1 开始
        when(productRepository.existsById(1L)).thenReturn(true);
        when(locationRepository.existsByCode("WH-A-01-01")).thenReturn(true);
        when(inboundOrderRepository.findMaxOrderNoWithPrefix(anyString())).thenReturn(Optional.empty());
        // save 后回填主键（模拟数据库自增）
        when(inboundOrderRepository.save(any(InboundOrder.class))).thenAnswer(inv -> {
            InboundOrder o = inv.getArgument(0);
            o.setId(1L);
            return o;
        });
        when(productRepository.findById(1L)).thenReturn(Optional.of(
                Product.builder().id(1L).name("蓝牙耳机 Pro").sku("SKU-001").unit("个").build()));
        // 该库位已有 50 件
        when(inventoryRepository.findByProductIdAndLocationCode(1L, "WH-A-01-01"))
                .thenReturn(Optional.of(Inventory.builder()
                        .productId(1L).locationCode("WH-A-01-01").quantity(50).build()));

        InboundOrderResponse resp = inventoryService.createInboundOrder(requestWith(1L, 30, "WH-A-01-01"));

        // 单号格式 IN-YYYYMMDD-XXX，创建即完成
        assertThat(resp.getOrderNo()).matches("IN-\\d{8}-\\d{3}");
        assertThat(resp.getStatus()).isEqualTo("COMPLETED");
        assertThat(resp.getItems()).hasSize(1);
        assertThat(resp.getItems().get(0).getProductName()).isEqualTo("蓝牙耳机 Pro");

        // 库存 50 + 30 = 80
        ArgumentCaptor<Inventory> captor = ArgumentCaptor.forClass(Inventory.class);
        verify(inventoryRepository).save(captor.capture());
        assertThat(captor.getValue().getQuantity()).isEqualTo(80);

        // 明细行已保存
        verify(inboundOrderItemRepository).save(any());
    }

    @Test
    void createInboundOrder_无库存记录_按入库量新建库存() {
        when(productRepository.existsById(1L)).thenReturn(true);
        when(locationRepository.existsByCode("WH-A-02-01")).thenReturn(true);
        // 当天已有 007 号 → 新单号应为 008
        when(inboundOrderRepository.findMaxOrderNoWithPrefix(anyString()))
                .thenReturn(Optional.of("IN-20260901-007"));
        when(inboundOrderRepository.save(any(InboundOrder.class))).thenAnswer(inv -> {
            InboundOrder o = inv.getArgument(0);
            o.setId(2L);
            return o;
        });
        when(productRepository.findById(1L)).thenReturn(Optional.of(
                Product.builder().id(1L).name("蓝牙耳机 Pro").sku("SKU-001").build()));
        // 该库位从未有过库存
        when(inventoryRepository.findByProductIdAndLocationCode(1L, "WH-A-02-01"))
                .thenReturn(Optional.empty());

        InboundOrderResponse resp = inventoryService.createInboundOrder(requestWith(1L, 30, "WH-A-02-01"));

        assertThat(resp.getOrderNo()).isEqualTo("IN-20260901-008");

        ArgumentCaptor<Inventory> captor = ArgumentCaptor.forClass(Inventory.class);
        verify(inventoryRepository).save(captor.capture());
        assertThat(captor.getValue().getQuantity()).isEqualTo(30);
    }

    @Test
    void createInboundOrder_商品不存在_抛业务异常且不写任何数据() {
        when(productRepository.existsById(999L)).thenReturn(false);

        assertThatThrownBy(() -> inventoryService.createInboundOrder(requestWith(999L, 10, "WH-A-01-01")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("商品不存在");

        // 校验失败发生在保存之前：单据与库存都不应写入
        verify(inboundOrderRepository, never()).save(any());
        verify(inventoryRepository, never()).save(any());
    }

    @Test
    void createInboundOrder_库位不存在_抛业务异常() {
        when(productRepository.existsById(1L)).thenReturn(true);
        when(locationRepository.existsByCode("NOT-EXIST")).thenReturn(false);

        assertThatThrownBy(() -> inventoryService.createInboundOrder(requestWith(1L, 10, "NOT-EXIST")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("库位不存在");
    }

    @Test
    void createInboundOrder_相同商品相同库位_合并数量且只累加一次库存() {
        when(productRepository.existsById(1L)).thenReturn(true);
        when(locationRepository.existsByCode("WH-A-01-01")).thenReturn(true);
        when(inboundOrderRepository.findMaxOrderNoWithPrefix(anyString())).thenReturn(Optional.empty());
        when(inboundOrderRepository.save(any(InboundOrder.class))).thenAnswer(inv -> {
            InboundOrder o = inv.getArgument(0);
            o.setId(3L);
            return o;
        });
        when(productRepository.findById(1L)).thenReturn(Optional.of(
                Product.builder().id(1L).name("蓝牙耳机 Pro").sku("SKU-001").build()));
        when(inventoryRepository.findByProductIdAndLocationCode(1L, "WH-A-01-01"))
                .thenReturn(Optional.of(Inventory.builder()
                        .productId(1L).locationCode("WH-A-01-01").quantity(10).build()));

        // 两行明细：同商品同库位 30 + 20
        InboundOrderCreateRequest req = new InboundOrderCreateRequest();
        req.setSupplierName("供应商B");
        req.setItems(List.of(
                new InboundItemRequest(1L, 30, "WH-A-01-01"),
                new InboundItemRequest(1L, 20, "WH-A-01-01")));

        InboundOrderResponse resp = inventoryService.createInboundOrder(req);

        // 合并为一行，数量相加
        assertThat(resp.getItems()).hasSize(1);
        assertThat(resp.getItems().get(0).getQuantity()).isEqualTo(50);

        // 库存只做一次 upsert：10 + 50 = 60
        ArgumentCaptor<Inventory> captor = ArgumentCaptor.forClass(Inventory.class);
        verify(inventoryRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getQuantity()).isEqualTo(60);
    }
}