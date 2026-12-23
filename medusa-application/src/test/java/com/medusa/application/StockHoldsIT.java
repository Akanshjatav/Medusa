package com.medusa.application;

import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.AvailableStock;
import com.medusa.modules.inventory.api.HeldIssueLine;
import com.medusa.modules.inventory.api.HeldStock;
import com.medusa.modules.inventory.api.HoldLine;
import com.medusa.modules.inventory.api.HoldState;
import com.medusa.modules.inventory.api.IssuedStock;
import com.medusa.modules.inventory.api.ReservationLine;
import com.medusa.modules.inventory.api.ReservedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockCommandRefusedException.Reason;
import com.medusa.modules.inventory.api.StockHoldRequest;
import com.medusa.modules.inventory.api.StockHolds;
import com.medusa.modules.inventory.api.StockReceipt;
import com.medusa.modules.inventory.api.StockReceiptLine;
import com.medusa.modules.inventory.api.StockReceiving;
import com.medusa.modules.inventory.api.StockReservationRequest;
import com.medusa.modules.inventory.api.StockReservations;
import com.medusa.modules.inventory.api.StockScrap;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Stock held for inspection or blocked, for other modules (V2 Phase 9, decision 44). */
@Testcontainers(disabledWithoutDocker = true)
class StockHoldsIT {

    private static final String API = "/api/v1/inventory/";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static AuthenticatedUser caller;
    private static StockHolds holds;
    private static StockReservations reservations;
    private static StockReceiving receiving;
    private static TransactionTemplate transaction;

