package com.Digi_Med.Hospital.Management.dtos;

import java.util.List;
import java.util.Map;

/** Server-side paging envelope. Page numbers start at 0; default size 25. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages,
                              String sort, Map<String, Long> counts) {

    public static final int DEFAULT_SIZE = 25;
    public static final int MAX_SIZE = 100;

    public static int size(Integer requested) {
        if (requested == null || requested <= 0) {
            return DEFAULT_SIZE;
        }
        return Math.min(requested, MAX_SIZE);
    }

    public static <T> PageResponse<T> of(List<T> items, int page, int size, long total, String sort, Map<String, Long> counts) {
        int pages = size == 0 ? 0 : (int) Math.ceil(total / (double) size);
        return new PageResponse<>(items, page, size, total, pages, sort, counts);
    }
}
