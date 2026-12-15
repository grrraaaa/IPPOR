package food.delivery;

import food.delivery.config.ApplicationConfig;
import food.delivery.model.Customer;
import food.delivery.model.Dish;
import food.delivery.model.Order;
import food.delivery.repository.InMemoryOrderRepository;
import food.delivery.service.NotificationService;
import food.delivery.service.OrderService;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderReliabilityTest {

    private InMemoryOrderRepository repo;
    private PrometheusMeterRegistry registry;
    private ApplicationConfig devConfig;
    private OrderService service;
    private final Customer alice = new Customer(1, "Alice");
    private final Dish pizza = new Dish("Pizza", 300);

    @BeforeEach
    void setUp() {
        repo = new InMemoryOrderRepository();
        registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        devConfig = ApplicationConfig.load(Paths.get("config/dev.properties"), "test-secret");
        service = new OrderService(repo, registry, devConfig);
    }

    @AfterEach
    void tearDown() {
        registry.close();
    }

    @Test
    void negativeQuantity_rejectedAndStatePreserved() {
        int before = repo.size();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.placeOrder(1, alice, pizza, -2));
        assertTrue(ex.getMessage().toLowerCase().contains("positive"));
        assertEquals(before, repo.size());
        assertTrue(registry.scrape().contains("application_operations_error_total 1.0\n"));
        assertTrue(registry.scrape().contains("application_errors_total 1.0\n"));
    }

    @Test
    void zeroQuantity_rejectedAndStatePreserved() {
        assertThrows(IllegalArgumentException.class, () -> service.placeOrder(1, alice, pizza, 0));
        assertEquals(0, repo.size());
    }

    @Test
    void zeroSumOrder_rejectedAndStatePreserved() {
        Dish freeItem = new Dish("Free Sample", 0.0);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.placeOrder(1, alice, Collections.singletonList(freeItem)));
        assertTrue(ex.getMessage().toLowerCase().contains("positive"));
        assertEquals(0, repo.size());
        assertTrue(registry.scrape().contains("application_errors_total 1.0\n"));
    }

    @Test
    void boundaryValues_minOrderAmount_dev300() {
        // 299 -> rejected
        assertThrows(IllegalArgumentException.class,
            () -> service.placeOrder(1, alice, Collections.singletonList(new Dish("NearMin", 299.0))));
        assertEquals(0, repo.size());

        // 300 (exact boundary) -> accepted, total = 300 + 100
        Order exact = service.placeOrder(2, alice, Collections.singletonList(new Dish("ExactMin", 300.0)));
        assertEquals(400.0, exact.getTotal());
        assertEquals(1, repo.size());

        // 301 -> accepted, total = 301 + 100
        Order above = service.placeOrder(3, alice, Collections.singletonList(new Dish("AboveMin", 301.0)));
        assertEquals(401.0, above.getTotal());
        assertEquals(2, repo.size());
    }

    @Test
    void boundaryValues_quantity_minusOneZeroOne() {
        assertThrows(IllegalArgumentException.class, () -> service.placeOrder(1, alice, pizza, -1));
        assertThrows(IllegalArgumentException.class, () -> service.placeOrder(2, alice, pizza, 0));
        Order one = service.placeOrder(3, alice, pizza, 1);
        assertEquals(400.0, one.getTotal());
        assertEquals(1, repo.size());
    }

    @Test
    void invalidParameters_nullCustomerOrNonPositiveIdOrNullDish_rejected() {
        assertThrows(IllegalArgumentException.class,
            () -> service.placeOrder(0, alice, Collections.singletonList(pizza)));
        assertThrows(IllegalArgumentException.class,
            () -> service.placeOrder(1, null, Collections.singletonList(pizza)));
        assertThrows(IllegalArgumentException.class,
            () -> service.placeOrder(2, alice, Arrays.asList(pizza, null)));
        assertEquals(0, repo.size());
        assertTrue(registry.scrape().contains("application_operations_error_total 3.0\n"));
    }

    @Test
    void failingNotificationService_orderSavedAndErrorRecorded() {
        NotificationService failing = msg -> {
            throw new IllegalStateException("Notification service is unavailable");
        };
        OrderService resilient = new OrderService(repo, registry, devConfig, failing);

        Order order = resilient.placeOrder(1, alice, pizza, 2);
        assertEquals(700.0, order.getTotal());
        assertEquals(1, repo.size());
        assertTrue(registry.scrape().contains("application_operations_success_total 1.0\n"));
        assertTrue(registry.scrape().contains("food_delivery_notifications_failed_total 1.0\n"));
        assertTrue(registry.scrape().contains("application_errors_total 1.0\n"));
    }

    @Test
    void recoveryAfterErrors_subsequentValidOrdersSucceed() {
        Order first = service.placeOrder(1, alice, pizza, 1);
        assertEquals(400.0, first.getTotal());

        assertThrows(IllegalArgumentException.class, () -> service.placeOrder(2, alice, pizza, -3));
        assertThrows(IllegalArgumentException.class,
            () -> service.placeOrder(3, alice, Collections.singletonList(new Dish("Small", 100.0))));

        Order second = service.placeOrder(4, alice, pizza, 2);
        assertEquals(700.0, second.getTotal());
        assertEquals(2, repo.size());
        assertTrue(registry.scrape().contains("application_operations_total 4.0\n"));
        assertTrue(registry.scrape().contains("application_operations_success_total 2.0\n"));
        assertTrue(registry.scrape().contains("application_operations_error_total 2.0\n"));
    }
}
