package com.wms.repository;

import com.wms.entity.InboundOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 入库单明细 Repository
 * 模板中缺失，任务1保存明细行需要
 */
@Repository
public interface InboundOrderItemRepository extends JpaRepository<InboundOrderItem, Long> {

    List<InboundOrderItem> findByOrderId(Long orderId);

    /** 某商品是否存在历史入库明细（商品删除前校验用，任务3） */
    boolean existsByProductId(Long productId);
}