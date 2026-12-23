package com.medusa.modules.sales.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * One product ordered. Lines are replaced as a whole while the order is a draft. The stock
 * quantities are in the product's base unit, as Inventory counts them.
 */
@Entity
@Table(name = "sales_order_lines")
public class SalesOrderLine {

    /** Names the line's reservation in Inventory. */
    public static final String HOLDER_PREFIX = "sales.order-line:";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID salesOrderId;

    @Column(nullable = false, updatable = false)
    private short lineNumber;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, updatable = false)
    private UUID unitId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(precision = 19, scale = 4)
    private BigDecimal baseQuantity;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal reserved = BigDecimal.ZERO;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal dispatched = BigDecimal.ZERO;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal returned = BigDecimal.ZERO;

    @Column(updatable = false)
    private String note;

    protected SalesOrderLine() {
    }

    public SalesOrderLine(UUID organizationId, UUID salesOrderId, int lineNumber, UUID productId, UUID unitId,
            BigDecimal quantity, String note) {
        this.organizationId = organizationId;
        this.salesOrderId = salesOrderId;
        this.lineNumber = (short) lineNumber;
        this.productId = productId;
        this.unitId = unitId;
        this.quantity = quantity;
        this.note = note;
    }

    public String holder() {
        return HOLDER_PREFIX + id;
    }

    /** As Inventory reported it after reserving. */
    public void reserved(BigDecimal baseQuantity, BigDecimal reserved) {
        this.baseQuantity = baseQuantity;
        this.reserved = reserved;
    }

    /** Dispatched stock was reserved, so it leaves the reservation. */
    public void dispatch(BigDecimal quantity) {
        this.dispatched = this.dispatched.add(quantity);
        this.reserved = this.reserved.subtract(quantity);
    }

    /** Goods the customer sent back; never more than was dispatched. */
    public void returned(BigDecimal quantity) {
        this.returned = this.returned.add(quantity);
    }

    /** Dispatched and not yet sent back, in base units. */
    public BigDecimal returnable() {
        return dispatched.subtract(returned);
    }

    public void released() {
        this.reserved = BigDecimal.ZERO;
    }

    /** What is ordered and neither dispatched nor reserved yet, in base units; zero before confirming. */
    public BigDecimal shortfall() {
        return baseQuantity == null ? BigDecimal.ZERO : baseQuantity.subtract(dispatched).subtract(reserved);
    }

    /** What still has to be dispatched, in base units. */
    public BigDecimal open() {
        return baseQuantity == null ? BigDecimal.ZERO : baseQuantity.subtract(dispatched);
    }

    public UUID getId() {
        return id;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getUnitId() {
        return unitId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getBaseQuantity() {
        return baseQuantity;
    }

    public BigDecimal getReserved() {
        return reserved;
    }

    public BigDecimal getDispatched() {
        return dispatched;
    }

    public BigDecimal getReturned() {
        return returned;
    }

    public String getNote() {
        return note;
    }
}
