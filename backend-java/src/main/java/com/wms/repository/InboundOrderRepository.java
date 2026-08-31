package com.wms.repository;

import com.wms.entity.InboundOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 入库单 Repository
 */
@Repository
public interface InboundOrderRepository extends JpaRepository<InboundOrder, Long> {

    /**
     * 查询当天已生成的最大入库单号，用于递增生成下一个序号
     * 例：prefix = "IN-20260831-%"，返回 "IN-20260831-007"
     * 单号 = 固定前缀 + 3 位零填充序号，字符串 MAX 等价于数值 MAX
     */
    @Query("SELECT MAX(o.orderNo) FROM InboundOrder o WHERE o.orderNo LIKE :prefix")
    Optional<String> findMaxOrderNoWithPrefix(@Param("prefix") String prefix);
}