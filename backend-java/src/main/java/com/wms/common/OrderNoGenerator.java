package com.wms.common;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.function.Function;

/**
 * 单据号生成器（入库/出库共用，选做A 从 InventoryService 抽取而来）：
 * 格式 {类型前缀}-YYYYMMDD-XXX，如 IN-20260831-001、OUT-20260831-002
 *
 * 并发说明：MAX+1 在极端并发下可能算出相同序号，由 order_no 数据库唯一约束兜底
 * （后提交者回滚，不会产生重复单号）。单机演示环境足够；
 * 生产环境可改用数据库序列表 / 分布式发号器彻底消除竞态。
 */
public final class OrderNoGenerator {

    private OrderNoGenerator() {
    }

    /**
     * @param typePrefix  单据类型前缀，如 "IN-"、"OUT-"
     * @param maxNoFinder 查询「当天最大单号」的方法引用，入参为带 % 通配的前缀
     */
    public static String generate(String typePrefix, Function<String, Optional<String>> maxNoFinder) {
        String prefix = typePrefix + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        int seq = maxNoFinder.apply(prefix + "%")
                .map(orderNo -> {
                    // 防御：历史脏数据单号长度不足 3 位时按 0 处理，避免越界异常
                    if (orderNo == null || orderNo.length() < 3) {
                        return 0;
                    }
                    try {
                        return Integer.parseInt(orderNo.substring(orderNo.length() - 3));
                    } catch (NumberFormatException e) {
                        return 0;
                    }
                })
                .orElse(0) + 1;
        return prefix + "-" + String.format("%03d", seq);
    }
}