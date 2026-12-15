package ru.mts.itmo.finalwork;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("assignment")
@Tag("ui")
class UiStudentTest {
    @Test
    @Tag("smoke")
    @DisplayName("UI01: В браузере можно создать заказ, открыть детали и отменить без перезагрузки")
    void UI01_createAndCancelInBrowser() throws Exception {
        try (TestSupport t = new TestSupport()) {
            Page page = t.page();
            String title = "Учебная книга";
            page.getByLabel("Название заказа").fill(title);
            page.getByLabel("Количество").fill("3");
            button(page, "Создать заказ").click();

            Locator alert = page.getByRole(AriaRole.ALERT);
            Locator row = page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
                page.getByRole(AriaRole.CELL, new Page.GetByRoleOptions().setName(title).setExact(true))));
            assertThat(alert).hasText("Заказ создан");
            assertThat(row).hasCount(1);
            Locator cells = row.getByRole(AriaRole.CELL);
            assertThat(cells.nth(1)).hasText("3");
            assertThat(cells.nth(2)).hasText("2700");
            assertThat(cells.nth(3)).hasText("NEW");

            row.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Подробнее").setExact(true)).click();
            Locator details = page.getByLabel("Детали заказа");
            assertThat(details).containsText(title);
            var displayed = App.JSON.readTree(details.innerText());
            assertEquals(row.getAttribute("data-id"), displayed.path("id").textValue());
            assertEquals("alice", displayed.path("owner").textValue());
            assertEquals(2700, displayed.path("totalRub").intValue());
            assertEquals("NEW", displayed.path("status").textValue());

            Object navigationStart = page.evaluate("performance.timeOrigin");
            Locator cancel = row.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Отменить").setExact(true));
            cancel.click();
            assertThat(alert).hasText("Заказ отменён");
            assertThat(cells.nth(3)).hasText("CANCELLED");
            assertThat(cancel).isDisabled();
            assertEquals(navigationStart, page.evaluate("performance.timeOrigin"));
        }
    }

    @Test
    @DisplayName("UI02: Серверная ошибка пустого названия показана, таблица остаётся пустой")
    void UI02_showServerValidationError() throws Exception {
        try (TestSupport t = new TestSupport()) {
            Page page = t.page();
            Locator rows = page.locator("#orders tr");
            assertThat(rows).hasCount(0);
            page.getByLabel("Название заказа").fill("");

            Response response = page.waitForResponse(
                result -> result.url().equals(t.app.baseUrl() + "/api/orders")
                    && result.request().method().equals("POST"),
                () -> button(page, "Создать заказ").click());
            assertEquals(400, response.status());
            var error = App.JSON.readTree(response.text());
            assertEquals("VALIDATION", error.path("code").textValue());
            assertEquals("Название: от 1 до 80 символов после удаления пробелов по краям",
                error.path("message").textValue());
            assertThat(page.getByRole(AriaRole.ALERT)).hasText(error.path("message").textValue());
            assertThat(rows).hasCount(0);
        }
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }
}
