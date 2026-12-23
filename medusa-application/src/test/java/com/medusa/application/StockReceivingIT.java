package com.medusa.application;

import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ReceivedStock;
import com.medusa.modules.inventory.api.StockCommandRefusedException;
import com.medusa.modules.inventory.api.StockReceipt;
import com.medusa.modules.inventory.api.StockReceiptLine;
import com.medusa.modules.inventory.api.StockReceiving;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** What Inventory offers other modules: the product lookup and stock receiving (V2 Phase 7, decision 35). */
@Testcontainers(disabledWithoutDocker = true)
class StockReceivingIT {

    private static final String API = "/api/v1/inventory/";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static AuthenticatedUser caller;
    private static StockReceiving receiving;
    private static ProductLookup lookup;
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
        receiving = app.getBean(StockReceiving.class);
        lookup = app.getBean(ProductLookup.class);
        transaction = app.getBean(TransactionTemplate.class);
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @BeforeEach
    void catalog() throws Exception {
        jdbc.sql("""
                truncate inventory_stock_commands, inventory_stock_movements, inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds,
                    inventory_stock_document_lines, inventory_stock_documents, inventory_product_units,
                    inventory_products, inventory_categories, inventory_units, warehouse_warehouses""").update();
        warehouse = created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main"));
        pcs = created(API + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0));
        box = created(API + "units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0));
        hammer = created(API + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12))));
    }

    @Test
    void theLookupShowsUnitsAndHidesOtherOrganizations() {
        ProductSummary found = lookup.find(caller.organizationId(), hammer).orElseThrow();
        assertThat(found.code()).isEqualTo("HAM");
        assertThat(found.active()).isTrue();
        assertThat(found.units()).extracting(unit -> unit.code()).containsExactly("PCS", "BOX");
        assertThat(found.unit(box).orElseThrow().factor()).isEqualByComparingTo("12");
        assertThat(lookup.find(UUID.randomUUID(), hammer)).isEmpty();
        assertThat(lookup.findAll(caller.organizationId(), List.of(hammer, UUID.randomUUID())))
                .extracting(ProductSummary::id).containsExactly(hammer);
    }

    @Test
    void aKeyPostsOnceAndARepeatReturnsTheFirstReceipt() {
        StockReceipt receipt = receipt("procurement.goods-receipt:" + UUID.randomUUID(), box, "2");
        ReceivedStock first = inTransaction(() -> receiving.receive(caller, receipt));
        ReceivedStock again = inTransaction(() -> receiving.receive(caller, receipt));
        assertThat(again).isEqualTo(first);
        assertThat(first.postingDate()).isNotNull();
        assertThat(onHand()).isEqualByComparingTo("24");
        assertThat(count("inventory_stock_movements")).isEqualTo(1);
        assertThat(jdbc.sql("select reference from inventory_stock_documents where id = :id")
                .param("id", first.documentId()).query(String.class).single()).isEqualTo("GR-1");

        StockReceipt changed = receipt(receipt.key(), box, "3");
        assertThatThrownBy(() -> inTransaction(() -> receiving.receive(caller, changed)))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(StockCommandRefusedException.Reason.KEY_REUSED));
        assertThat(onHand()).isEqualByComparingTo("24");
    }

    @Test
    void itPostsOnlyWhenTheCallersTransactionCommits() {
        StockReceipt receipt = receipt("procurement.goods-receipt:" + UUID.randomUUID(), pcs, "5");
        transaction.executeWithoutResult(status -> {
            receiving.receive(caller, receipt);
            status.setRollbackOnly();
        });
        assertThat(count("inventory_stock_documents")).isZero();
        assertThat(count("inventory_stock_commands")).isZero();

        inTransaction(() -> receiving.receive(caller, receipt));
        assertThat(onHand()).isEqualByComparingTo("5");

        assertThatThrownBy(() -> receiving.receive(caller, receipt("procurement.x:" + UUID.randomUUID(), pcs, "1")))
                .isInstanceOf(TransactionException.class);
        assertThat(onHand()).isEqualByComparingTo("5");
    }

    @Test
    void aRefusedReceiptPostsNothing() throws Exception {
        assertRefused(receipt("procurement.goods-receipt:" + UUID.randomUUID(), pcs, "1.5"));
        assertRefused(new StockReceipt("procurement.goods-receipt:" + UUID.randomUUID(), UUID.randomUUID(), null,
                null, List.of(new StockReceiptLine(hammer, pcs, BigDecimal.ONE))));
        UUID stranger = created(API + "units", Map.of("code", "KG", "name", "Kilogram", "decimalPlaces", 3));
        assertRefused(receipt("procurement.goods-receipt:" + UUID.randomUUID(), stranger, "1"));
        assertThat(call(app, "POST", API + "products/" + hammer + "/deactivate", admin, null).statusCode())
                .isEqualTo(200);
        assertRefused(receipt("procurement.goods-receipt:" + UUID.randomUUID(), pcs, "1"));
        assertThat(count("inventory_stock_documents")).isZero();
        assertThat(count("inventory_stock_commands")).isZero();
        assertThatThrownBy(() -> inTransaction(() -> receiving.receive(caller, receipt("short", pcs, "1"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void assertRefused(StockReceipt receipt) {
        assertThatThrownBy(() -> inTransaction(() -> receiving.receive(caller, receipt)))
                .isInstanceOfSatisfying(StockCommandRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(StockCommandRefusedException.Reason.NOT_ALLOWED));
    }

    private StockReceipt receipt(String key, UUID unit, String quantity) {
        return new StockReceipt(key, warehouse, "GR-1", "From a purchase order",
                List.of(new StockReceiptLine(hammer, unit, new BigDecimal(quantity))));
    }

    private static <T> T inTransaction(java.util.function.Supplier<T> work) {
        return transaction.execute(status -> work.get());
    }

    private BigDecimal onHand() {
        return jdbc.sql("select coalesce(sum(on_hand), 0) from inventory_stock_balances where product_id = :product")
                .param("product", hammer).query(BigDecimal.class).single();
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
