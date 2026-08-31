package com.wms.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "locations", indexes = {
    // 按仓库查库位是高频操作（库存查询的 warehouseId 筛选），建索引（任务2）
    @Index(name = "idx_locations_warehouse_id", columnList = "warehouse_id")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Location {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(length = 20)
    @Builder.Default
    private String status = "FREE";
}
