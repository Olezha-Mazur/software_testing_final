package ru.mts.itmo.finalwork;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("assignment")
@Tag("db")
class DbStudentTest {
    @Test
    @DisplayName("DB01: Созданный заказ и его отмена видны в H2 через прямой SELECT")
    void DB01_savedOrderHasExpectedColumns() throws Exception {
        try (TestSupport t = new TestSupport(); var connection = t.app.database().connection()) {
            var response = t.request("POST", "/api/orders", "alice", """
                {"title":"  Книга  ","quantity":3}
                """);
            assertEquals(201, response.statusCode(), response::body);
            String id = App.JSON.readTree(response.body()).path("id").asText();
            Order saved = new Order(id, "alice", "Книга", 3, 2700, "NEW");
            assertEquals(saved, selectOrder(connection, id));

            var cancellation = t.request("POST", "/api/orders/" + id + "/cancel", "alice", null);
            assertEquals(200, cancellation.statusCode(), cancellation::body);
            assertEquals(new Order(id, "alice", "Книга", 3, 2700, "CANCELLED"),
                selectOrder(connection, id));
        }
    }

    @ParameterizedTest(name = "quantity = {0}")
    @ValueSource(ints = {0, 6})
    @Tag("smoke")
    @DisplayName("DB02: CHECK блокирует INSERT с количеством за пределами 1–5")
    void DB02_databaseRejectsInvalidQuantity(int quantity) throws Exception {
        try (TestSupport t = new TestSupport(); var connection = t.app.database().connection()) {
            Order invalid = new Order(UUID.randomUUID().toString(), "alice", "Книга", quantity, 1000, "NEW");

            SQLException error = assertThrows(SQLException.class, () -> insert(connection, invalid));
            assertEquals("23513", error.getSQLState());
            assertEmpty(connection);
        }
    }

    @Test
    @DisplayName("DB03: CHECK блокирует неизвестный статус заказа")
    void DB03_databaseRejectsUnknownStatus() throws Exception {
        try (TestSupport t = new TestSupport(); var connection = t.app.database().connection()) {
            Order invalid = new Order(UUID.randomUUID().toString(), "alice", "Книга", 1, 1000, "PENDING");

            SQLException error = assertThrows(SQLException.class, () -> insert(connection, invalid));
            assertEquals("23513", error.getSQLState());
            assertEmpty(connection);
        }
    }

    @Test
    @DisplayName("DB04: Второй INSERT с тем же ID отклоняется и сохраняет исходную запись")
    void DB04_databaseRejectsDuplicateId() throws Exception {
        try (TestSupport t = new TestSupport(); var connection = t.app.database().connection()) {
            String id = UUID.randomUUID().toString();
            Order original = new Order(id, "alice", "Книга", 1, 1000, "NEW");
            Order duplicate = new Order(id, "bob", "Карандаш", 2, 2000, "NEW");
            assertEquals(1, insert(connection, original));

            SQLException error = assertThrows(SQLException.class, () -> insert(connection, duplicate));
            assertEquals("23505", error.getSQLState());
            assertEquals(original, selectOrder(connection, id));
        }
    }

    private static Order selectOrder(Connection connection, String id) throws SQLException {
        try (var select = connection.prepareStatement("""
            SELECT id, owner, title, quantity, total_rub, status FROM orders WHERE id = ?
            """)) {
            select.setString(1, id);
            try (var rows = select.executeQuery()) {
                assertTrue(rows.next(), "Отсутствует заказ с ID " + id);
                Order order = new Order(rows.getString("id"), rows.getString("owner"), rows.getString("title"),
                    rows.getInt("quantity"), rows.getInt("total_rub"), rows.getString("status"));
                assertFalse(rows.next(), "ID должен указывать на единственную запись");
                return order;
            }
        }
    }

    private static int insert(Connection connection, Order order) throws SQLException {
        try (var insert = connection.prepareStatement("""
            INSERT INTO orders (id, owner, title, quantity, total_rub, status) VALUES (?, ?, ?, ?, ?, ?)
            """)) {
            insert.setString(1, order.id());
            insert.setString(2, order.owner());
            insert.setString(3, order.title());
            insert.setInt(4, order.quantity());
            insert.setInt(5, order.totalRub());
            insert.setString(6, order.status());
            return insert.executeUpdate();
        }
    }

    private static void assertEmpty(Connection connection) throws SQLException {
        try (var select = connection.prepareStatement("SELECT COUNT(*) FROM orders");
             var count = select.executeQuery()) {
            assertTrue(count.next());
            assertEquals(0, count.getInt(1));
        }
    }
}
