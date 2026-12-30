package com.storepilot.common.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

public final class OrderNoGenerator {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final AtomicInteger SEQ = new AtomicInteger(0);

    private OrderNoGenerator() {}

    /** 单号：前缀 + 时间戳 + 4 位递增序号，保证同进程内并发唯一 */
    public static String next(String prefix) {
        int seq = Math.floorMod(SEQ.getAndIncrement(), 10000);
        return prefix + LocalDateTime.now().format(FMT) + String.format("%04d", seq);
    }
}
