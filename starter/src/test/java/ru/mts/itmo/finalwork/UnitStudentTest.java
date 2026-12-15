package ru.mts.itmo.finalwork;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("assignment")
@Tag("unit")
class UnitStudentTest {
    @Test
    @DisplayName("UT01: Одна единица стоит 1000 рублей")
    void UT01_oneItemPrice() {
        assertEquals(1000, OrderService.totalRub(1));
    }

    @ParameterizedTest(name = "{0} ед. → {1} руб.")
    @CsvSource({"2, 2000", "3, 2700", "4, 3600", "5, 4500"})
    @DisplayName("UT02: Сумма на границе скидки и до верхней границы количества")
    void UT02_discountBoundary(int quantity, int expectedTotal) {
        assertEquals(expectedTotal, OrderService.totalRub(quantity));
    }

    @Test
    @DisplayName("UT03: Нулевое количество отклоняется до обращения к репозиторию")
    void UT03_invalidQuantityDoesNotWrite() {
        OrderRepository repository = mock(OrderRepository.class);
        OrderService service = new OrderService(repository);

        assertThrows(IllegalArgumentException.class, () -> service.create("alice", "Книга", 0));
        verifyNoInteractions(repository);
    }
}
