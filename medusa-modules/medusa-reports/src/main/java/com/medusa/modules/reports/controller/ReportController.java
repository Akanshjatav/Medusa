package com.medusa.modules.reports.controller;

import static com.medusa.modules.reports.service.ReportService.shown;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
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
import com.medusa.modules.reports.service.Csv;
import com.medusa.modules.reports.service.ReportService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The reports, as JSON with the first 500 rows and totals over all, or as CSV with every row
 * (decision 60). Periods are dates in the organization's time zone, both ends included.
 */
@RestController
@RequestMapping("/api/v1/reports")
@RequiresActiveModule(ReportsModule.ID)
public class ReportController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ReportService reports;

    ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/stock")
    public StockReport stock(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) UUID warehouseId, @RequestParam(required = false) UUID productId) {
        StockReport report = reports.stock(user, warehouseId, productId);
        return new StockReport(shown(report.rows()), report.totalRows(), report.valued(), report.totals(),
                report.unpriced());
    }

    @GetMapping("/stock.csv")
    public ResponseEntity<String> stockCsv(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) UUID warehouseId, @RequestParam(required = false) UUID productId) {
        StockReport report = reports.stock(user, warehouseId, productId);
        Csv csv = new Csv().row(List.of("Product code", "Product", "Unit", "Warehouse code", "Warehouse", "On hand",
                "Reserved", "Inspection", "Blocked", "Available", "Currency", "Average price", "Value"));
        for (StockRow row : report.rows()) {
            List<Object> start = Arrays.asList(row.productCode(), row.productName(), row.unitCode(), row.warehouseCode(),
                    row.warehouseName(), row.onHand(), row.reserved(), row.inspection(), row.blocked(), row.available());
            if (row.values().isEmpty()) {
                csv.row(with(start, null, null, null));
            }
            for (Money value : row.values()) {
                csv.row(with(start, value.currency(), value.unitPrice(), value.value()));
            }
        }
        return download("stock-on-hand.csv", csv);
    }

    @GetMapping("/movements")
    public MovementReport movements(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID warehouseId, @RequestParam(required = false) UUID productId) {
        MovementReport report = reports.movements(user, from, to, warehouseId, productId);
        return new MovementReport(shown(report.rows()), report.totalRows(), report.totalIn(), report.totalOut());
    }

    @GetMapping("/movements.csv")
    public ResponseEntity<String> movementsCsv(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID warehouseId, @RequestParam(required = false) UUID productId) {
        MovementReport report = reports.movements(user, from, to, warehouseId, productId);
        Csv csv = new Csv().row(List.of("Posting date", "Posted at", "Kind", "Made by a module", "Reference",
                "Product code", "Product", "Unit", "Warehouse code", "Warehouse", "Quantity", "Balance after"));
        for (MovementRow row : report.rows()) {
            csv.row(Arrays.asList(row.postingDate(), row.postedAt(), row.kind(), row.madeByModule() ? "yes" : "no",
                    row.reference(), row.productCode(), row.productName(), row.unitCode(), row.warehouseCode(),
                    row.warehouseName(), row.quantity(), row.balanceAfter()));
        }
        return download("stock-movements-" + from + "-to-" + to + ".csv", csv);
    }

    @GetMapping("/purchases")
    @RequiresActiveModule("medusa-procurement")
    public SpendReport purchases(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID supplierId) {
        SpendReport report = reports.purchases(user, from, to, supplierId);
        return new SpendReport(shown(report.rows()), report.totalRows(), report.totals());
    }

    @GetMapping("/purchases.csv")
    @RequiresActiveModule("medusa-procurement")
    public ResponseEntity<String> purchasesCsv(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID supplierId) {
        SpendReport report = reports.purchases(user, from, to, supplierId);
        Csv csv = new Csv().row(List.of("Supplier code", "Supplier", "Currency", "Goods receipts", "Value received",
                "Lines without a price"));
        for (SpendRow row : report.rows()) {
            csv.row(Arrays.asList(row.supplierCode(), row.supplierName(), row.currency(), row.receipts(), row.value(),
                    row.unpricedLines()));
        }
        return download("purchase-spend-" + from + "-to-" + to + ".csv", csv);
    }

    @GetMapping("/sales")
    @RequiresActiveModule("medusa-sales")
    public SalesReport sales(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID customerId, @RequestParam(required = false) UUID productId,
            @RequestParam(defaultValue = "CUSTOMER") By by) {
        SalesReport report = reports.sales(user, from, to, customerId, productId, by == By.PRODUCT);
        return new SalesReport(report.by(), shown(report.rows()), report.totalRows());
    }

    @GetMapping("/sales.csv")
    @RequiresActiveModule("medusa-sales")
    public ResponseEntity<String> salesCsv(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID customerId, @RequestParam(required = false) UUID productId,
            @RequestParam(defaultValue = "CUSTOMER") By by) {
        SalesReport report = reports.sales(user, from, to, customerId, productId, by == By.PRODUCT);
        List<String> header = new ArrayList<>(List.of("Product code", "Product", "Unit", "Ordered", "Dispatched",
                "Returned"));
        if (by == By.CUSTOMER) {
            header.addAll(0, List.of("Customer code", "Customer"));
        }
        Csv csv = new Csv().row(header);
        for (SalesRow row : report.rows()) {
            List<Object> values = new ArrayList<>(Arrays.asList(row.productCode(), row.productName(), row.unitCode(),
                    row.ordered(), row.dispatched(), row.returned()));
            if (by == By.CUSTOMER) {
                values.addAll(0, Arrays.asList(row.customerCode(), row.customerName()));
            }
            csv.row(values);
        }
        return download("sales-by-" + by.name().toLowerCase() + "-" + from + "-to-" + to + ".csv", csv);
    }

    /** How the sales report is grouped. */
    public enum By {
        CUSTOMER, PRODUCT
    }

    private static List<Object> with(List<Object> start, Object... more) {
        List<Object> all = new ArrayList<>(start);
        all.addAll(Arrays.asList(more));
        return all;
    }

    private static ResponseEntity<String> download(String name, Csv csv) {
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(csv.toString());
    }
}
