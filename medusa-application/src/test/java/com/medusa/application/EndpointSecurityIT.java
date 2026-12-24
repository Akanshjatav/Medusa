package com.medusa.application;

import static com.medusa.application.TestApi.PASSWORD;
import static com.medusa.application.TestApi.call;
import static com.medusa.application.TestApi.get;
import static com.medusa.application.TestApi.json;
import static com.medusa.application.TestApi.token;
import static org.assertj.core.api.Assertions.assertThat;

import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.entity.RolePermission;
import com.medusa.core.authorization.repository.PermissionRepository;
import com.medusa.core.authorization.repository.RolePermissionRepository;
import com.medusa.core.authorization.repository.RoleRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls every endpoint the application has, found from its request mappings, so a new endpoint is
 * checked without anyone listing it: without signing in it gets 401, without a permission 403, with
 * its module switched off 403, and another organization's records answer 404. What each call got
 * is written to target/endpoint-sweep.txt. Skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
class EndpointSecurityIT {

    /** Open to anyone: signing in, the signing keys, health for load balancers, and the API description. */
    private static final Set<String> ANONYMOUS = Set.of(
            "POST /api/v1/auth/login",
            "GET /.well-known/jwks.json",
            "GET /actuator/health",
            "GET /livez",
            "GET /readyz",
            "GET /v3/api-docs",
            "GET /v3/api-docs.yaml",
            "GET /v3/api-docs/swagger-config",
            "GET /v3/api-docs/{group}",
            "GET /v3/api-docs.yaml/{group}",
            "GET /swagger-ui.html");

    /** Open to everyone signed in, whatever their permissions: their own account, menu and views. */
    private static final Set<String> SIGNED_IN = Set.of(
            "POST /api/v1/auth/password",
            "POST /api/v1/auth/logout",
            "GET /api/v1/auth/me",
            "GET /api/v1/platform/navigation",
            // A saved view of their own.
            "POST /api/v1/platform/saved-views",
            // Labels and types of custom fields, which forms and lists need; no data.
            "GET /api/v1/platform/custom-fields/published");

    /**
     * Open to everyone signed in, but only for their own records: their saved views, and the
     * approvals they asked for or have a task in. Someone who owns none gets 404 or an empty list.
     */
    private static final Set<String> OWN = Set.of(
            "GET /api/v1/platform/saved-views",
            "PUT /api/v1/platform/saved-views/{id}",
            "DELETE /api/v1/platform/saved-views/{id}",
            "GET /api/v1/workflow/tasks",
            "POST /api/v1/workflow/tasks/{id}/decision",
            "GET /api/v1/workflow/instances/{id}",
            "GET /api/v1/workflow/approvals");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern VARIABLE = Pattern.compile("\\{([^}/]+)}");

    @Container
    static final PostgreSQLContainer POSTGRES = TestInstance.postgres();

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static String admin;
    private static UUID organization;
    private static List<Endpoint> endpoints;
    private static final Map<String, List<String>> report = new TreeMap<>();

    /** A path with its query, and the JSON body, if any. */
    record Call(String path, String body) {
    }

    record Endpoint(String method, String pattern, String module, HandlerMethod handler) {

        String key() {
            return method + " " + pattern;
        }

