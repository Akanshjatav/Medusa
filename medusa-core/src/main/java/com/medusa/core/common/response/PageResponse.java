package com.medusa.core.common.response;

import java.util.List;
import org.springframework.data.domain.Page;

/** One page of a list. Page numbers start at 0. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems) {

    /** Takes the position and total from {@code source}, with its content already converted. */
    public static <T> PageResponse<T> of(Page<?> source, List<T> items) {
        return new PageResponse<>(items, source.getNumber(), source.getSize(), source.getTotalElements());
    }
}
