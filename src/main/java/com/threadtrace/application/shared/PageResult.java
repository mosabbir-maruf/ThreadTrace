package com.threadtrace.application.shared;

import java.util.List;

public record PageResult<T>(List<T> content, int page, int size, long totalElements) {
    public static int clampPage(int page) {
        return Math.max(0, page);
    }

    public static int clampSize(int size, int max) {
        return Math.max(1, Math.min(max, size));
    }

    public static int totalPages(long totalElements, int size) {
        return Math.max(1, (int) Math.ceil((double) totalElements / Math.max(1, size)));
    }
}
