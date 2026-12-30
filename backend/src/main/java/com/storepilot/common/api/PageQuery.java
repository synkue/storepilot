package com.storepilot.common.api;

import lombok.Data;

@Data
public class PageQuery {
    private long page = 1;
    private long pageSize = 10;

    public long safePage() {
        return Math.max(1, page);
    }

    public long safePageSize() {
        if (pageSize < 1) return 10;
        return Math.min(pageSize, 200);
    }
}
