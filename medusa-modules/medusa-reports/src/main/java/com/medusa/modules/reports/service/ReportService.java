package com.medusa.modules.reports.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.inventory.api.StockMovementLine;
import com.medusa.modules.inventory.api.StockPosition;
import com.medusa.modules.inventory.api.StockReports;
import com.medusa.modules.procurement.api.PurchaseReports;
import com.medusa.modules.procurement.api.ReceivedValue;
import com.medusa.modules.procurement.api.SupplierSpend;
import com.medusa.modules.reports.ReportsModule;
import com.medusa.modules.reports.dto.Money;
import com.medusa.modules.reports.dto.MovementReport;
import com.medusa.modules.reports.dto.MovementRow;
import com.medusa.modules.reports.dto.SalesReport;
import com.medusa.modules.reports.dto.SalesRow;
import com.medusa.modules.reports.dto.SpendReport;
import com.medusa.modules.reports.dto.SpendRow;
import com.medusa.modules.reports.dto.StockReport;
import com.medusa.modules.reports.dto.StockRow;
import com.medusa.modules.sales.api.SalesQuantity;
import com.medusa.modules.sales.api.SalesReports;
import com.medusa.modules.supplier.api.SupplierLookup;
import com.medusa.modules.supplier.api.SupplierSummary;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseSummary;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Builds the reports (decision 60). Each report reads at most {@link #MOST} rows and refuses more,
 * so the totals always cover everything; the screen gets the first {@link #SHOWN}, the CSV all.
 */
@Service
public class ReportService {

    public static final int SHOWN = 500;
    public static final int MOST = 50_000;

    private static final String PROCUREMENT = "medusa-procurement";
    private static final String SUPPLIER = "medusa-supplier";
    private static final String SALES = "medusa-sales";
    private static final int CHUNK = 500;

    private final StockReports stock;
    private final ProductLookup products;
    private final WarehouseLookup warehouses;
    private final ObjectProvider<PurchaseReports> purchases;
    private final ObjectProvider<SupplierLookup> suppliers;
    private final ObjectProvider<SalesReports> sales;
    private final ModuleStatus modules;

    ReportService(StockReports stock, ProductLookup products, WarehouseLookup warehouses,
            ObjectProvider<PurchaseReports> purchases, ObjectProvider<SupplierLookup> suppliers,
            ObjectProvider<SalesReports> sales, ModuleStatus modules) {
        this.stock = stock;
        this.products = products;
        this.warehouses = warehouses;
        this.purchases = purchases;
        this.suppliers = suppliers;
        this.sales = sales;
        this.modules = modules;
    }

    /** Stock on hand now, valued at the average price paid when Procurement is on. All rows. */
    @PreAuthorize("hasAuthority('" + ReportsModule.STOCK + "')")
    public StockReport stock(AuthenticatedUser caller, UUID warehouseId, UUID productId) {
        UUID organization = caller.organizationId();
        List<StockPosition> positions = bounded(stock.stock(organization, warehouseId, productId, MOST + 1));
        PurchaseReports prices = available(PROCUREMENT, purchases);
        Map<UUID, Map<String, BigDecimal>> averages = prices == null ? Map.of()
                : averagePrices(organization, prices, positions.stream().map(StockPosition::productId).distinct().toList());
        Function<UUID, Optional<WarehouseSummary>> warehouse = cached(id -> warehouses.find(organization, id));
        Map<String, BigDecimal> totals = new TreeMap<>();
        int unpriced = 0;
        List<StockRow> rows = new ArrayList<>(positions.size());
        for (StockPosition position : positions) {
            List<Money> values = new ArrayList<>();
            averages.getOrDefault(position.productId(), Map.of()).forEach((currency, price) -> {
                BigDecimal value = position.onHand().multiply(price).setScale(2, RoundingMode.HALF_UP);
                values.add(new Money(currency, price.setScale(4, RoundingMode.HALF_UP), value));
                totals.merge(currency, value, BigDecimal::add);
            });
            if (values.isEmpty()) {
                unpriced++;
            }
            Optional<WarehouseSummary> place = warehouse.apply(position.warehouseId());
            BigDecimal available = position.onHand().subtract(position.reserved()).subtract(position.inspection())
                    .subtract(position.blocked());
            rows.add(new StockRow(position.productId(), position.productCode(), position.productName(),
                    position.unitCode(), position.warehouseId(), place.map(WarehouseSummary::code).orElse(null),
                    place.map(WarehouseSummary::name).orElse(null), position.onHand(), position.reserved(),
                    position.inspection(), position.blocked(), available, List.copyOf(values)));
        }
        return new StockReport(rows, rows.size(), prices != null, money(totals), unpriced);
    }

    /** Posted stock movements in the period, with the balance after each. All rows. */
    @PreAuthorize("hasAuthority('" + ReportsModule.STOCK + "')")
    public MovementReport movements(AuthenticatedUser caller, LocalDate from, LocalDate to, UUID warehouseId,
            UUID productId) {
        period(from, to);
        UUID organization = caller.organizationId();
        // Counting is cheap; working out every balance of a report that is refused anyway is not.
        if (stock.countMovements(organization, from, to, warehouseId, productId, MOST + 1) > MOST) {
            throw tooMany();
        }
        List<StockMovementLine> lines = bounded(stock.movements(organization, from, to, warehouseId, productId, MOST + 1));
        Function<UUID, Optional<WarehouseSummary>> warehouse = cached(id -> warehouses.find(organization, id));
        BigDecimal in = BigDecimal.ZERO;
        BigDecimal out = BigDecimal.ZERO;
        List<MovementRow> rows = new ArrayList<>(lines.size());
        for (StockMovementLine line : lines) {
            if (line.quantity().signum() > 0) {
                in = in.add(line.quantity());
            } else {
                out = out.subtract(line.quantity());
            }
            Optional<WarehouseSummary> place = warehouse.apply(line.warehouseId());
            rows.add(new MovementRow(line.postingDate(), line.postedAt(), line.documentId(), kind(line),
                    line.madeByModule(), line.reference(), line.productId(), line.productCode(), line.productName(),
                    line.unitCode(), line.warehouseId(), place.map(WarehouseSummary::code).orElse(null),
                    place.map(WarehouseSummary::name).orElse(null), line.quantity(), line.balanceAfter()));
        }
        return productId == null ? new MovementReport(rows, rows.size(), null, null)
                : new MovementReport(rows, rows.size(), in, out);
    }

    /** Goods received per supplier and currency in the period. Needs Procurement. All rows. */
    @PreAuthorize("hasAuthority('" + ReportsModule.PURCHASES + "')")
    public SpendReport purchases(AuthenticatedUser caller, LocalDate from, LocalDate to, UUID supplierId) {
        period(from, to);
        PurchaseReports reports = required(PROCUREMENT, "Procurement", purchases);
        UUID organization = caller.organizationId();
        List<SupplierSpend> spend = bounded(reports.spend(organization, from, to, supplierId, MOST + 1));
        SupplierLookup lookup = available(SUPPLIER, suppliers);
        // One query for all the suppliers, not one per row.
        Map<UUID, SupplierSummary> known = new HashMap<>();
        if (lookup != null) {
            lookup.findAll(organization, spend.stream().map(SupplierSpend::supplierId).toList())
                    .forEach(summary -> known.put(summary.id(), summary));
        }
        Function<UUID, Optional<SupplierSummary>> supplier = id -> Optional.ofNullable(known.get(id));
        Map<String, BigDecimal> totals = new TreeMap<>();
        List<SpendRow> rows = new ArrayList<>(spend.size());
        for (SupplierSpend line : spend) {
            Optional<SupplierSummary> found = supplier.apply(line.supplierId());
            BigDecimal value = line.value().setScale(2, RoundingMode.HALF_UP);
            totals.merge(line.currency(), value, BigDecimal::add);
            rows.add(new SpendRow(line.supplierId(), found.map(SupplierSummary::code).orElse(null),
                    found.map(SupplierSummary::name).orElse(null), line.currency(), line.receipts(), value,
                    line.unpricedLines()));
        }
        rows.sort((a, b) -> compare(a.supplierCode(), b.supplierCode()) != 0 ? compare(a.supplierCode(), b.supplierCode())
                : a.currency().compareTo(b.currency()));
        return new SpendReport(rows, rows.size(), money(totals));
    }

    /** Ordered, dispatched and returned quantities in the period, by customer or product. Needs Sales. */
    @PreAuthorize("hasAuthority('" + ReportsModule.SALES + "')")
    public SalesReport sales(AuthenticatedUser caller, LocalDate from, LocalDate to, UUID customerId, UUID productId,
            boolean byProduct) {
        period(from, to);
        SalesReports reports = required(SALES, "Sales", sales);
        UUID organization = caller.organizationId();
        List<SalesQuantity> quantities = bounded(
                reports.quantities(organization, from, to, customerId, productId, MOST + 1));
        Map<UUID, ProductSummary> known = products(organization,
                quantities.stream().map(SalesQuantity::productId).distinct().toList());
        List<SalesRow> rows = new ArrayList<>();
        if (byProduct) {
            Map<UUID, BigDecimal[]> sums = new LinkedHashMap<>();
            for (SalesQuantity line : quantities) {
                BigDecimal[] sum = sums.computeIfAbsent(line.productId(),
                        id -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
                sum[0] = sum[0].add(line.ordered());
                sum[1] = sum[1].add(line.dispatched());
                sum[2] = sum[2].add(line.returned());
            }
            sums.forEach((product, sum) -> rows.add(row(null, null, null, product, known.get(product), sum[0], sum[1],
                    sum[2])));
            rows.sort((a, b) -> compare(a.productCode(), b.productCode()));
        } else {
            for (SalesQuantity line : quantities) {
                rows.add(row(line.customerId(), line.customerCode(), line.customerName(), line.productId(),
                        known.get(line.productId()), line.ordered(), line.dispatched(), line.returned()));
            }
            rows.sort((a, b) -> compare(a.customerCode(), b.customerCode()) != 0
                    ? compare(a.customerCode(), b.customerCode()) : compare(a.productCode(), b.productCode()));
        }
        return new SalesReport(byProduct ? "PRODUCT" : "CUSTOMER", rows, rows.size());
    }

    /** The first rows, for the screen. */
    public static <T> List<T> shown(List<T> rows) {
        return rows.size() <= SHOWN ? rows : List.copyOf(rows.subList(0, SHOWN));
    }

    private static SalesRow row(UUID customerId, String customerCode, String customerName, UUID productId,
            ProductSummary product, BigDecimal ordered, BigDecimal dispatched, BigDecimal returned) {
        String unit = product == null || product.units().isEmpty() ? null : product.units().getFirst().code();
        return new SalesRow(customerId, customerCode, customerName, productId, product == null ? null : product.code(),
                product == null ? null : product.name(), unit, ordered, dispatched, returned);
    }

    /**
     * Average price per base unit and currency of each product: everything received on priced order
     * lines, weighted by quantity.
     */
    private Map<UUID, Map<String, BigDecimal>> averagePrices(UUID organization, PurchaseReports prices,
            List<UUID> productIds) {
        Map<UUID, ProductSummary> known = products(organization, productIds);
        Map<UUID, Map<String, BigDecimal[]>> sums = new HashMap<>();
        for (List<UUID> chunk : chunks(productIds)) {
            for (ReceivedValue received : prices.received(organization, chunk)) {
                ProductSummary product = known.get(received.productId());
                Optional<ProductUnitSummary> unit = product == null ? Optional.empty() : product.unit(received.unitId());
                if (unit.isEmpty() || received.quantity().signum() <= 0) {
                    continue;
                }
                BigDecimal[] sum = sums.computeIfAbsent(received.productId(), id -> new TreeMap<>())
                        .computeIfAbsent(received.currency(), currency -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                sum[0] = sum[0].add(received.quantity().multiply(unit.get().factor()));
                sum[1] = sum[1].add(received.value());
            }
        }
        Map<UUID, Map<String, BigDecimal>> averages = new HashMap<>();
        sums.forEach((product, byCurrency) -> {
            Map<String, BigDecimal> averageOf = new TreeMap<>();
            byCurrency.forEach((currency, sum) -> averageOf.put(currency, sum[1].divide(sum[0], MathContext.DECIMAL64)));
            averages.put(product, averageOf);
        });
        return averages;
    }

    private Map<UUID, ProductSummary> products(UUID organization, List<UUID> productIds) {
        Map<UUID, ProductSummary> found = new HashMap<>();
        for (List<UUID> chunk : chunks(productIds)) {
            products.findAll(organization, chunk).forEach(product -> found.put(product.id(), product));
        }
        return found;
    }

    private static List<List<UUID>> chunks(Collection<UUID> ids) {
        List<UUID> all = List.copyOf(ids);
        List<List<UUID>> chunks = new ArrayList<>();
        for (int start = 0; start < all.size(); start += CHUNK) {
            chunks.add(all.subList(start, Math.min(all.size(), start + CHUNK)));
        }
        return chunks;
    }

    private static String kind(StockMovementLine line) {
        String type = switch (line.documentType()) {
            case "RECEIPT" -> "Receipt";
            case "ISSUE" -> "Issue";
            case "ADJUSTMENT" -> "Adjustment";
            default -> line.documentType();
        };
        return line.reversal() ? type + " reversal" : type;
    }

    private static List<Money> money(Map<String, BigDecimal> totals) {
        return totals.entrySet().stream().map(entry -> new Money(entry.getKey(), null, entry.getValue())).toList();
    }

    private static int compare(String a, String b) {
        return a == null ? (b == null ? 0 : 1) : b == null ? -1 : a.compareTo(b);
    }

    private static <T> Function<UUID, Optional<T>> cached(Function<UUID, Optional<T>> find) {
        Map<UUID, Optional<T>> seen = new HashMap<>();
        return id -> seen.computeIfAbsent(id, find);
    }

    private <T> T available(String moduleId, ObjectProvider<T> provider) {
        return modules.isActive(moduleId) ? provider.getIfAvailable() : null;
    }

    private <T> T required(String moduleId, String name, ObjectProvider<T> provider) {
        T found = available(moduleId, provider);
        if (found == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This report needs the " + name + " module, which is switched off.");
        }
        return found;
    }

    private static <T> List<T> bounded(List<T> rows) {
        if (rows.size() > MOST) {
            throw tooMany();
        }
        return rows;
    }

    private static ResponseStatusException tooMany() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                "The report has more than 50,000 rows. Narrow it down with the filters.");
    }

    private static void period(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The end date is before the start date.");
        }
        if (!to.isBefore(from.plusYears(1))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Choose a period of at most one year.");
        }
    }
}
