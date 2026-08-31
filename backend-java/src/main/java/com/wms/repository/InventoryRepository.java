package com.wms.repository;

import com.wms.dto.InventoryResponse;
import com.wms.entity.Inventory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 库存 Repository
 */
@Repository
public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    Optional<Inventory> findByProductIdAndLocationCode(Long productId, String locationCode);

    /** 某商品是否存在库存记录（商品删除前校验用，任务3） */
    boolean existsByProductId(Long productId);

    /**
     * 库存分页查询（任务2）：
     * 一条 JPQL 同时 JOIN 商品/库位/仓库三张表，避免 N+1 查询；
     * 构造器表达式直接把行映射成 InventoryResponse，省去手动逐字段赋值；
     * 分页交给 Pageable，Spring Data 自动生成 count 查询。
     * 注意：keyword 的 LIKE 是前后模糊（%kw%），无法走索引——这是模糊搜索的固有代价，
     * 数据量大时应改用全文索引（MySQL FULLTEXT / ES），本演示规模下可接受。
     */
    @Query("""
            SELECT new com.wms.dto.InventoryResponse(
                    i.productId, p.name, p.sku, i.locationCode, w.name, i.quantity, i.updatedAt)
            FROM Inventory i
            JOIN Product p ON p.id = i.productId
            JOIN Location l ON l.code = i.locationCode
            JOIN Warehouse w ON w.id = l.warehouseId
            WHERE (:keyword IS NULL OR p.name LIKE %:keyword% OR p.sku LIKE %:keyword%)
              AND (:warehouseId IS NULL OR l.warehouseId = :warehouseId)
              AND (:locationCode IS NULL OR i.locationCode LIKE %:locationCode%)
            ORDER BY i.updatedAt DESC, i.id DESC
            """)
    Page<InventoryResponse> searchInventory(@Param("keyword") String keyword,
                                            @Param("warehouseId") Long warehouseId,
                                            @Param("locationCode") String locationCode,
                                            Pageable pageable);

    /**
     * 原子扣减库存（选做A 防超卖核心）：
     * 一条 UPDATE 把「检查库存充足」和「扣减」合并为单次原子操作，
     * 依赖数据库行锁串行化并发请求，任何并发下都不会扣成负数。
     * 相比 SELECT + 内存计算 + UPDATE（read-modify-write 竞态）和
     * 乐观锁（高并发下大量重试），原子 UPDATE 最简单且无竞态窗口。
     *
     * 注意：批量 UPDATE 绕过 JPA 实体生命周期，@PreUpdate 不会触发，
     * 所以 updatedAt 需在 SQL 里显式更新为 CURRENT_TIMESTAMP。
     *
     * @return 受影响行数：1 = 扣减成功；0 = 无库存记录或数量不足
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Inventory i SET i.quantity = i.quantity - :quantity, i.updatedAt = CURRENT_TIMESTAMP " +
           "WHERE i.productId = :productId AND i.locationCode = :locationCode AND i.quantity >= :quantity")
    int deductStock(@Param("productId") Long productId,
                    @Param("locationCode") String locationCode,
                    @Param("quantity") int quantity);
}
