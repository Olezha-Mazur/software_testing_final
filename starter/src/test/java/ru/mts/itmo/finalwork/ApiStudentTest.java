package ru.mts.itmo.finalwork;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("assignment")
@Tag("api")
class ApiStudentTest {
    private static final String ORDERS = "/api/orders";
    private static final String BOOK = "Книга для Алисы";

    @ParameterizedTest(name = "{0}")
    @MethodSource("validOrders")
    @DisplayName("API01: Создание возвращает заказ, доступный владельцу по UUID")
    void API01_createOrderOverHttp(String testCase, String title, int quantity, int total) throws Exception {
        try (TestSupport t = new TestSupport()) {
            JsonNode created = create(t, "alice", title, quantity);
            String id = created.path("id").asText();
            String path = ORDERS + "/" + id;
            JsonNode expected = App.JSON.createObjectNode()
                .put("id", id)
                .put("owner", "alice")
                .put("title", title.strip())
                .put("quantity", quantity)
                .put("totalRub", total)
                .put("status", "NEW");

            assertEquals(id, UUID.fromString(id).toString());
            assertEquals(expected, created);
            assertEquals(expected, json(t.request("GET", path, "alice", null), 200));
        }
    }

    static Stream<Arguments> validOrders() {
        return Stream.of(
            Arguments.of("Название 1, количество 1", "  Я  ", 1, 1000),
            Arguments.of("Порог скидки 3", "  Книга  ", 3, 2700),
            Arguments.of("Название 80, количество 5", "  " + "А".repeat(80) + "  ", 5, 4500)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidOrders")
    @DisplayName("API02: Некорректный JSON или значения отклоняются без создания заказа")
    void API02_invalidQuantityIsRejected(String testCase, String body) throws Exception {
        try (TestSupport t = new TestSupport()) {
            JsonNode original = create(t, "alice", BOOK, 1);

            assertError(t.request("POST", ORDERS, "alice", body), 400, "VALIDATION");
            assertEquals(App.JSON.createArrayNode().add(original), list(t, "alice"));
        }
    }

    static Stream<Arguments> invalidOrders() {
        return Stream.of(
            Arguments.of("Количество 6", orderBody(BOOK, 6)),
            Arguments.of("Количество 0", orderBody(BOOK, 0)),
            Arguments.of("Название только из пробелов", orderBody("   ", 1)),
            Arguments.of("Название 81 после strip", orderBody("  " + "А".repeat(81) + "  ", 1)),
            Arguments.of("Дробное количество", "{\"title\":\"Книга\",\"quantity\":2.5}"),
            Arguments.of("Число в строке", "{\"title\":\"Книга\",\"quantity\":\"3\"}"),
            Arguments.of("Количество null", "{\"title\":\"Книга\",\"quantity\":null}"),
            Arguments.of("Название null", "{\"title\":null,\"quantity\":3}"),
            Arguments.of("Количество отсутствует", "{\"title\":\"Книга\"}"),
            Arguments.of("Название отсутствует", "{\"quantity\":3}"),
            Arguments.of("Пустое тело", ""),
            Arguments.of("Обрыв JSON", "{\"title\":\"Книга\",\"quantity\":")
        );
    }

    @Test
    @Tag("smoke")
    @DisplayName("API03: Чужой заказ скрыт, отсутствующий заказ возвращает 404")
    void API03_anotherUserCannotRead() throws Exception {
        try (TestSupport t = new TestSupport()) {
            JsonNode order = create(t, "alice", BOOK, 3);
            String path = ORDERS + "/" + order.path("id").asText();

            HttpResponse<String> denied = t.request("GET", path, "bob", null);
            assertError(denied, 403, "FORBIDDEN");
            assertFalse(denied.body().contains(BOOK));
            assertFalse(denied.body().contains(order.path("id").asText()));
            assertEquals(order, json(t.request("GET", path, "alice", null), 200));
            assertError(t.request("GET", ORDERS + "/" + UUID.randomUUID(), "alice", null),
                404, "NOT_FOUND");
        }
    }

    @Test
    @DisplayName("API04: Список каждого пользователя содержит только его собственный заказ")
    void API04_listIsScopedToOwner() throws Exception {
        try (TestSupport t = new TestSupport()) {
            JsonNode aliceOrder = create(t, "alice", BOOK, 1);
            JsonNode bobOrder = create(t, "bob", "Книга для Бориса", 5);

            assertEquals(App.JSON.createArrayNode().add(aliceOrder), list(t, "alice"));
            assertEquals(App.JSON.createArrayNode().add(bobOrder), list(t, "bob"));
        }
    }

    @Test
    @DisplayName("API05: Отмена доступна владельцу один раз, чужая отмена сохраняет заказ NEW")
    void API05_cancelEnforcesOwnerAndState() throws Exception {
        try (TestSupport t = new TestSupport()) {
            JsonNode original = create(t, "alice", BOOK, 3);
            String path = ORDERS + "/" + original.path("id").asText();
            String cancel = path + "/cancel";

            assertError(t.request("POST", cancel, "bob", null), 403, "FORBIDDEN");
            assertEquals("NEW", original.path("status").asText());
            assertEquals(original, json(t.request("GET", path, "alice", null), 200));

            ObjectNode cancelled = original.deepCopy();
            cancelled.put("status", "CANCELLED");
            assertEquals(cancelled, json(t.request("POST", cancel, "alice", null), 200));
            assertError(t.request("POST", cancel, "alice", null), 409, "ALREADY_CANCELLED");
            assertEquals(cancelled, json(t.request("GET", path, "alice", null), 200));
            assertError(t.request("POST", ORDERS + "/" + UUID.randomUUID() + "/cancel", "alice", null),
                404, "NOT_FOUND");
        }
    }

    @ParameterizedTest(name = "Токен: {0}")
    @ValueSource(strings = "unknown")
    @NullSource
    @DisplayName("API06: Без действующего токена операции с заказами недоступны")
    void API06_orderEndpointsRequireToken(String user) throws Exception {
        try (TestSupport t = new TestSupport()) {
            JsonNode original = create(t, "alice", BOOK, 1);
            String path = ORDERS + "/" + original.path("id").asText();

            assertAll(
                () -> assertError(t.request("GET", ORDERS, user, null), 401, "UNAUTHORIZED"),
                () -> assertError(t.request("POST", ORDERS, user, orderBody(BOOK, 1)), 401, "UNAUTHORIZED"),
                () -> assertError(t.request("GET", path, user, null), 401, "UNAUTHORIZED"),
                () -> assertError(t.request("POST", path + "/cancel", user, null), 401, "UNAUTHORIZED")
            );
            assertEquals(App.JSON.createArrayNode().add(original), list(t, "alice"));
        }
    }

    private static JsonNode create(TestSupport t, String user, String title, int quantity) throws Exception {
        return json(t.request("POST", ORDERS, user, orderBody(title, quantity)), 201);
    }

    private static String orderBody(String title, int quantity) {
        return App.JSON.createObjectNode().put("title", title).put("quantity", quantity).toString();
    }

    private static JsonNode list(TestSupport t, String user) throws Exception {
        return json(t.request("GET", ORDERS, user, null), 200);
    }

    private static JsonNode json(HttpResponse<String> response, int status) throws Exception {
        assertEquals(status, response.statusCode(), response::body);
        return App.JSON.readTree(response.body());
    }

    private static void assertError(HttpResponse<String> response, int status, String code) throws Exception {
        JsonNode error = json(response, status);
        assertTrue(error.isObject());
        assertEquals(2, error.size(), response::body);
        assertEquals(code, error.path("code").textValue());
        assertTrue(error.path("message").isTextual() && !error.path("message").asText().isBlank());
    }
}