        /**
         * A call that passes the request's own checks: path variables from {@code ids} (null when
         * one is missing), or made up when {@code ids} is null; required parameters; a valid body.
         */
        Call call(Map<String, String> ids) {
            Map<String, MethodParameter> variables = new HashMap<>();
            List<String> query = new ArrayList<>();
            String body = null;
            for (MethodParameter parameter : handler.getMethodParameters()) {
                parameter.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
                PathVariable variable = parameter.getParameterAnnotation(PathVariable.class);
                RequestParam param = parameter.getParameterAnnotation(RequestParam.class);
                if (variable != null) {
                    variables.put(name(variable.name(), parameter), parameter);
                } else if (param != null && param.required()
                        && param.defaultValue().equals(ValueConstants.DEFAULT_NONE)) {
                    String name = name(param.name(), parameter);
                    query.add(name + "=" + Samples.text(Samples.value(parameter.getGenericParameterType(), name,
                            parameter.getParameter())));
                } else if (parameter.hasParameterAnnotation(RequestBody.class)) {
                    body = JSON.writeValueAsString(Samples.value(parameter.getGenericParameterType(), "body",
                            parameter.getParameter()));
                }
            }
            Matcher matcher = VARIABLE.matcher(pattern);
            StringBuilder path = new StringBuilder();
            while (matcher.find()) {
                MethodParameter parameter = variables.get(matcher.group(1));
                String value;
                if (ids == null) {
                    value = parameter == null ? UUID.randomUUID().toString()
                            : Samples.text(Samples.value(parameter.getGenericParameterType(), matcher.group(1),
                                    parameter.getParameter()));
                } else {
                    value = ids.get(normalize(pattern.substring(0, matcher.start())));
                    if (value == null) {
                        return null;
                    }
                }
                matcher.appendReplacement(path, Matcher.quoteReplacement(value));
            }
            matcher.appendTail(path);
            if (!query.isEmpty()) {
                path.append('?').append(String.join("&", query));
            }
            return new Call(path.toString(), body);
        }

        private static String name(String given, MethodParameter parameter) {
            return given.isEmpty() ? parameter.getParameterName() : given;
        }
    }

    @BeforeAll
    static void start() throws Exception {
        app = TestInstance.startDevelopment(POSTGRES, "acme");
        jdbc = app.getBean(JdbcClient.class);
        admin = token(app);
        organization = UUID.fromString(json(get(app, "/api/v1/auth/me", admin)).get("organization").get("id").asString());
        activateEveryModule();
        endpoints = discover();
    }

    @AfterAll
    static void stop() throws IOException {
        if (app != null) {
            app.close();
        }
        List<String> lines = new ArrayList<>();
        report.forEach((key, results) -> lines.add(key + "  " + String.join("  ", results)));
        Path file = Path.of("target", "endpoint-sweep.txt");
        Files.createDirectories(file.getParent());
        Files.write(file, lines);
    }

    @Test
    void everyEndpointIsGuarded() throws Exception {
        assertThat(endpoints).as("endpoints found").hasSizeGreaterThan(150);
        Map<String, String> ids = seedAndCollectIds();
        String nobody = user(organization, false);
        UUID otherOrganization = UUID.randomUUID();
        jdbc.sql("insert into organizations values (:id, :code, 'Other', true, now(), now())")
                .param("id", otherOrganization).param("code", "other-" + otherOrganization.toString().substring(0, 8))
                .update();
        String stranger = user(otherOrganization, true);
        List<String> problems = new ArrayList<>();

        for (Endpoint endpoint : endpoints) {
            Call call = endpoint.call(null);
            HttpResponse<String> anonymous = send(endpoint.method(), call, null);
            note(endpoint, "anonymous", anonymous);
            boolean open = ANONYMOUS.contains(endpoint.key());
            if (!open && anonymous.statusCode() != 401) {
                problems.add(endpoint.key() + ": without signing in got " + anonymous.statusCode());
            }
            if (open || SIGNED_IN.contains(endpoint.key())) {
                continue;
            }
            HttpResponse<String> unpermitted = send(endpoint.method(), call, nobody);
            note(endpoint, "no-permission", unpermitted);
            if (OWN.contains(endpoint.key())) {
                if (!(unpermitted.statusCode() == 404 || isEmpty(unpermitted))) {
                    problems.add(endpoint.key() + ": a user who owns nothing got " + summary(unpermitted));
                }
            } else if (!refused(unpermitted, 403, "ACCESS_DENIED")) {
                problems.add(endpoint.key() + ": without permission got " + summary(unpermitted));
            }
        }

        // Another organization's user with every permission finds none of this organization's records:
        // each answer is 404, or the same as for a record that does not exist.
        for (Endpoint endpoint : endpoints) {
            if (!VARIABLE.matcher(endpoint.pattern()).find() || isInstanceWide(endpoint)
                    || ANONYMOUS.contains(endpoint.key())) {
                continue;
            }
            Call call = endpoint.call(ids);
            if (call == null) {
                note(endpoint, "other-organization", null);
                continue;
            }
            HttpResponse<String> foreign = send(endpoint.method(), call, stranger);
            note(endpoint, "other-organization", foreign);
            if (foreign.statusCode() == 404) {
                continue;
            }
            HttpResponse<String> missing = send(endpoint.method(), endpoint.call(null), stranger);
            if (foreign.statusCode() < 300 || !summary(foreign).equals(summary(missing))) {
                problems.add(endpoint.key() + ": another organization got " + summary(foreign) + " for "
                        + call.path() + ", and " + summary(missing) + " for a record that does not exist");
            }
        }

        // With every module switched off, the administrator reaches none of their endpoints.
        List<String> active = deactivateEveryModule();
        try {
            for (Endpoint endpoint : endpoints) {
                if (endpoint.module() == null) {
                    continue;
                }
                HttpResponse<String> off = send(endpoint.method(), endpoint.call(null), admin);
                note(endpoint, "module-off", off);
                if (!refused(off, 403, "MODULE_INACTIVE")) {
                    problems.add(endpoint.key() + ": with " + endpoint.module() + " off got " + summary(off));
                }
            }
        } finally {
            activate(active);
        }

        assertThat(problems).as("endpoints that are not guarded as expected").isEmpty();
    }

