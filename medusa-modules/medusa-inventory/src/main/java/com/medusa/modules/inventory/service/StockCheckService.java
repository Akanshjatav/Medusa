package com.medusa.modules.inventory.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.dto.RepairStockTotalRequest;
import com.medusa.modules.inventory.dto.StockCheckReport;
import com.medusa.modules.inventory.dto.StockDiscrepancy;
import com.medusa.modules.inventory.entity.Product;
import com.medusa.modules.inventory.repository.ProductRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Checks that every stock total is the sum of its movements, and repairs a total that is not
 * (decision 30). The ledger is the truth: a repair changes only the stored total and never writes
 * a movement. When the goods themselves were miscounted, that is a stock adjustment instead.
 */
@Service
public class StockCheckService {

    /** More than this many at once needs an engineer, not a longer list. */
    static final int MAX_LISTED = 100;

    private static final Logger LOG = LoggerFactory.getLogger(StockCheckService.class);

    private final StockComparison comparison;
    private final StockBalances balances;
    private final StockViews views;
    private final ProductRepository products;
    private final AuditRecorder audit;
    private final Clock clock;

    StockCheckService(
            StockComparison comparison,
            StockBalances balances,
            StockViews views,
            ProductRepository products,
            AuditRecorder audit,
            Clock clock) {
        this.comparison = comparison;
        this.balances = balances;
        this.views = views;
        this.products = products;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Read-only. All queries see the same moment, so a posting that finishes meanwhile cannot look
     * like a discrepancy.
     */
    @PreAuthorize("hasAuthority('" + InventoryModule.STOCK_READ + "')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StockCheckReport check(AuthenticatedUser caller) {
        UUID organization = caller.organizationId();
        StockComparison.Counts counts = comparison.count(organization);
        List<StockComparison.Difference> found = counts.discrepancies() == 0
                ? List.of()
                : comparison.differences(organization, MAX_LISTED);
        StockViews.Names names = views.names(organization,
                found.stream().map(StockComparison.Difference::productId).collect(Collectors.toSet()),
                found.stream().map(StockComparison.Difference::warehouseId).collect(Collectors.toSet()));
        if (counts.discrepancies() > 0) {
            LOG.warn("Stock check of organization {}: {} of {} stock totals differ from the ledger",
                    organization, counts.discrepancies(), counts.stocks());
        }
        long reservationMismatches = balances.reservationMismatches(organization);
        if (reservationMismatches > 0) {
            LOG.warn("Stock check of organization {}: {} reserved totals differ from their reservations",
                    organization, reservationMismatches);
        }
        long holdMismatches = balances.holdMismatches(organization);
        if (holdMismatches > 0) {
            LOG.warn("Stock check of organization {}: {} held totals differ from their holds",
                    organization, holdMismatches);
        }
        return new StockCheckReport(clock.instant(), counts.stocks(), counts.discrepancies(), reservationMismatches,
                holdMismatches,
                MDC.get("correlationId"),
                found.stream().map(difference -> new StockDiscrepancy(
                        names.product(difference.productId()), names.warehouse(difference.warehouseId()),
                        difference.locationId(), difference.expected(), difference.recorded(),
                        difference.recorded().subtract(difference.expected()), names.baseUnit(difference.productId()),
                        difference.recordedAt(), difference.lastMovementAt(), difference.lastDocumentId())).toList());
    }

    /**
     * Sets one total to the sum of its movements. The caller names both numbers it saw: when either
     * has changed since, or the total is right by now, nothing happens and the answer is 409. So
     * sending a repair twice is harmless.
     */
    @PreAuthorize("hasAuthority('" + InventoryModule.STOCK_REPAIR + "')")
    @Transactional
    public void repair(AuthenticatedUser caller, RepairStockTotalRequest request) {
        UUID organization = caller.organizationId();
        Product product = products.findByIdAndOrganizationId(request.productId(), organization)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such product."));
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        UUID warehouse = request.warehouseId();
        UUID location = request.locationId();
        StockIdentity stock = new StockIdentity(organization, product.getId(), warehouse, location);
        balances.ensure(stock, now);
        BigDecimal recorded = balances.lock(stock);
        // Read after the lock. A posting that is not finished yet waits for this total and then adds
        // its own change to the repaired one.
        BigDecimal expected = comparison.ledgerTotal(stock);
        if (recorded.compareTo(expected) == 0) {
            throw conflict("This stock total already matches its movements.");
        }
        if (recorded.compareTo(request.recorded()) != 0 || expected.compareTo(request.expected()) != 0) {
            throw conflict("This stock changed since the check. Check again before repairing it.");
        }
        if (expected.signum() < 0) {
            throw conflict("The movements of " + product.getCode()
                    + " add up to less than zero, so repairing the total cannot fix this.");
        }
        balances.set(stock, expected, now);
        audit.record(caller, "inventory.stock-total.repaired", "product:" + product.getId(),
                "warehouse " + warehouse + (location == null ? "" : ", location " + location) + ": "
                        + plain(recorded) + " to " + plain(expected) + ". " + request.reason().strip());
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }

    private static String plain(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }
}
