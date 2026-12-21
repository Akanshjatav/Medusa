package com.medusa.modules.inventory.entity;

import com.medusa.modules.inventory.domain.StockDirection;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * One product on a stock document: the quantity as entered, in the unit it was entered in, and
 * the same amount in the product's base unit. Both are positive; the direction says which way.
 */
@Entity
@Table(name = "inventory_stock_document_lines")
public class StockDocumentLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID documentId;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private short lineNumber;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    /** Always null until storage locations exist. */
    @Column(updatable = false)
    private UUID locationId;

    @Column(nullable = false, updatable = false)
    private UUID unitId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal baseQuantity;

    @Column(nullable = false, updatable = false)
    private short direction;

    /** The line this one undoes, wholly or in part; set only on a reversal. */
    @Column(updatable = false)
    private UUID reversesLineId;

    protected StockDocumentLine() {
    }

    public StockDocumentLine(UUID documentId, UUID organizationId, int lineNumber, UUID productId, UUID unitId,
            BigDecimal quantity, BigDecimal baseQuantity, StockDirection direction) {
        this.documentId = documentId;
        this.organizationId = organizationId;
        this.lineNumber = (short) lineNumber;
        this.productId = productId;
        this.unitId = unitId;
        this.quantity = quantity;
        this.baseQuantity = baseQuantity;
        this.direction = (short) direction.sign();
    }

    /**
     * This line on a document that reverses it, in the opposite direction. The whole line keeps the
     * unit it was entered in; a part of it is counted in the base unit, which always fits.
     *
     * @param amount in the base unit, at most {@link #getBaseQuantity()}
     */
    public StockDocumentLine reversedOn(UUID reversalId, BigDecimal amount, UUID baseUnitId) {
        boolean whole = amount.compareTo(baseQuantity) == 0;
        StockDocumentLine line = new StockDocumentLine(reversalId, organizationId, lineNumber, productId,
                whole ? unitId : baseUnitId, whole ? quantity : amount, amount, getDirection().opposite());
        line.locationId = locationId;
        line.reversesLineId = id;
        return line;
    }

    /** The signed change of on-hand stock, in the base unit. */
    public BigDecimal signedBaseQuantity() {
        return direction < 0 ? baseQuantity.negate() : baseQuantity;
    }

    public UUID getId() {
        return id;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getLocationId() {
        return locationId;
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

    public StockDirection getDirection() {
        return StockDirection.ofSign(direction);
    }
}