    @Test
    void largeBodiesAreRefusedBeforeAnyoneSignsInAndAnswersCarrySafeHeaders() throws Exception {
        String big = "{\"username\":\"admin\",\"password\":\"" + "x".repeat(2 * 1024 * 1024) + "\"}";
        HttpResponse<String> declared = TestApi.send(TestApi.request(app, "/api/v1/auth/login")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(big)));
        TestApi.assertProblem(declared, 413, "REQUEST_TOO_LARGE");

        // Without a declared length the body is counted as it is read.
        HttpResponse<String> streamed = TestApi.send(TestApi.request(app, "/api/v1/auth/login")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(
                        () -> new java.io.ByteArrayInputStream(big.getBytes(java.nio.charset.StandardCharsets.UTF_8)))));
        TestApi.assertProblem(streamed, 413, "REQUEST_TOO_LARGE");

        HttpResponse<String> login = TestApi.login(app, "admin", PASSWORD);
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(login.headers().map()).containsEntry("x-content-type-options", List.of("nosniff"))
                .containsEntry("x-frame-options", List.of("DENY"))
                .containsEntry("referrer-policy", List.of("no-referrer"))
                .containsEntry("content-security-policy", List.of("default-src 'none'; frame-ancestors 'none'"));
        assertThat(login.headers().firstValue("cache-control").orElseThrow()).contains("no-store");
    }

    /** True when the call was refused with this status and problem code. */
    private static boolean refused(HttpResponse<String> response, int status, String code) {
        return response.statusCode() == status && code.equals(problemCode(response));
    }

    /** An answer that holds no records: nothing at all, an empty list, or an empty page. */
    private static boolean isEmpty(HttpResponse<String> response) {
        if (response.statusCode() == 204) {
            return true;
        }
        if (response.statusCode() != 200) {
            return false;
        }
        JsonNode body = json(response);
        JsonNode items = body.has("items") ? body.get("items") : body;
        return items.isArray() && items.isEmpty();
    }

    /**
     * Not records of an organization: modules and custom fields belong to the whole instance
     * (decision 32), and a module's settings are named by the module, each caller seeing their
     * own organization's.
     */
    private static boolean isInstanceWide(Endpoint endpoint) {
        return endpoint.pattern().startsWith("/api/v1/platform/modules")
                || endpoint.pattern().startsWith("/api/v1/platform/permissions")
                || endpoint.pattern().startsWith("/api/v1/platform/custom-fields/")
                || endpoint.pattern().startsWith("/api/v1/platform/configurations/");
    }

    private static List<Endpoint> discover() {
        List<Endpoint> found = new ArrayList<>();
        app.getBeansOfType(RequestMappingHandlerMapping.class).values().forEach(mapping -> {
            for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : mapping.getHandlerMethods().entrySet()) {
                String type = entry.getValue().getBeanType().getName();
                if (!type.startsWith("com.medusa.")) {
                    continue;
                }
                Matcher module = Pattern.compile("^com\\.medusa\\.modules\\.(\\w+)\\.").matcher(type);
                String moduleId = module.find() ? "medusa-" + module.group(1) : null;
                Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
                for (String pattern : entry.getKey().getPatternValues()) {
                    for (RequestMethod method : methods.isEmpty() ? Set.of(RequestMethod.GET) : methods) {
                        found.add(new Endpoint(method.name(), pattern, moduleId, entry.getValue()));
                    }
                }
            }
        });
        found.sort(Comparator.comparing(Endpoint::pattern).thenComparing(Endpoint::method));
        return found;
    }

    /** "/api/v1/sales/orders/{id}/lines/" → "/api/v1/sales/orders/*\/lines". */
    private static String normalize(String prefix) {
        return VARIABLE.matcher(prefix).replaceAll("*").replaceAll("/+$", "");
    }

    private static Map<String, String> seedAndCollectIds() throws Exception {
        String units = "/api/v1/inventory/units";
        String pcs = id(created(units, Map.of("code", "PCS", "name", "Piece", "decimalPlaces", 0)));
        String box = id(created(units, Map.of("code", "BOX", "name", "Box", "decimalPlaces", 0)));
        String tools = id(created("/api/v1/inventory/categories", Map.of("code", "TOOLS", "name", "Tools")));
        String hammer = id(created("/api/v1/inventory/products", Map.of("code", "HAM", "name", "Hammer",
                "baseUnitId", pcs, "categoryId", tools, "units", List.of(Map.of("unitId", box, "factor", 12)))));
        String main = id(created("/api/v1/warehouse/warehouses", Map.of("code", "MAIN", "name", "Main warehouse")));
        call(app, "POST", "/api/v1/supplier/categories", admin, Map.of("code", "METAL", "name", "Metal"));
        String acme = id(created("/api/v1/supplier/suppliers", Map.of("code", "ACME", "name", "Acme Tools")));
        String shop = id(created("/api/v1/sales/customers", Map.of("code", "SHOP", "name", "Shop",
                "addresses", List.of(Map.of("label", "Store", "line1", "1 Main Road", "city", "Mumbai",
                        "country", "IN")))));

        String approver = user(organization, false, "procurement.order.read", "procurement.order.approve");
        receiveOrder(acme, main, hammer, pcs, approver);
        created("/api/v1/procurement/requisitions", Map.of("warehouseId", main,
                "lines", List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", "5"))));

        String sales = "/api/v1/sales/orders";
        String sale = id(created(sales, Map.of("customerId", shop, "warehouseId", main,
                "lines", List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", new BigDecimal("4"))))));
        ok(call(app, "POST", sales + "/" + sale + "/confirm", admin, null));
        String dispatch = id(created(sales + "/" + sale + "/dispatches",
                Map.of("lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal("4"))))));
        ok(call(app, "POST", "/api/v1/sales/dispatches/" + dispatch + "/post", admin, null));
        created(sales + "/" + sale + "/returns", Map.of("reason", "Damaged",
                "lines", List.of(Map.of("orderLine", 1, "quantity", new BigDecimal("1")))));
        created(sales, Map.of("customerId", shop, "warehouseId", main,
                "lines", List.of(Map.of("productId", hammer, "unitId", pcs, "quantity", new BigDecimal("1")))));

        // Records the sweep can do without: each is tried, and its endpoints are skipped if it fails.
        Map<String, String> ids = new LinkedHashMap<>();
        optional("POST", "/api/v1/sample/records", Map.of("code", "S-1", "name", "Sample"));
        optional("POST", "/api/v1/platform/webhooks", Map.of("name", "Hook",
                "url", "https://hooks.example.com/medusa", "events", List.of("procurement.goods-receipt.posted"),
                "active", false));
        HttpResponse<String> view = optional("POST", "/api/v1/platform/saved-views", Map.of(
                "list", "inventory.products", "view", Map.of("name", "Mine", "shared", false, "settings", Map.of())));
        if (view.statusCode() == 201) {
            ids.put("/api/v1/platform/saved-views", id(view));
        }
        optional("PUT", "/api/v1/planning/stock-plans/" + main + "/" + hammer,
                Map.of("minimum", "1", "reorderPoint", "2", "maximum", "10", "leadTimeDays", 3));
        optional("PUT", "/api/v1/supplier/suppliers/" + acme + "/products/" + hammer, Map.of("leadTimeDays", 7));
        optional("PUT", "/api/v1/quality/product-rules/" + hammer, Map.of("inspectOnReceipt", true));
        optional("POST", "/api/v1/quality/recalls", Map.of("productId", hammer,
                "dispatchedFrom", java.time.LocalDate.now().toString(), "dispatchedTo", java.time.LocalDate.now().toString(),
                "reason", "Supplier warning", "warehouseIds", List.of(main)));
        optional("POST", "/api/v1/platform/custom-fields", Map.of("entity", "inventory.product", "key", "colour",
                "definition", Map.of("label", "Colour", "type", "TEXT", "maxLength", 50, "listColumn", false, "position", 1)));
        optional("POST", "/api/v1/rules", Map.of("key", "big", "name", "Big orders",
                "point", "procurement.purchase-order.submit", "priority", 10, "action", "REFUSE", "message", "Too big.",
                "condition", Map.of("fact", "total", "operator", "GT", "value", 1000000)));
        optional("POST", "/api/v1/workflow/definitions", Map.of("key", "orders", "name", "Orders",
                "subjectType", "procurement.purchase-order"));
        // An inspection: products with the rule are inspected when received.
        receiveOrder(acme, main, hammer, pcs, approver);
        // Records named by a warehouse and a product rather than an ID of their own.
        ids.put("/api/v1/planning/stock-plans", main);
        ids.put("/api/v1/planning/stock-plans/*", hammer);
        ids.put("/api/v1/supplier/suppliers/*/products", hammer);
        ids.put("/api/v1/quality/product-rules", hammer);

        // Built-in roles are shared by every organization, so the check needs one of this organization's own.
        ids.put("/api/v1/platform/roles", id(created("/api/v1/platform/roles", Map.of("code", "clerks",
                "name", "Clerks", "permissions", Set.of("inventory.catalog.read")))));

        // Every list the administrator can read gives the ID of its first record, and every record
        // the IDs of what it lists, such as an order's lines.
        for (int depth = 0; depth < 3; depth++) {
            for (Endpoint endpoint : endpoints) {
                if (!endpoint.method().equals("GET")) {
                    continue;
                }
                Call call = endpoint.call(ids);
                if (call == null) {
                    continue;
                }
                HttpResponse<String> response = get(app, call.path(), admin);
                if (response.statusCode() != 200 || !response.headers().firstValue("Content-Type")
                        .orElse("").contains("json")) {
                    continue;
                }
                JsonNode body = json(response);
                JsonNode items = body.has("items") ? body.get("items") : body;
                String key = normalize(endpoint.pattern());
                if (items.isArray() && !items.isEmpty() && items.get(0).has("id")) {
                    ids.putIfAbsent(key, items.get(0).get("id").asString());
                }
                if (body.isObject()) {
                    body.properties().forEach(field -> {
                        JsonNode value = field.getValue();
                        if (value.isArray() && !value.isEmpty() && value.get(0).has("id")) {
                            ids.putIfAbsent(key + "/" + field.getKey(), value.get(0).get("id").asString());
                        }
                    });
                }
            }
        }
        return ids;
    }

    /** Creates a record the sweep can do without, and notes in the report when that fails. */
    private static HttpResponse<String> optional(String method, String path, Map<String, Object> body)
            throws Exception {
        HttpResponse<String> response = call(app, method, path, admin, body);
        if (response.statusCode() >= 300) {
            report.put("(not created) " + method + " " + path, List.of(response.body()));
        }
        return response;
    }

    private static void receiveOrder(String supplier, String warehouse, String product, String unit, String approver)
            throws Exception {
        String orders = "/api/v1/procurement/purchase-orders";
        String order = id(created(orders, Map.of("supplierId", supplier, "warehouseId", warehouse, "lines",
                List.of(Map.of("productId", product, "unitId", unit, "quantity", "20", "unitPrice", "10")))));
        ok(call(app, "POST", orders + "/" + order + "/submit", admin, null));
        ok(call(app, "POST", orders + "/" + order + "/approve", approver, null));
        ok(call(app, "POST", orders + "/" + order + "/order", admin, null));
        String receipt = id(created(orders + "/" + order + "/receipts",
                Map.of("lines", List.of(Map.of("orderLine", 1, "quantity", "20")))));
        ok(call(app, "POST", "/api/v1/procurement/goods-receipts/" + receipt + "/post", admin, null));
    }

    private static HttpResponse<String> send(String method, Call call, String token)
            throws IOException, InterruptedException {
        boolean withBody = call.body() != null && !method.equals("GET") && !method.equals("DELETE");
        HttpRequest.Builder request = TestApi.request(app, call.path())
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .method(method, withBody
                        ? HttpRequest.BodyPublishers.ofString(call.body())
                        : HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return TestApi.send(request);
    }

    private static void note(Endpoint endpoint, String who, HttpResponse<String> response) {
        report.computeIfAbsent(endpoint.key(), key -> new ArrayList<>())
                .add(who + "=" + (response == null ? "no record" : summary(response)));
    }

    private static String summary(HttpResponse<String> response) {
        String code = problemCode(response);
        return response.statusCode() + (code == null ? "" : " " + code);
    }

    private static String problemCode(HttpResponse<String> response) {
        if (!response.headers().firstValue("Content-Type").orElse("").contains("problem+json")) {
            return null;
        }
        JsonNode code = JSON.readTree(response.body()).get("code");
        return code == null ? null : code.asString();
    }

    private static void activateEveryModule() throws Exception {
        List<String> modules = new ArrayList<>();
        json(ok(get(app, "/api/v1/platform/modules", admin))).valueStream()
                .forEach(module -> modules.add(module.get("id").asString()));
        activate(modules);
    }

    /** Activates the modules, each after those it needs. */
    private static void activate(List<String> modules) throws Exception {
        List<String> left = new ArrayList<>(modules);
        for (int round = 0; round < 10 && !left.isEmpty(); round++) {
            for (String module : List.copyOf(left)) {
                int status = call(app, "POST", "/api/v1/platform/modules/" + module + "/activate", admin, null)
                        .statusCode();
                if (status == 200) {
                    left.remove(module);
                }
            }
        }
        assertThat(left).as("modules that would not activate").isEmpty();
    }

    /** Deactivates every active module, dependents first, and returns them in that order. */
    private static List<String> deactivateEveryModule() throws Exception {
        List<String> active = new ArrayList<>();
        json(ok(get(app, "/api/v1/platform/modules", admin))).valueStream()
                .filter(module -> module.get("activationStatus").asString().equals("ACTIVE"))
                .forEach(module -> active.add(module.get("id").asString()));
        List<String> done = new ArrayList<>();
        for (int round = 0; round < 10 && done.size() < active.size(); round++) {
            for (String module : active) {
                if (!done.contains(module) && call(app, "POST",
                        "/api/v1/platform/modules/" + module + "/deactivate", admin, null).statusCode() == 200) {
                    done.add(module);
                }
            }
        }
        assertThat(done).as("modules switched off").hasSameSizeAs(active);
        return done.reversed();
    }

    /** A new user with no permissions, or with every permission there is. */
    private static String user(UUID organizationId, boolean everything, String... permissions) throws Exception {
        String name = "user-" + UUID.randomUUID().toString().substring(0, 8);
        String id = id(ok(call(app, "POST", "/api/v1/platform/users", admin,
                Map.of("username", name, "email", name + "@example.com", "password", PASSWORD)), 201));
        PermissionRepository catalog = app.getBean(PermissionRepository.class);
        Role role = app.getBean(RoleRepository.class).save(new Role(name, name, name, organizationId));
        RolePermissionRepository grants = app.getBean(RolePermissionRepository.class);
        if (everything) {
            catalog.findAll().forEach(permission -> grants.save(new RolePermission(role, permission)));
        }
        for (String key : permissions) {
            grants.save(new RolePermission(role, catalog.findByKey(key).orElseThrow()));
        }
        if (!organizationId.equals(organization)) {
            jdbc.sql("update user_organizations set organization_id = :organization where user_id = :user")
                    .param("organization", organizationId).param("user", UUID.fromString(id)).update();
        }
        jdbc.sql("insert into user_roles values (:id, :user, :role, now())")
                .param("id", UUID.randomUUID()).param("user", UUID.fromString(id)).param("role", role.getId()).update();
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
