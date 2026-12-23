package com.medusa.modules.sales.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** Part of one order line; the quantity is in the product's base unit. */
@Entity
@Table(name = "sales_return_lines")
public class CustomerReturnLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID returnId;

    @Column(nullable = false, updatable = false)
    private short lineNumber;

    @Column(nullable = false, updatable = false)
    private UUID salesOrderLineId;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    protected CustomerReturnLine() {
    }

    public CustomerReturnLine(UUID organizationId, UUID returnId, int lineNumber, SalesOrderLine orderLine,
            BigDecimal quantity) {
        this.organizationId = organizationId;
        this.returnId = returnId;
        this.lineNumber = (short) lineNumber;
        this.salesOrderLineId = orderLine.getId();
        this.productId = orderLine.getProductId();
        this.quantity = quantity;
    }

    public UUID getId() {
        return id;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public UUID getSalesOrderLineId() {
        return salesOrderLineId;
    }

    public UUID getProductId() {
        return productId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }
}