    private UUID warehouse;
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
        holds = app.getBean(StockHolds.class);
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
                    inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, warehouse_warehouses""").update();
        warehouse = created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main"));
        pcs = created(API + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0));
        box = created(API + "units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0));
        hammer = created(API + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12))));
        inTransaction(() -> receiving.receive(caller, new StockReceipt("test.receipt:" + UUID.randomUUID(), warehouse,
                null, null, List.of(new StockReceiptLine(hammer, pcs, new BigDecimal("30"))))));
    }

    @Test
    void holdingSetsStockAsideAndRepeatingChangesNothing() throws Exception {
        List<HeldStock> made = hold(HoldState.INSPECTION, false, line("quality.inspection:a", pcs, "5"));
        assertThat(made).singleElement().satisfies(result -> {
            assertThat(result.state()).isEqualTo(HoldState.INSPECTION);
            assertThat(result.held()).isEqualByComparingTo("5");
        });
        hold(HoldState.INSPECTION, false, line("quality.inspection:a", pcs, "5"));
        assertAvailability("5", "0", "25");
        assertThat(count("inventory_stock_hold_changes")).isOne();
        assertLevel("5", "0", "25");

        // The same holder moves on to blocked; then gives it all back, twice.
        hold(HoldState.BLOCKED, false, line("quality.inspection:a", box, "1"));
        assertAvailability("0", "12", "18");
        inTransaction(() -> {
            holds.release(caller, List.of("quality.inspection:a", "quality.inspection:none"), "Passed");
            return null;
        });
        inTransaction(() -> {
            holds.release(caller, List.of("quality.inspection:a"), null);
            return null;
        });
        assertAvailability("0", "0", "30");
        assertThat(count("inventory_stock_holds")).isZero();
        assertThat(jdbc.sql("""
                select string_agg(action || ' ' || coalesce(state_before, '-') || '>' || coalesce(state_after, '-')
                    || ' ' || quantity_after::int, ', ' order by created_at, quantity_after desc)
                from inventory_stock_hold_changes""").query(String.class).single())
                .isEqualTo("HOLD ->INSPECTION 5, HOLD INSPECTION>BLOCKED 12, RELEASE BLOCKED>- 0");
        assertThat(jdbc.sql("select note from inventory_stock_hold_changes where action = 'RELEASE'")
                .query(String.class).single()).isEqualTo("Passed");
        assertThat(discrepancies()).isZero();
    }

    @Test
    void heldStockCannotBeReservedIssuedOrHeldAgain() throws Exception {
        hold(HoldState.BLOCKED, false, line("quality.recall:a", pcs, "25"));
        assertThatThrownBy(() -> inTransaction(() -> reservations.reserve(caller, new StockReservationRequest(warehouse,
                false, List.of(new ReservationLine("sales.order-line:a", hammer, pcs, new BigDecimal("10")))))))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(Reason.NOT_ENOUGH_STOCK));
        List<ReservedStock> partly = inTransaction(() -> reservations.reserve(caller, new StockReservationRequest(
                warehouse, true, List.of(new ReservationLine("sales.order-line:a", hammer, pcs, BigDecimal.TEN)))));
        assertThat(partly.getFirst().reserved()).isEqualByComparingTo("5");

        HttpResponse<String> refused = issueByHand("1");
        assertThat(refused.statusCode()).as(refused.body()).isEqualTo(422);
        assertThat(json(refused).get("detail").asString()).contains("30 of 30 are reserved or held");

        // Neither more than is free, nor stock reserved by others.
        assertThatThrownBy(() -> hold(HoldState.INSPECTION, false, line("quality.inspection:b", pcs, "1")))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        problem -> assertThat(problem.reason()).isEqualTo(Reason.NOT_ENOUGH_STOCK));
        inTransaction(() -> {
            reservations.release(caller, List.of("sales.order-line:a"));
            return null;
        });
        List<HeldStock> some = hold(HoldState.INSPECTION, true, line("quality.inspection:b", pcs, "8"));
        assertThat(some.getFirst().held()).isEqualByComparingTo("5");
        assertAvailability("5", "25", "0");
        assertThat(discrepancies()).isZero();
    }

    @Test
    void scrappingIssuesHeldStockOnce() throws Exception {
        hold(HoldState.INSPECTION, false, line("quality.inspection:a", pcs, "6"));
        StockScrap scrap = new StockScrap("quality.scrap:a", warehouse, "QI-1", "Broken handles",
                List.of(new HeldIssueLine("quality.inspection:a", pcs, new BigDecimal("4"))));
        IssuedStock first = inTransaction(() -> holds.scrap(caller, scrap));
        IssuedStock again = inTransaction(() -> holds.scrap(caller, new StockScrap("quality.scrap:a", warehouse,
                "QI-1", "Broken handles", List.of(new HeldIssueLine("quality.inspection:a", pcs,
                        new BigDecimal("4.00"))))));
        assertThat(again.documentId()).isEqualTo(first.documentId());
        assertAvailability("2", "0", "24");
        assertThat(holds.holds(caller, List.of("quality.inspection:a"))).singleElement()
                .satisfies(held -> assertThat(held.held()).isEqualByComparingTo("2"));
        assertThat(jdbc.sql("select made_by_module from inventory_stock_documents where id = :id")
                .param("id", first.documentId()).query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("select stock_document_id from inventory_stock_hold_changes where action = 'SCRAP'")
                .query(UUID.class).single()).isEqualTo(first.documentId());

        assertRefused(new StockScrap("quality.scrap:a", warehouse, "QI-1", "Broken handles",
                List.of(new HeldIssueLine("quality.inspection:a", pcs, BigDecimal.ONE))), Reason.KEY_REUSED);
        assertRefused(new StockScrap("quality.scrap:b", warehouse, null, null,
                List.of(new HeldIssueLine("quality.inspection:a", pcs, new BigDecimal("3")))), Reason.NOT_ALLOWED);
        assertRefused(new StockScrap("quality.scrap:c", warehouse, null, null,
                List.of(new HeldIssueLine("quality.inspection:none", pcs, BigDecimal.ONE))), Reason.NOT_ALLOWED);
        assertAvailability("2", "0", "24");
        assertThat(count("inventory_stock_documents")).isEqualTo(2);

        // Scrapping the rest ends the hold.
        inTransaction(() -> holds.scrap(caller, new StockScrap("quality.scrap:d", warehouse, null, null,
                List.of(new HeldIssueLine("quality.inspection:a", pcs, new BigDecimal("2"))))));
        assertAvailability("0", "0", "24");
        assertThat(count("inventory_stock_holds")).isZero();
        assertThat(discrepancies()).isZero();
        assertThat(json(call(app, "GET", API + "reconciliation", admin, null)).get("totalDiscrepancies").asLong())
                .isZero();
    }

    @Test
    void holdingAtOnceNeverHoldsMoreThanIsOnHand() throws Exception {
        List<Callable<String>> attempts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String holder = "quality.recall:" + i;
            attempts.add(() -> {
                try {
                    hold(HoldState.BLOCKED, false, line(holder, pcs, "10"));
                    return "held";
                } catch (StockCommandRefusedException refused) {
                    return refused.reason().name();
                }
            });
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<String> answers = new ArrayList<>();
        try {
            for (Future<String> answer : pool.invokeAll(attempts)) {
                answers.add(answer.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(answers).filteredOn("held"::equals).hasSize(3);
        assertThat(answers).filteredOn("NOT_ENOUGH_STOCK"::equals).hasSize(5);
        assertAvailability("0", "30", "0");
        assertThat(discrepancies()).isZero();
    }

    @Test
    void theHistoryCannotBeChangedAndOtherOrganizationsSeeNothing() throws Exception {
        hold(HoldState.INSPECTION, false, line("quality.inspection:a", pcs, "5"));
        assertThatThrownBy(() -> jdbc.sql("update inventory_stock_hold_changes set note = 'changed'").update())
                .hasMessageContaining("cannot be changed or deleted");
        assertThatThrownBy(() -> jdbc.sql("delete from inventory_stock_hold_changes").update())
                .hasMessageContaining("cannot be changed or deleted");

        UUID otherOrganization = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", otherOrganization).param("code", "other-" + otherOrganization.toString().substring(0, 8))
                .update();
        AuthenticatedUser stranger = new Caller(caller.id(), caller.username(), otherOrganization);
        assertThat(holds.holds(stranger, List.of("quality.inspection:a"))).isEmpty();
        assertThatThrownBy(() -> inTransaction(() -> holds.hold(stranger, new StockHoldRequest(warehouse,
                HoldState.BLOCKED, false, null, null, List.of(line("quality.recall:x", pcs, "1"))))))
                .isInstanceOf(StockCommandRefusedException.class);
        assertAvailability("5", "0", "25");
    }

    private List<HeldStock> hold(HoldState state, boolean partial, HoldLine... lines) {
        return inTransaction(() -> holds.hold(caller,
                new StockHoldRequest(warehouse, state, partial, "QI-1", null, List.of(lines))));
    }

    private HoldLine line(String holder, UUID unit, String quantity) {
        return new HoldLine(holder, hammer, unit, new BigDecimal(quantity));
    }

    private void assertRefused(StockScrap scrap, Reason reason) {
        assertThatThrownBy(() -> inTransaction(() -> holds.scrap(caller, scrap)))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(reason));
    }

    private void assertAvailability(String inspection, String blocked, String available) {
        AvailableStock stock = reservations.availability(caller, warehouse, List.of(hammer)).getFirst();
        assertThat(stock.inspection()).as("inspection").isEqualByComparingTo(inspection);
        assertThat(stock.blocked()).as("blocked").isEqualByComparingTo(blocked);
        assertThat(stock.available()).as("available").isEqualByComparingTo(available);
    }

    /** The same figures through the read API that the stock page uses. */
    private void assertLevel(String inspection, String blocked, String available) throws Exception {
        HttpResponse<String> response = call(app, "GET", API + "balances", admin, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode level = json(response).get("items").get(0);
        assertThat(level.get("inspection").decimalValue()).isEqualByComparingTo(inspection);
        assertThat(level.get("blocked").decimalValue()).isEqualByComparingTo(blocked);
        assertThat(level.get("available").decimalValue()).isEqualByComparingTo(available);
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

    private static long discrepancies() throws Exception {
        HttpResponse<String> report = call(app, "GET", API + "reconciliation", admin, null);
        assertThat(report.statusCode()).as(report.body()).isEqualTo(200);
        return json(report).get("holdDiscrepancies").asLong() + json(report).get("reservationDiscrepancies").asLong();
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
