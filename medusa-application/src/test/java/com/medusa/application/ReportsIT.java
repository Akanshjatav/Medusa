package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.assertProblem;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static com.medusa.application.TestInstance.createRole;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reports read what the modules recorded: stock matches the ledger, stock is valued at the average
 * price paid, and purchases and sales add up (decision 60). Skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
class ReportsIT {

    private static final String REPORTS = "/api/v1/reports";
    private static final String INVENTORY = "/api/v1/inventory/";
    private static final String PURCHASE_ORDERS = "/api/v1/procurement/purchase-orders";
    private static final String SALES_ORDERS = "/api/v1/sales/orders";

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        for (String module : List.of("medusa-warehouse", "medusa-inventory", "medusa-supplier", "medusa-procurement",
                "medusa-sales", "medusa-reports")) {
            ok(call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null));
        }
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
    }

    @Test
    void reportsAddUpToWhatWasRecorded() throws Exception {
        String pcs = id(created(INVENTORY + "units", Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        String box = id(created(INVENTORY + "units", Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0)));
        String hammer = id(created(INVENTORY + "products", Map.of("code", "HAM", "name", "Hammer", "baseUnitId", pcs,
                "units", List.of(Map.of("unitId", box, "factor", 12)))));
        String saw = id(created(INVENTORY + "products", Map.of("code", "SAW", "name", "Saw, large", "baseUnitId", pcs)));
        String nail = id(created(INVENTORY + "products", Map.of("code", "NAIL", "name", "Nail", "baseUnitId", pcs)));
        String main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main warehouse")));
        String acme = id(created("/api/v1/supplier/suppliers", Map.of("code", "ACME", "name", "Acme Tools")));
        String shop = id(created("/api/v1/sales/customers", Map.of("code", "SHOP", "name", "Shop",
                "addresses", List.of(Map.of("label", "Store", "line1", "1 Main Road", "city", "Mumbai",
                        "country", "IN")))));
        String approver = user(null, "procurement.order.read", "procurement.order.approve");

        // Opening stock without a price, then two purchases of hammers at different prices.
        receive(main, nail, pcs, "100");
        receiveOrder(acme, main, approver, List.of(priced(hammer, box, "2", "120"), priced(saw, pcs, "5", "10")));
        receiveOrder(acme, main, approver, List.of(priced(hammer, pcs, "12", "13")));
        // 36 hammers cost 240 + 156 = 396: 11 each. Ten are sold, two come back.
        String order = id(created(SALES_ORDERS, Map.of("customerId", shop, "warehouseId", main,
                "lines", List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", new BigDecimal("10"))))));
        ok(call(app, "POST", SALES_ORDERS + "/" + order + "/confirm", admin, null));
        String dispatch = id(created(SALES_ORDERS + "/" + order + "/dispatches",
                Map.of("lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal("10"))))));
        ok(call(app, "POST", "/api/v1/sales/dispatches/" + dispatch + "/post", admin, null));
        String back = id(created(SALES_ORDERS + "/" + order + "/returns", Map.of("reason", "Damaged",
                "lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal("2"))))));
        ok(call(app, "POST", "/api/v1/sales/returns/" + back + "/post", admin, null));

        // Stock on hand matches the ledger and the balances, and is valued at the average price.
        JsonNode stock = json(ok(get(app, REPORTS + "/stock", admin)));
        assertThat(stock.get("totalRows").asInt()).isEqualTo(3);
        assertThat(stock.get("valued").asBoolean()).isTrue();
        Map<String, JsonNode> rows = new java.util.LinkedHashMap<>();
        stock.get("rows").valueStream().forEach(row -> rows.put(row.get("productCode").asString(), row));
        assertThat(rows.keySet()).containsExactly("HAM", "NAIL", "SAW");
        assertThat(stock.get("rows").get(0).get("productCode").asString()).isEqualTo("HAM");
        Map<String, BigDecimal> ledger = new HashMap<>();
        jdbc.sql("""
                select p.code, sum(m.quantity) as quantity from inventory_stock_movements m
                join inventory_products p on p.id = m.product_id group by p.code""")
                .query((result, n) -> ledger.put(result.getString(1), result.getBigDecimal(2))).list();
        json(ok(get(app, INVENTORY + "balances", admin))).get("items").valueStream().forEach(balance -> {
            String code = balance.get("product").get("code").asString();
            assertThat(rows.get(code).get("onHand").decimalValue()).isEqualByComparingTo(balance.get("onHand").decimalValue());
            assertThat(rows.get(code).get("onHand").decimalValue()).isEqualByComparingTo(ledger.get(code));
        });
        JsonNode ham = rows.get("HAM");
        assertThat(ham.get("onHand").decimalValue()).isEqualByComparingTo("28");
        assertThat(ham.get("warehouseCode").asString()).isEqualTo("MAIN");
        assertThat(ham.get("values").get(0).get("currency").asString()).isEqualTo("INR");
        assertThat(ham.get("values").get(0).get("unitPrice").decimalValue()).isEqualByComparingTo("11");
        assertThat(ham.get("values").get(0).get("value").decimalValue()).isEqualByComparingTo("308");
        assertThat(rows.get("SAW").get("values").get(0).get("value").decimalValue()).isEqualByComparingTo("50");
        assertThat(rows.get("NAIL").get("values").size()).isZero();
        assertThat(stock.get("unpriced").asInt()).isEqualTo(1);
        assertThat(stock.get("totals").get(0).get("value").decimalValue()).isEqualByComparingTo("358");
        assertThat(json(ok(get(app, REPORTS + "/stock?productId=" + saw, admin))).get("totalRows").asInt()).isEqualTo(1);

        HttpResponse<String> csv = ok(get(app, REPORTS + "/stock.csv", admin));
        assertThat(csv.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/csv");
        assertThat(csv.headers().firstValue("Content-Disposition").orElseThrow())
                .contains("attachment", "stock-on-hand.csv");
        assertThat(csv.body()).startsWith("\uFEFFProduct code,Product,Unit,");
        assertThat(csv.body().lines()).hasSize(4).contains(
                "HAM,Hammer,PCS,MAIN,Main warehouse,28.0000,0.0000,0.0000,0.0000,28.0000,INR,11.0000,308.00",
                "NAIL,Nail,PCS,MAIN,Main warehouse,100.0000,0.0000,0.0000,0.0000,100.0000,,,",
                "SAW,\"Saw, large\",PCS,MAIN,Main warehouse,5.0000,0.0000,0.0000,0.0000,5.0000,INR,10.0000,50.00");

        // Movements carry the balance after each one; with one product they also have totals.
        String period = "?from=" + LocalDate.now().minusDays(2) + "&to=" + LocalDate.now().plusDays(2);
        JsonNode movements = json(ok(get(app, REPORTS + "/movements" + period + "&productId=" + hammer, admin)));
        assertThat(movements.get("totalRows").asInt()).isEqualTo(4);
        assertThat(movements.get("rows").valueStream().map(row -> row.get("balanceAfter").decimalValue().intValue()))
                .containsExactly(24, 36, 26, 28);
        assertThat(movements.get("rows").get(2).get("kind").asString()).isEqualTo("Issue");
        assertThat(movements.get("rows").get(2).get("madeByModule").asBoolean()).isTrue();
        assertThat(movements.get("totalIn").decimalValue()).isEqualByComparingTo("38");
        assertThat(movements.get("totalOut").decimalValue()).isEqualByComparingTo("10");
        JsonNode all = json(ok(get(app, REPORTS + "/movements" + period, admin)));
        assertThat(all.get("totalRows").asInt()).isEqualTo(6);
        assertThat(all.get("totalIn").isNull()).isTrue();
        String yesterday = "?from=" + LocalDate.now().minusDays(9) + "&to=" + LocalDate.now().minusDays(8);
        assertThat(json(ok(get(app, REPORTS + "/movements" + yesterday, admin))).get("totalRows").asInt()).isZero();
        assertProblem(get(app, REPORTS + "/movements?from=2026-01-01&to=2027-01-01", admin), 422,
                "UNPROCESSABLE_CONTENT");
        assertThat(ok(get(app, REPORTS + "/movements?from=2028-01-01&to=2028-12-31", admin)).statusCode())
                .isEqualTo(200);
        assertProblem(get(app, REPORTS + "/movements?from=2026-02-01&to=2026-01-01", admin), 422,
                "UNPROCESSABLE_CONTENT");

        // Purchases: what was received, at the order prices.
        JsonNode spend = json(ok(get(app, REPORTS + "/purchases" + period, admin)));
        assertThat(spend.get("totalRows").asInt()).isEqualTo(1);
        JsonNode supplier = spend.get("rows").get(0);
        assertThat(supplier.get("supplierCode").asString()).isEqualTo("ACME");
        assertThat(supplier.get("currency").asString()).isEqualTo("INR");
        assertThat(supplier.get("receipts").asLong()).isEqualTo(2);
        assertThat(supplier.get("value").decimalValue()).isEqualByComparingTo("446");
        assertThat(spend.get("totals").get(0).get("value").decimalValue()).isEqualByComparingTo("446");
        assertThat(ok(get(app, REPORTS + "/purchases.csv" + period, admin)).body())
                .contains("ACME,Acme Tools,INR,2,446.00,0");

        // Sales quantities by customer and by product.
        JsonNode byCustomer = json(ok(get(app, REPORTS + "/sales" + period, admin)));
        assertThat(byCustomer.get("by").asString()).isEqualTo("CUSTOMER");
        JsonNode sold = byCustomer.get("rows").get(0);
        assertThat(sold.get("customerCode").asString()).isEqualTo("SHOP");
        assertThat(sold.get("productCode").asString()).isEqualTo("HAM");
        assertThat(sold.get("unitCode").asString()).isEqualTo("PCS");
        assertThat(sold.get("ordered").decimalValue()).isEqualByComparingTo("10");
        assertThat(sold.get("dispatched").decimalValue()).isEqualByComparingTo("10");
        assertThat(sold.get("returned").decimalValue()).isEqualByComparingTo("2");
        JsonNode byProduct = json(ok(get(app, REPORTS + "/sales" + period + "&by=PRODUCT", admin)));
        assertThat(byProduct.get("rows").get(0).get("customerCode").isNull()).isTrue();
        assertThat(ok(get(app, REPORTS + "/sales.csv" + period, admin)).body())
                .contains("SHOP,Shop,HAM,Hammer,PCS,10.0000,10.0000,2.0000");

        // Each area has its own permission, and other organizations see nothing of this one.
        String storekeeper = user(null, "reports.stock.read");
        ok(get(app, REPORTS + "/stock", storekeeper));
        assertThat(get(app, REPORTS + "/purchases" + period, storekeeper).statusCode()).isEqualTo(403);
        assertThat(get(app, REPORTS + "/sales.csv" + period, storekeeper).statusCode()).isEqualTo(403);
        UUID other = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", other).param("code", "other-" + other.toString().substring(0, 8)).update();
        String stranger = user(other, "reports.stock.read", "reports.purchase.read", "reports.sales.read");
        assertThat(json(ok(get(app, REPORTS + "/stock", stranger))).get("totalRows").asInt()).isZero();
        assertThat(json(ok(get(app, REPORTS + "/purchases" + period, stranger))).get("totalRows").asInt()).isZero();
        assertThat(json(ok(get(app, REPORTS + "/sales" + period, stranger))).get("totalRows").asInt()).isZero();

        // With Procurement off, purchases are refused and stock has no value; with Reports off, nothing.
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/deactivate", admin, null));
        try {
            assertProblem(get(app, REPORTS + "/purchases" + period, admin), 403, "MODULE_INACTIVE");
            JsonNode unvalued = json(ok(get(app, REPORTS + "/stock", admin)));
            assertThat(unvalued.get("valued").asBoolean()).isFalse();
            assertThat(unvalued.get("unpriced").asInt()).isEqualTo(3);
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-procurement/activate", admin, null));
        }
        ok(call(app, "POST", "/api/v1/platform/modules/medusa-reports/deactivate", admin, null));
        try {
            assertProblem(get(app, REPORTS + "/stock", admin), 403, "MODULE_INACTIVE");
        } finally {
            ok(call(app, "POST", "/api/v1/platform/modules/medusa-reports/activate", admin, null));
        }
    }

    /** An order made, approved by someone else, sent, and received in full. */
    private static void receiveOrder(String supplier, String warehouse, String approver, List<Map<String, Object>> lines)
            throws Exception {
        String id = id(created(PURCHASE_ORDERS, Map.of("supplierId", supplier, "warehouseId", warehouse, "lines", lines)));
        ok(call(app, "POST", PURCHASE_ORDERS + "/" + id + "/submit", admin, null));
        ok(call(app, "POST", PURCHASE_ORDERS + "/" + id + "/approve", approver, null));
        ok(call(app, "POST", PURCHASE_ORDERS + "/" + id + "/order", admin, null));
        List<Map<String, Object>> received = new ArrayList<>();
        for (int line = 1; line <= lines.size(); line++) {
            received.add(Map.of("orderLine", line, "quantity", lines.get(line - 1).get("quantity")));
        }
        String receipt = id(created(PURCHASE_ORDERS + "/" + id + "/receipts", Map.of("lines", received)));
        ok(call(app, "POST", "/api/v1/procurement/goods-receipts/" + receipt + "/post", admin, null));
    }

    private static Map<String, Object> priced(String product, String unit, String quantity, String price) {
        return Map.of("productId", product, "unitId", unit, "quantity", quantity, "unitPrice", price);
    }

    private static void receive(String warehouse, String product, String unit, String quantity) throws Exception {
        Map<String, Object> body = Map.of("warehouseId", warehouse, "lines",
                List.of(Map.of("productId", product, "unitId", unit, "quantity", quantity)));
        ok(TestApi.send(TestApi.request(app, INVENTORY + "receipts")
                .header("Authorization", "Bearer " + admin)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(JsonMapper.builder().build().writeValueAsString(body)))), 201);
    }

    private static String user(UUID organizationId, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = id(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201));
        List<Object> roles = new ArrayList<>();
        for (String key : permissions) {
            roles.add(createRole(app, name + "-" + key, key));
        }
        ok(call(app, "PUT", "/api/v1/platform/users/" + id + "/roles", admin, Map.of("roleIds", roles)));
        if (organizationId != null) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        return token(app, name);
    }

    private static HttpResponse<String> created(String path, Map<String, Object> body) throws Exception {
        return ok(call(app, "POST", path, admin, body), 201);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response) {
        return ok(response, 200);
    }

    private static HttpResponse<String> ok(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return response;
    }

    private static String id(HttpResponse<String> response) {
        return json(response).get("id").asString();
    }
}
