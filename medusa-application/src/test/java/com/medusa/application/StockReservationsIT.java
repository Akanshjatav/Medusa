package com.medusa.application;

import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.AvailableStock;
import com.medusa.modules.inventory.api.IssuedStock;
import com.medusa.modules.inventory.api.ReservationLine;
import com.medusa.modules.inventory.api.ReservedIssueLine;
import com.medusa.modules.inventory.api.ReservedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockCommandRefusedException.Reason;
import com.medusa.modules.inventory.api.StockIssue;
import com.medusa.modules.inventory.api.StockReceipt;
import com.medusa.modules.inventory.api.StockReceiptLine;
import com.medusa.modules.inventory.api.StockReceiving;
import com.medusa.modules.inventory.api.StockReservationRequest;
import com.medusa.modules.inventory.api.StockReservations;
import java.math.BigDecimal;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Stock reservations that other modules make and issue from (V2 Phase 8, decision 38). */
@Testcontainers(disabledWithoutDocker = true)
class StockReservationsIT {

    private static final String API = "/api/v1/inventory/";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static AuthenticatedUser caller;
    private static StockReservations reservations;
    private static StockReceiving receiving;
    private static TransactionTemplate transaction;

    private UUID warehouse;
    private UUID other;
    private UUID pcs;
    private UUID box;
    private UUID hammer;

