package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.contracts.organization.OrganizationCalendar;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.domain.NewStockDocument;
import com.medusa.modules.inventory.domain.NewStockLine;
import com.medusa.modules.inventory.domain.StockDirection;
import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.entity.StockDocument;
import com.medusa.modules.inventory.service.StockPostingService;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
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
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Stock documents, the movement ledger and balances (decision 28). Phase 4 adds the commands; here
 * the posting service is called directly, and the read-only API is checked over HTTP.
 */
@Testcontainers(disabledWithoutDocker = true)
class StockLedgerIT {

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String adminToken;
    private static StockPostingService stock;
    private static AuthenticatedUser admin;

    private UUID warehouse;
    private UUID pcs;
    private UUID box;
    private UUID hammer;
    private UUID nails;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        adminToken = token(app);
        stock = app.getBean(StockPostingService.class);
        admin = new Actor(
                jdbc.sql("select id from users where username = 'admin'").query(UUID.class).single(),
                jdbc.sql("select id from organizations where code = 'default'").query(UUID.class).single());
        for (String module : List.of("medusa-warehouse", "medusa-inventory")) {
            assertThat(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", adminToken, null)
                    .statusCode()).isEqualTo(200);
        }
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    /** TRUNCATE does not fire the row triggers that keep the ledger append-only. */
    @BeforeEach
    void catalog() throws Exception {
        jdbc.sql("""
                truncate inventory_stock_commands, inventory_stock_movements, inventory_stock_balances, inventory_stock_reservations, inventory_stock_hold_changes, inventory_stock_holds, inventory_stock_document_lines,
                    inventory_stock_documents, inventory_product_units, inventory_products, inventory_categories,
                    inventory_units, warehouse_warehouses, audit_events""").update();
        warehouse = created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main"));
        pcs = created("/api/v1/inventory/units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0));
        box = created("/api/v1/inventory/units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0));
        UUID kg = created("/api/v1/inventory/units", Map.of("code", "KG", "name", "Kilogram", "decimalPlaces", 3));
        hammer = created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12))));
        nails = created("/api/v1/inventory/products", Map.of("code", "NAIL", "name", "Nails", "baseUnitId", kg));
    }

    @Test
    void postingWritesTheDocumentTheLedgerAndTheBalanceTogether() {
        StockDocument draft = stock.createDraft(admin, new NewStockDocument(StockDocumentType.RECEIPT, warehouse,
                " DN-1 ", null, List.of(line(hammer, box, "2"), line(hammer, pcs, "5"), line(nails, null, "1.25"))));
        assertThat(draft.getStatus()).isEqualTo(StockDocumentStatus.DRAFT);
        assertThat(draft.getReference()).isEqualTo("DN-1");
        assertThat(onHand(hammer)).isNull();
        assertThat(jdbc.sql("select count(*) from inventory_stock_movements").query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select quantity || ' ' || base_quantity from inventory_stock_document_lines"
                + " order by line_number").query(String.class).list())
                .containsExactly("2.0000 24.0000", "5.0000 5.0000", "1.2500 1.2500");

        StockDocument posted = stock.post(admin, draft.getId());

        assertThat(posted.getStatus()).isEqualTo(StockDocumentStatus.POSTED);
        assertThat(posted.getPostingDate()).isEqualTo(app.getBean(OrganizationCalendar.class).today(admin.organizationId()));
        assertThat(onHand(hammer)).isEqualByComparingTo("29");
        assertThat(onHand(nails)).isEqualByComparingTo("1.25");
        assertThat(jdbc.sql("select quantity from inventory_stock_movements where product_id = :p order by quantity")
                .param("p", hammer).query(BigDecimal.class).list())
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("5"), new BigDecimal("24"));
        assertThat(jdbc.sql("select count(distinct posted_at) from inventory_stock_movements"
                + " where document_id = :d and posted_at = (select posted_at from inventory_stock_documents where id = :d)")
                .param("d", draft.getId()).query(Integer.class).single()).isEqualTo(1);
        assertThat(audit()).containsExactly(
                "inventory.stock-document.created inventory-stock-document:" + draft.getId(),
                "inventory.stock-document.posted inventory-stock-document:" + draft.getId());
        assertLedgerEqualsBalances();
    }

    @Test
    void onlyADraftCanBePostedOrCancelled() {
        UUID posted = receive(hammer, "10");
        assertRefused(() -> stock.post(admin, posted), 409, "Only a draft can be posted; this document is posted.");
        assertRefused(() -> stock.cancel(admin, posted), 409, "Only a draft can be cancelled; this document is posted.");

        UUID cancelled = draft(StockDocumentType.RECEIPT, line(hammer, pcs, "3")).getId();
        assertThat(stock.cancel(admin, cancelled).getStatus()).isEqualTo(StockDocumentStatus.CANCELLED);
        assertRefused(() -> stock.post(admin, cancelled), 409, "Only a draft can be posted; this document is cancelled.");
        assertRefused(() -> stock.post(admin, UUID.randomUUID()), 404, "There is no such stock document.");

        assertThat(onHand(hammer)).isEqualByComparingTo("10");
        assertThat(jdbc.sql("select count(*) from inventory_stock_movements where document_id = :d")
                .param("d", cancelled).query(Integer.class).single()).isZero();
        assertLedgerEqualsBalances();
    }

    @Test
    void theDatabaseRefusesToChangePostedRecords() {
        UUID posted = receive(hammer, "10");
        UUID cancelled = draft(StockDocumentType.RECEIPT, line(hammer, pcs, "1")).getId();
        stock.cancel(admin, cancelled);
        UUID draft = draft(StockDocumentType.RECEIPT, line(hammer, pcs, "1")).getId();

        for (UUID document : List.of(posted, cancelled)) {
            assertDatabaseRefuses("update inventory_stock_documents set note = 'x' where id = :d", document);
            assertDatabaseRefuses("update inventory_stock_documents set status = 'DRAFT' where id = :d", document);
            assertDatabaseRefuses("delete from inventory_stock_documents where id = :d", document);
            assertDatabaseRefuses("update inventory_stock_document_lines set quantity = 99 where document_id = :d",
                    document);
            assertDatabaseRefuses("delete from inventory_stock_document_lines where document_id = :d", document);
            assertDatabaseRefuses("""
                    insert into inventory_stock_document_lines (id, document_id, organization_id, line_number,
                        product_id, unit_id, quantity, base_quantity, direction)
                    select gen_random_uuid(), id, organization_id, 9, :p, :u, 1, 1, 1
                    from inventory_stock_documents where id = :d""", document);
        }
        assertDatabaseRefuses("update inventory_stock_movements set quantity = 99 where document_id = :d", posted);
        assertDatabaseRefuses("delete from inventory_stock_movements where document_id = :d", posted);
        // A movement for a document that is not posted.
        assertDatabaseRefuses("""
                insert into inventory_stock_movements (id, organization_id, document_id, line_id, product_id,
                    warehouse_id, quantity, posting_date, posted_at, posted_by)
                select gen_random_uuid(), d.organization_id, d.id, l.id, l.product_id, d.warehouse_id, 1,
                    current_date, now(), d.created_by
                from inventory_stock_documents d join inventory_stock_document_lines l on l.document_id = d.id
                where d.id = :d""", draft);
        assertDatabaseRefuses("update inventory_stock_balances set on_hand = -1 where product_id = :p", posted);

        // A draft can still change.
        assertThat(jdbc.sql("update inventory_stock_documents set note = 'checked' where id = :d")
                .param("d", draft).update()).isEqualTo(1);
        assertThat(onHand(hammer)).isEqualByComparingTo("10");
        assertLedgerEqualsBalances();
    }

    @Test
    void stockNeverGoesBelowZero() {
        UUID tooMuch = draft(StockDocumentType.ISSUE, line(hammer, pcs, "1")).getId();
        assertRefused(() -> stock.post(admin, tooMuch), 422, "Not enough stock of HAM in the warehouse to remove 1.");

        receive(hammer, "10");
        UUID eleven = draft(StockDocumentType.ISSUE, line(hammer, pcs, "4"), line(hammer, pcs, "7")).getId();
        assertRefused(() -> stock.post(admin, eleven), 422, "Not enough stock of HAM in the warehouse to remove 11.");
        assertThat(status(eleven)).isEqualTo("DRAFT");
        assertThat(onHand(hammer)).isEqualByComparingTo("10");

        // A box is 12 pieces.
        UUID aBox = draft(StockDocumentType.ISSUE, line(hammer, box, "1")).getId();
        assertRefused(() -> stock.post(admin, aBox), 422, "Not enough stock of HAM in the warehouse to remove 12.");

        stock.post(admin, draft(StockDocumentType.ISSUE, line(hammer, pcs, "10")).getId());
        assertThat(onHand(hammer)).isEqualByComparingTo("0");

        // An adjustment is judged by its total per product: +5 and -3 of nothing in stock is fine.
        stock.post(admin, draft(StockDocumentType.ADJUSTMENT,
                adjust(hammer, pcs, "3", StockDirection.OUT), adjust(hammer, pcs, "5", StockDirection.IN)).getId());
        assertThat(onHand(hammer)).isEqualByComparingTo("2");
        assertThat(jdbc.sql("select count(*) from inventory_stock_movements").query(Integer.class).single())
                .isEqualTo(4);
        assertLedgerEqualsBalances();
    }

    @Test
    void draftsAreCheckedLineByLine() throws Exception {
        assertRefused(() -> draft(StockDocumentType.RECEIPT), 422, "A stock document needs at least one line.");
        assertRefused(() -> stock.createDraft(admin, new NewStockDocument(
                StockDocumentType.RECEIPT, UUID.randomUUID(), null, null, List.of(line(hammer, pcs, "1")))),
                422, "The warehouse does not exist.");
        assertRefused(() -> draft(StockDocumentType.RECEIPT, line(UUID.randomUUID(), pcs, "1")),
                422, "Line 1: the product does not exist.");
        assertRefused(() -> draft(StockDocumentType.RECEIPT, line(hammer, pcs, "1"), line(nails, box, "1")),
                422, "Line 2: product NAIL is not counted in this unit.");
        assertRefused(() -> draft(StockDocumentType.RECEIPT, line(hammer, pcs, "0.5")),
                422, "Line 1: The quantity has more than 0 decimal places for its unit.");
        assertRefused(() -> draft(StockDocumentType.RECEIPT, line(hammer, pcs, "0")),
                422, "Line 1: The quantity must be greater than zero.");
        assertRefused(() -> draft(StockDocumentType.RECEIPT, line(nails, null, "0.0001")),
                422, "Line 1: The quantity has more than 3 decimal places for its unit.");
        assertRefused(() -> draft(StockDocumentType.ADJUSTMENT, line(hammer, pcs, "1")),
                422, "Line 1: an adjustment line must say whether it adds or removes stock.");
        assertRefused(() -> draft(StockDocumentType.RECEIPT, adjust(hammer, pcs, "1", StockDirection.OUT)),
                422, "Line 1: a receipt line cannot remove stock.");
        List<NewStockLine> tooMany = new ArrayList<>();
        for (int i = 0; i <= NewStockDocument.MAX_LINES; i++) {
            tooMany.add(line(hammer, pcs, "1"));
        }
        assertRefused(() -> stock.createDraft(admin, new NewStockDocument(
                StockDocumentType.RECEIPT, warehouse, null, null, tooMany)), 422,
                "A stock document can have at most 200 lines.");

        deactivate("/api/v1/inventory/products/" + nails);
        assertRefused(() -> draft(StockDocumentType.RECEIPT, line(nails, null, "1")),
                422, "Line 1: product NAIL is inactive.");
        assertThat(jdbc.sql("select count(*) from inventory_stock_documents").query(Integer.class).single()).isZero();
    }

    @Test
    void postingChecksTheWarehouseAndProductsAgain() throws Exception {
        UUID forHammer = draft(StockDocumentType.RECEIPT, line(hammer, pcs, "1")).getId();
        deactivate("/api/v1/inventory/products/" + hammer);
        assertRefused(() -> stock.post(admin, forHammer), 422, "Product HAM is inactive.");

        UUID forNails = draft(StockDocumentType.RECEIPT, line(nails, null, "1")).getId();
        deactivate("/api/v1/warehouse/warehouses/" + warehouse);
        assertRefused(() -> stock.post(admin, forNails), 422, "The warehouse is inactive.");
        assertThat(List.of(status(forHammer), status(forNails))).containsOnly("DRAFT");
        // Cancelling needs neither.
        assertThat(stock.cancel(admin, forNails).getStatus()).isEqualTo(StockDocumentStatus.CANCELLED);
        assertLedgerEqualsBalances();
    }

    @Test
    void anotherOrganizationSeesNoneOfIt() {
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations (id, code, name, active, created_at, updated_at)"
                + " values (:id, 'other', 'Other', true, now(), now())").param("id", other).update();
        AuthenticatedUser stranger = new Actor(admin.id(), other);
        UUID document = draft(StockDocumentType.RECEIPT, line(hammer, pcs, "1")).getId();

        assertRefused(() -> stock.post(stranger, document), 404, "There is no such stock document.");
        assertRefused(() -> stock.cancel(stranger, document), 404, "There is no such stock document.");
        assertRefused(() -> stock.createDraft(stranger, new NewStockDocument(StockDocumentType.RECEIPT, warehouse,
                null, null, List.of(line(hammer, pcs, "1")))), 422, "The warehouse does not exist.");
        assertThat(status(document)).isEqualTo("DRAFT");
        jdbc.sql("delete from organizations where id = :id").param("id", other).update();
    }

    @Test
    void ledgerSumsEqualBalancesAfterManyPostings() {
        Random random = new Random(20261220);
        UUID second = created("/api/v1/warehouse/warehouses", Map.of("code", "SECOND", "name", "Second"));
        int posted = 0;
        int refused = 0;
        for (int i = 0; i < 60; i++) {
            UUID where = random.nextBoolean() ? warehouse : second;
            StockDocumentType type = StockDocumentType.values()[random.nextInt(3)];
            List<NewStockLine> lines = new ArrayList<>();
            for (int l = 0; l <= random.nextInt(3); l++) {
                boolean ofHammer = random.nextBoolean();
                String quantity = ofHammer
                        ? Integer.toString(1 + random.nextInt(20))
                        : new BigDecimal(1 + random.nextInt(20_000)).movePointLeft(3).toPlainString();
                StockDirection direction = type == StockDocumentType.ADJUSTMENT
                        ? (random.nextBoolean() ? StockDirection.IN : StockDirection.OUT)
                        : null;
                lines.add(new NewStockLine(ofHammer ? hammer : nails,
                        ofHammer ? (random.nextInt(4) == 0 ? box : pcs) : nailUnit(), new BigDecimal(quantity), direction));
            }
            UUID document = stock.createDraft(admin, new NewStockDocument(type, where, null, null, lines)).getId();
            if (random.nextInt(10) == 0) {
                stock.cancel(admin, document);
                continue;
            }
            try {
                stock.post(admin, document);
                posted++;
            } catch (ResponseStatusException notEnough) {
                assertThat(notEnough.getReason()).startsWith("Not enough stock");
                refused++;
            }
        }
        assertThat(posted).isGreaterThan(20);
        assertThat(refused).isPositive();
        assertLedgerEqualsBalances();
    }

    @Test
    void concurrentIssuesCannotTakeMoreThanThereIs() throws Exception {
        receive(hammer, "10");
        List<UUID> issues = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            issues.add(draft(StockDocumentType.ISSUE, line(hammer, pcs, "3")).getId());
        }
        List<Callable<Boolean>> attempts = new ArrayList<>();
        for (UUID issue : issues) {
            attempts.add(() -> {
                try {
                    stock.post(admin, issue);
                    return true;
                } catch (ResponseStatusException notEnough) {
                    return false;
                }
            });
        }
        int succeeded = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(issues.size())) {
            for (Future<Boolean> result : pool.invokeAll(attempts)) {
                succeeded += result.get() ? 1 : 0;
            }
        }
        assertThat(succeeded).isEqualTo(3);
        assertThat(onHand(hammer)).isEqualByComparingTo("1");
        assertLedgerEqualsBalances();
    }

    @Test
    void theApiShowsStockLevelsMovementsAndDocuments() throws Exception {
        UUID receipt = draft(StockDocumentType.RECEIPT, line(hammer, box, "2"), line(hammer, pcs, "5"),
                line(nails, null, "1.25")).getId();
        stock.post(admin, receipt);
        UUID issue = draft(StockDocumentType.ISSUE, line(hammer, pcs, "4"), line(nails, null, "1.25")).getId();
        stock.post(admin, issue);
        UUID draft = draft(StockDocumentType.RECEIPT, line(hammer, pcs, "1")).getId();

        JsonNode levels = json(get(app, "/api/v1/inventory/balances", adminToken));
        assertThat(levels.get("totalItems").asInt()).isEqualTo(1);
        JsonNode level = levels.get("items").get(0);
        assertThat(level.get("product").get("code").asString()).isEqualTo("HAM");
        assertThat(level.get("warehouse").get("code").asString()).isEqualTo("MAIN");
        assertThat(level.get("unit").get("code").asString()).isEqualTo("PCS");
        assertThat(level.get("onHand").decimalValue()).isEqualByComparingTo("25");
        assertThat(level.get("locationId").isNull()).isTrue();
        assertThat(codes(json(get(app, "/api/v1/inventory/balances?includeZero=true", adminToken)), "product"))
                .containsExactly("HAM", "NAIL");
        assertThat(codes(json(get(app, "/api/v1/inventory/balances?includeZero=true&sort=product&direction=desc",
                adminToken)), "product")).containsExactly("NAIL", "HAM");
        assertThat(codes(json(get(app, "/api/v1/inventory/balances?includeZero=true&productId=" + nails, adminToken)),
                "product")).containsExactly("NAIL");
        assertThat(json(get(app, "/api/v1/inventory/balances?warehouseId=" + UUID.randomUUID(), adminToken))
                .get("totalItems").asInt()).isZero();

        JsonNode movements = json(get(app, "/api/v1/inventory/movements?productId=" + hammer, adminToken));
        assertThat(movements.get("totalItems").asInt()).isEqualTo(3);
        JsonNode newest = movements.get("items").get(0);
        assertThat(newest.get("quantity").decimalValue()).isEqualByComparingTo("-4");
        assertThat(newest.get("documentType").asString()).isEqualTo("ISSUE");
        assertThat(newest.get("documentId").asString()).isEqualTo(issue.toString());
        assertThat(newest.get("unit").get("code").asString()).isEqualTo("PCS");
        assertThat(newest.get("postingDate").asString())
                .isEqualTo(app.getBean(OrganizationCalendar.class).today(admin.organizationId()).toString());
        assertThat(json(get(app, "/api/v1/inventory/movements?documentId=" + receipt, adminToken))
                .get("totalItems").asInt()).isEqualTo(3);
        assertThat(json(get(app, "/api/v1/inventory/movements?to=2000-01-01", adminToken))
                .get("totalItems").asInt()).isZero();

        JsonNode posted = json(get(app, "/api/v1/inventory/stock-documents?status=POSTED", adminToken));
        assertThat(posted.get("totalItems").asInt()).isEqualTo(2);
        assertThat(posted.get("items").get(0).get("id").asString()).isEqualTo(issue.toString());
        assertThat(json(get(app, "/api/v1/inventory/stock-documents?status=DRAFT", adminToken)).get("items").get(0)
                .get("id").asString()).isEqualTo(draft.toString());
        JsonNode document = json(get(app, "/api/v1/inventory/stock-documents/" + receipt, adminToken));
        assertThat(document.get("status").asString()).isEqualTo("POSTED");
        assertThat(document.get("warehouse").get("code").asString()).isEqualTo("MAIN");
        JsonNode first = document.get("lines").get(0);
        assertThat(first.get("unit").get("code").asString()).isEqualTo("BOX");
        assertThat(first.get("quantity").decimalValue()).isEqualByComparingTo("2");
        assertThat(first.get("baseQuantity").decimalValue()).isEqualByComparingTo("24");
        assertThat(first.get("baseUnit").get("code").asString()).isEqualTo("PCS");
        assertThat(first.get("direction").asString()).isEqualTo("IN");
        assertThat(document.get("lines").size()).isEqualTo(3);

        assertProblem(get(app, "/api/v1/inventory/stock-documents/" + UUID.randomUUID(), adminToken), 404, "NOT_FOUND");
        assertProblem(get(app, "/api/v1/inventory/stock-documents?status=OPEN", adminToken), 400, "BAD_REQUEST");
        assertProblem(get(app, "/api/v1/inventory/balances?sort=warehouse", adminToken), 400, "BAD_REQUEST");
    }

    @Test
    void readingStockNeedsItsOwnPermissionAndStaysInTheOrganization() throws Exception {
        UUID receipt = receive(hammer, "10");
        String catalogOnly = user(null, "inventory.catalog.read");
        for (String path : List.of("/api/v1/inventory/balances", "/api/v1/inventory/movements",
                "/api/v1/inventory/stock-documents", "/api/v1/inventory/stock-documents/" + receipt)) {
            assertProblem(get(app, path, catalogOnly), 403, "ACCESS_DENIED");
        }
        String stockReader = user(null, "inventory.stock.read");
        assertThat(json(get(app, "/api/v1/inventory/balances", stockReader)).get("totalItems").asInt()).isEqualTo(1);
        assertThat(json(get(app, "/api/v1/platform/navigation", stockReader)).valueStream()
                .map(entry -> entry.get("routeKey").asString()))
                .containsExactly("inventory.stock", "inventory.stock-documents", "inventory.movements",
                        "inventory.stock-check");

        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations (id, code, name, active, created_at, updated_at)"
                + " values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "inventory.stock.read");
        for (String path : List.of("/api/v1/inventory/balances?includeZero=true", "/api/v1/inventory/movements",
                "/api/v1/inventory/stock-documents")) {
            assertThat(json(get(app, path, stranger)).get("totalItems").asInt()).as(path).isZero();
        }
        assertProblem(get(app, "/api/v1/inventory/stock-documents/" + receipt, stranger), 404, "NOT_FOUND");
    }

    private static List<String> codes(JsonNode page, String field) {
        return page.get("items").valueStream().map(item -> item.get(field).get("code").asString()).toList();
    }

    /** @param organizationId null for the administrator's organization */
    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "reader-" + UUID.randomUUID().toString().substring(0, 8);
        String id = json(call(app, "POST", "/api/v1/platform/users", adminToken,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)))
                .get("id").asString();
        assertThat(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", adminToken,
                Map.of("roleIds", Arrays.stream(permissions).map(key -> createRole(app, name + "-" + key, key)).toList()))
                .statusCode()).isEqualTo(200);
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }

    private UUID nailUnit() {
        return jdbc.sql("select base_unit_id from inventory_products where id = :p").param("p", nails)
                .query(UUID.class).single();
    }

    private UUID receive(UUID product, String pieces) {
        UUID id = draft(StockDocumentType.RECEIPT, line(product, pcs, pieces)).getId();
        stock.post(admin, id);
        return id;
    }

    private StockDocument draft(StockDocumentType type, NewStockLine... lines) {
        return stock.createDraft(admin, new NewStockDocument(type, warehouse, null, null, List.of(lines)));
    }

    /** A null unit means the product's base unit. */
    private NewStockLine line(UUID product, UUID unit, String quantity) {
        return new NewStockLine(product, unit == null ? baseUnit(product) : unit, new BigDecimal(quantity), null);
    }

    private NewStockLine adjust(UUID product, UUID unit, String quantity, StockDirection direction) {
        return new NewStockLine(product, unit, new BigDecimal(quantity), direction);
    }

    private static UUID baseUnit(UUID product) {
        return jdbc.sql("select coalesce((select base_unit_id from inventory_products where id = :p), gen_random_uuid())")
                .param("p", product).query(UUID.class).single();
    }

    private BigDecimal onHand(UUID product) {
        return jdbc.sql("select on_hand from inventory_stock_balances where product_id = :p and warehouse_id = :w")
                .param("p", product).param("w", warehouse).query(BigDecimal.class).optional().orElse(null);
    }

    private static String status(UUID document) {
        return jdbc.sql("select status from inventory_stock_documents where id = :d").param("d", document)
                .query(String.class).single();
    }

    /** Every stock's ledger total equals its balance, and no balance exists without movements. */
    private static void assertLedgerEqualsBalances() {
        List<String> differences = jdbc.sql("""
                select coalesce(m.product_id, b.product_id) || ' ' || coalesce(m.warehouse_id, b.warehouse_id)
                       || ' ledger ' || coalesce(m.total, 0) || ' balance ' || coalesce(b.on_hand, 0)
                from (select organization_id, product_id, warehouse_id, location_id, sum(quantity) as total
                      from inventory_stock_movements
                      group by organization_id, product_id, warehouse_id, location_id) m
                full join inventory_stock_balances b
                  on b.organization_id = m.organization_id and b.product_id = m.product_id
                 and b.warehouse_id = m.warehouse_id and b.location_id is not distinct from m.location_id
                where coalesce(m.total, 0) <> coalesce(b.on_hand, 0) or b.id is null""")
                .query(String.class).list();
        assertThat(differences).isEmpty();
        assertThat(jdbc.sql("select count(*) from inventory_stock_balances where on_hand < 0")
                .query(Integer.class).single()).isZero();
    }

    private void assertDatabaseRefuses(String sql, UUID document) {
        assertThatThrownBy(() -> jdbc.sql(sql).param("d", document).param("p", hammer).param("u", pcs).update())
                .as(sql)
                .isInstanceOf(DataAccessException.class);
    }

    private static void assertRefused(Runnable action, int status, String reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class, refused -> {
                    assertThat(refused.getStatusCode().value()).isEqualTo(status);
                    assertThat(refused.getReason()).isEqualTo(reason);
                });
    }

    private static List<String> audit() {
        return jdbc.sql("select action || ' ' || target from audit_events where action like 'inventory.stock%'"
                + " order by created_at, id").query(String.class).list();
    }

    private static UUID created(String path, Map<String, Object> body) {
        try {
            HttpResponse<String> response = call(app, "POST", path, adminToken, body);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            return UUID.fromString(json(response).get("id").asString());
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void deactivate(String path) throws Exception {
        assertThat(call(app, "POST", path + "/deactivate", adminToken, null).statusCode()).isEqualTo(200);
    }

    private record Actor(UUID id, UUID organizationId) implements AuthenticatedUser {

        @Override
        public String username() {
            return "admin";
        }
    }
}
