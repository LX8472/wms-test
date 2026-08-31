package com.wms.repository;

import com.wms.entity.OutboundOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 出库单 Repository（选做A）
 */
@Repository
public interface OutboundOrderRepository extends JpaRepository<OutboundOrder, Long> {

    /** 查询当天已生成的最大出库单号，用于递增生成下一个序号（见 OrderNoGenerator） */
    @Query("SELECT MAX(o.orderNo) FROM OutboundOrder o WHERE o.orderNo LIKE :prefix")
    Optional<String> findMaxOrderNoWithPrefix(@Param("prefix") String prefix);
}