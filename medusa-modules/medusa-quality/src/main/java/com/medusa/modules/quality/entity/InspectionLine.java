package com.medusa.modules.quality.entity;

import com.medusa.modules.quality.domain.DecisionAction;
import com.medusa.modules.quality.domain.Stage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * Goods of one product, in its base unit. They are waiting, blocked, released or scrapped; waiting
 * and blocked goods are held in Inventory under {@link #waitingHolder()} and {@link #blockedHolder()}.
 */
@Entity
@Table(name = "quality_inspection_lines")
public class InspectionLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private UUID inspectionId;

    @Column(nullable = false, updatable = false)
    private short lineNumber;

    @Column(nullable = false, updatable = false)
    private UUID sourceLineId;

    @Column(nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, updatable = false)
    private UUID unitId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal released = BigDecimal.ZERO;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal scrapped = BigDecimal.ZERO;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal blocked = BigDecimal.ZERO;

    protected InspectionLine() {
    }

    public InspectionLine(UUID organizationId, UUID inspectionId, int lineNumber, UUID sourceLineId, UUID productId,
            UUID unitId, BigDecimal quantity) {
        this.organizationId = organizationId;
        this.inspectionId = inspectionId;
        this.lineNumber = (short) lineNumber;
        this.sourceLineId = sourceLineId;
        this.productId = productId;
        this.unitId = unitId;
        this.quantity = quantity;
    }

    public String waitingHolder() {
        return "quality.inspection-line:" + id;
    }

    public String blockedHolder() {
        return "quality.blocked-line:" + id;
    }

    public BigDecimal waiting() {
        return quantity.subtract(released).subtract(scrapped).subtract(blocked);
    }

    public BigDecimal in(Stage stage) {
        return stage == Stage.WAITING ? waiting() : blocked;
    }

    /** Moves goods out of a stage; the caller has checked that the stage has enough. */
    public void decide(Stage from, DecisionAction action, BigDecimal amount) {
        if (from == Stage.BLOCKED) {
            blocked = blocked.subtract(amount);
        }
        switch (action) {
            case RELEASE -> released = released.add(amount);
            case SCRAP -> scrapped = scrapped.add(amount);
            case BLOCK -> blocked = blocked.add(amount);
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getInspectionId() {
        return inspectionId;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public UUID getSourceLineId() {
        return sourceLineId;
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

    public BigDecimal getReleased() {
        return released;
    }

    public BigDecimal getScrapped() {
        return scrapped;
    }

    public BigDecimal getBlocked() {
        return blocked;
    }
}
