package com.medusa.modules.warehouse.dto;

import com.medusa.modules.warehouse.entity.Warehouse;
import java.util.List;
import org.springframework.data.domain.Page;

/** One page of warehouses. Page numbers start at 0. */
public record WarehousePageResponse(List<WarehouseResponse> items, int page, int size, long totalItems) {

    public static WarehousePageResponse from(Page<Warehouse> source) {
        return new WarehousePageResponse(
                source.map(WarehouseResponse::from).getContent(),
                source.getNumber(),
                source.getSize(),
                source.getTotalElements());
    }
}
