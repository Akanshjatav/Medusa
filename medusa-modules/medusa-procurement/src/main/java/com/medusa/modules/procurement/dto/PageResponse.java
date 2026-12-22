package com.medusa.modules.procurement.dto;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** One page of a list. Page numbers start at 0. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems) {

    public static <E, T> PageResponse<T> from(Page<E> source, Function<E, T> mapper) {
        return new PageResponse<>(
                source.map(mapper).getContent(), source.getNumber(), source.getSize(), source.getTotalElements());
    }
}
