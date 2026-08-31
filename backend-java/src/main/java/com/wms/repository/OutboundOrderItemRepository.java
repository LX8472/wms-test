package com.wms.repository;

import com.wms.entity.OutboundOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 出库单明细 Repository（选做A）
 */
@Repository
public interface OutboundOrderItemRepository extends JpaRepository<OutboundOrderItem, Long> {

    List<OutboundOrderItem> findByOrderId(Long orderId);

    /** 某商品是否存在历史出库明细（商品删除前校验用） */
    boolean existsByProductId(Long productId);
}