    record Caller(UUID id, String username, UUID organizationId) implements AuthenticatedUser {
    }

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory")) {
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                    .statusCode()).isEqualTo(200);
        }
        caller = jdbc.sql("select u.id, u.username, o.organization_id from users u join user_organizations o on o.user_id = u.id where u.username = 'admin'")
                .query(Caller.class).single();
        reservations = app.getBean(StockReservations.class);
        receiving = app.getBean(StockReceiving.class);
        transaction = app.getBean(TransactionTemplate.class);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void stock() throws Exception {
        jdbc.sql("""
                truncate inventory_stock_commands, inventory_stock_movements, inventory_stock_balances,
                    inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds, inventory_stock_document_lines, inventory_stock_documents,
                    inventory_product_units, inventory_products, inventory_categories, inventory_units,
                    warehouse_warehouses""").update();
        warehouse = created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main"));
        other = created("/api/v1/warehouse/warehouses", Map.of("code", "EAST", "name", "East"));
        pcs = created(API + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0));
        box = created(API + "units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0));
        hammer = created(API + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12))));
        inTransaction(() -> receiving.receive(caller, new StockReceipt("test.receipt:" + UUID.randomUUID(), warehouse,
                null, null, List.of(new StockReceiptLine(hammer, pcs, new BigDecimal("30"))))));
    }

    @Test
    void reservingSetsAsideStockAndRepeatingChangesNothing() throws Exception {
        List<ReservedStock> made = reserve(false, line("sales.order-line:a", box, "2"));
        assertThat(made).singleElement().satisfies(result -> {
            assertThat(result.requested()).isEqualByComparingTo("24");
            assertThat(result.reserved()).isEqualByComparingTo("24");
        });
        reserve(false, line("sales.order-line:a", pcs, "24"));
        assertAvailability("30", "24", "6");

        reserve(false, line("sales.order-line:a", pcs, "10"));
        assertAvailability("30", "10", "20");
        assertThat(reservations.reservations(caller, List.of("sales.order-line:a", "sales.order-line:none")))
                .singleElement().satisfies(held -> assertThat(held.reserved()).isEqualByComparingTo("10"));

        inTransaction(() -> {
            reservations.release(caller, List.of("sales.order-line:a", "sales.order-line:none"));
            return null;
        });
        inTransaction(() -> {
            reservations.release(caller, List.of("sales.order-line:a"));
            return null;
        });
        assertAvailability("30", "0", "30");
        assertThat(count("inventory_stock_reservations")).isZero();
        assertThat(mismatches()).isZero();
    }

    @Test
    void aShortLineIsRefusedOrPartlyReserved() throws Exception {
        reserve(false, line("sales.order-line:a", pcs, "20"));
        assertThatThrownBy(() -> reserve(false, line("sales.order-line:b", pcs, "5"), line("sales.order-line:c", pcs, "6")))
                .isInstanceOfSatisfying(StockCommandRefusedException.class, refused -> {
                    assertThat(refused.reason()).isEqualTo(Reason.NOT_ENOUGH_STOCK);
                    assertThat(refused.getMessage()).contains("HAM", "6 wanted, 5 available");
                });
        assertAvailability("30", "20", "10");

        List<ReservedStock> partly = reserve(true, line("sales.order-line:b", pcs, "6"), line("sales.order-line:c", pcs, "6"));
        assertThat(partly).extracting(ReservedStock::reserved)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("6"), new BigDecimal("4"));
        assertAvailability("30", "30", "0");

        // The holder's own stock counts as free for it.
        reserve(false, line("sales.order-line:a", pcs, "20"));
        assertThat(mismatches()).isZero();
    }

    @Test
    void reservedStockCannotLeaveThroughAPlainIssue() throws Exception {
        reserve(false, line("sales.order-line:a", pcs, "25"));
        HttpResponse<String> refused = issueByHand("6");
        assertThat(refused.statusCode()).as(refused.body()).isEqualTo(422);
        assertThat(json(refused).get("detail").asString()).contains("25 of 30 are reserved");
        assertThat(issueByHand("5").statusCode()).isEqualTo(201);
        assertAvailability("25", "25", "0");
    }

    @Test
    void anIssueTakesReservedStockOnceAndARepeatReturnsTheFirst() throws Exception {
        reserve(false, line("sales.order-line:a", box, "2"), line("sales.order-line:b", pcs, "3"));
        StockIssue issue = new StockIssue("sales.dispatch:" + UUID.randomUUID(), warehouse, "DS-1", null,
                List.of(new ReservedIssueLine("sales.order-line:a", box, BigDecimal.ONE),
                        new ReservedIssueLine("sales.order-line:b", pcs, new BigDecimal("3"))));
        IssuedStock first = inTransaction(() -> reservations.issue(caller, issue));
        IssuedStock again = inTransaction(() -> reservations.issue(caller, issue));
        assertThat(again).isEqualTo(first);
        assertAvailability("15", "12", "3");
        assertThat(reservations.reservations(caller, List.of("sales.order-line:a", "sales.order-line:b")))
                .singleElement().satisfies(held -> {
                    assertThat(held.holder()).isEqualTo("sales.order-line:a");
                    assertThat(held.reserved()).isEqualByComparingTo("12");
                });
        assertThat(count("inventory_stock_documents")).isEqualTo(2);

        StockIssue changed = new StockIssue(issue.key(), warehouse, "DS-1", null,
                List.of(new ReservedIssueLine("sales.order-line:a", pcs, BigDecimal.ONE)));
        assertRefused(changed, Reason.KEY_REUSED);
        assertRefused(new StockIssue("sales.dispatch:" + UUID.randomUUID(), warehouse, null, null,
                List.of(new ReservedIssueLine("sales.order-line:a", pcs, new BigDecimal("13")))), Reason.NOT_ALLOWED);
        assertRefused(new StockIssue("sales.dispatch:" + UUID.randomUUID(), warehouse, null, null,
                List.of(new ReservedIssueLine("sales.order-line:b", pcs, BigDecimal.ONE))), Reason.NOT_ALLOWED);
        assertRefused(new StockIssue("sales.dispatch:" + UUID.randomUUID(), other, null, null,
                List.of(new ReservedIssueLine("sales.order-line:a", pcs, BigDecimal.ONE))), Reason.NOT_ALLOWED);
        assertAvailability("15", "12", "3");
        assertThat(count("inventory_stock_documents")).isEqualTo(2);
        assertThat(mismatches()).isZero();
    }

    @Test
    void nothingIsReservedOrIssuedWhenTheCallersTransactionRollsBack() {
        transaction.executeWithoutResult(status -> {
            reservations.reserve(caller, new StockReservationRequest(warehouse, false,
                    List.of(line("sales.order-line:a", pcs, "10"))));
            status.setRollbackOnly();
        });
        assertAvailability("30", "0", "30");
        assertThat(count("inventory_stock_reservations")).isZero();

        reserve(false, line("sales.order-line:a", pcs, "10"));
        StockIssue issue = new StockIssue("sales.dispatch:" + UUID.randomUUID(), warehouse, null, null,
                List.of(new ReservedIssueLine("sales.order-line:a", pcs, new BigDecimal("10"))));
        transaction.executeWithoutResult(status -> {
            reservations.issue(caller, issue);
            status.setRollbackOnly();
        });
        assertAvailability("30", "10", "20");
        inTransaction(() -> reservations.issue(caller, issue));
        assertAvailability("20", "0", "20");
    }

    @Test
    void refusedRequestsChangeNothingAndOtherOrganizationsSeeNothing() throws Exception {
        assertThatThrownBy(() -> reserve(false, line("sales.order-line:a", pcs, "1.5")))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(Reason.NOT_ALLOWED));
        assertThatThrownBy(() -> reserve(false, line("sales.order-line:a", pcs, "1"), line("sales.order-line:a", pcs, "2")))
                .isInstanceOf(StockCommandRefusedException.class);
        assertThatThrownBy(() -> reserve(false, line("short", pcs, "1"))).isInstanceOf(IllegalArgumentException.class);
        reserve(false, line("sales.order-line:a", pcs, "1"));
        assertThatThrownBy(() -> inTransaction(() -> reservations.reserve(caller, new StockReservationRequest(other,
                false, List.of(line("sales.order-line:a", pcs, "1"))))))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        refused -> assertThat(refused.getMessage()).contains("another product or warehouse"));
        assertThatThrownBy(() -> reservations.reserve(caller, new StockReservationRequest(warehouse, false,
                List.of(line("sales.order-line:b", pcs, "1")))))
                .isInstanceOf(org.springframework.transaction.TransactionException.class);
        assertAvailability("30", "1", "29");

        Caller stranger = new Caller(caller.id(), caller.username(), UUID.randomUUID());
        assertThat(reservations.availability(stranger, warehouse, List.of(hammer))).isEmpty();
        assertThat(reservations.reservations(stranger, List.of("sales.order-line:a"))).isEmpty();
        inTransaction(() -> {
            reservations.release(stranger, List.of("sales.order-line:a"));
            return null;
        });
        assertAvailability("30", "1", "29");
    }

    @Test
    void concurrentReservationsNeverOversell() throws Exception {
        List<Callable<Boolean>> attempts = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            String holder = "sales.order-line:" + i;
            attempts.add(() -> {
                try {
                    reserve(false, line(holder, pcs, "4"));
                    return true;
                } catch (StockCommandRefusedException refused) {
                    return false;
                }
            });
        }
        long granted = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(12)) {
            for (Future<Boolean> result : pool.invokeAll(attempts)) {
                granted += result.get() ? 1 : 0;
            }
        }
        assertThat(granted).isEqualTo(7);
        assertAvailability("30", "28", "2");
        assertThat(mismatches()).isZero();
    }

    private List<ReservedStock> reserve(boolean partial, ReservationLine... lines) {
        return inTransaction(() -> reservations.reserve(caller,
                new StockReservationRequest(warehouse, partial, List.of(lines))));
    }

    private ReservationLine line(String holder, UUID unit, String quantity) {
        return new ReservationLine(holder, hammer, unit, new BigDecimal(quantity));
    }

    private void assertRefused(StockIssue issue, Reason reason) {
        assertThatThrownBy(() -> inTransaction(() -> reservations.issue(caller, issue)))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(reason));
    }

    private void assertAvailability(String onHand, String reserved, String available) {
        AvailableStock stock = reservations.availability(caller, warehouse, List.of(hammer)).getFirst();
        assertThat(stock.onHand()).isEqualByComparingTo(onHand);
        assertThat(stock.reserved()).isEqualByComparingTo(reserved);
        assertThat(stock.available()).isEqualByComparingTo(available);
    }

    private HttpResponse<String> issueByHand(String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", warehouse, "lines",
                List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", quantity)));
        return TestApi.send(TestApi.request(app, API + "issues")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body))));
    }

    private static long mismatches() throws Exception {
        HttpResponse<String> report = call(app, "GET", API + "reconciliation", admin, null);
        assertThat(report.statusCode()).as(report.body()).isEqualTo(200);
        return json(report).get("reservationDiscrepancies").asLong();
    }

    private static <T> T inTransaction(java.util.function.Supplier<T> work) {
        return transaction.execute(status -> work.get());
    }

    private static long count(String table) {
        return jdbc.sql("select count(*) from " + table).query(Long.class).single();
    }

    private static UUID created(String path, Map<String, Object> body) throws Exception {
        HttpResponse<String> response = call(app, "POST", path, admin, body);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return UUID.fromString(json(response).get("id").asString());
    }
}
