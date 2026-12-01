package food.delivery;

import food.delivery.config.ApplicationConfig;
import food.delivery.model.Customer;
import food.delivery.model.Dish;
import food.delivery.model.Order;
import food.delivery.repository.InMemoryOrderRepository;
import food.delivery.repository.OrderRepository;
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

class OrderServiceTest {

    private OrderRepository repo;
    private ApplicationConfig devConfig;
    private ApplicationConfig testConfig;
    private OrderService devService;
    private OrderService testService;
    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final Customer bob = new Customer(1, "Bob");
    private final Dish pizza = new Dish("Pizza", 300);
    private final Dish cola = new Dish("Cola", 100);
    private final Dish salad = new Dish("Salad", 150);
    private final Dish sushi = new Dish("Sushi", 450);

    @BeforeEach
    void setUp() {
        repo = new InMemoryOrderRepository();
        devConfig = ApplicationConfig.load(Paths.get("config/dev.properties"), "test-promo-secret");
        testConfig = ApplicationConfig.load(Paths.get("config/test.properties"), "test-promo-secret");
        devService = new OrderService(repo, registry, devConfig);
        testService = new OrderService(new InMemoryOrderRepository(), registry, testConfig);
    }

    @AfterEach
    void closeRegistry() {
        registry.close();
    }

    @Test
    void placeOrder_devConfig_addsDeliveryFeeToTotal() {
        Order order = devService.placeOrder(1, bob, Arrays.asList(pizza, cola, salad));
        assertEquals(550.0, order.getSubtotal());
        assertEquals(100.0, order.getDeliveryFee());
        assertEquals(650.0, order.getTotal());
        assertEquals(1, ((InMemoryOrderRepository) repo).size());
        assertTrue(registry.scrape().contains("application_operations_total 1.0\n"));
        assertTrue(registry.scrape().contains("application_operations_success_total 1.0\n"));
        assertTrue(registry.scrape().contains("application_operations_error_total 0.0\n"));
        assertTrue(registry.scrape().contains("food_delivery_orders_below_minimum_total 0.0\n"));
    }

    @Test
    void placeOrder_sameOrderDifferentEnvironments_changesBehavior() {
        // Subtotal 550: accepted in dev (min=300), rejected in test (min=800)
        Order devOrder = devService.placeOrder(1, bob, Arrays.asList(pizza, cola, salad));
        assertEquals(650.0, devOrder.getTotal());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> testService.placeOrder(1, bob, Arrays.asList(pizza, cola, salad)));
        assertTrue(ex.getMessage().toLowerCase().contains("minimum"));

        // Subtotal 900: accepted in test (min=800, fee=250 -> total 1150)
        Order testOrder = testService.placeOrder(2, bob, Arrays.asList(pizza, sushi, salad));
        assertEquals(900.0, testOrder.getSubtotal());
        assertEquals(250.0, testOrder.getDeliveryFee());
        assertEquals(1150.0, testOrder.getTotal());
    }

    @Test
    void placeOrder_emptyCart_fails() {
        assertThrows(IllegalArgumentException.class,
            () -> devService.placeOrder(1, bob, Collections.emptyList()));
    }

    @Test
    void placeOrder_belowMinimum_fails() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> devService.placeOrder(1, bob, Collections.singletonList(cola)));
        assertTrue(ex.getMessage().toLowerCase().contains("minimum"),
            "message should mention minimum, got: " + ex.getMessage());
        assertTrue(registry.scrape().contains("application_operations_error_total 1.0\n"));
        assertTrue(registry.scrape().contains("food_delivery_orders_below_minimum_total 1.0\n"));
    }

    @Test
    void placeOrder_repositoryFailure_rethrows() {
        OrderService broken = new OrderService(order -> {
            throw new IllegalStateException("Order storage is unavailable");
        }, registry, devConfig);
        assertThrows(IllegalStateException.class,
            () -> broken.placeOrder(2, bob, Arrays.asList(pizza, cola, salad)));
        assertTrue(registry.scrape().contains("application_operations_total 1.0\n"));
        assertTrue(registry.scrape().contains("application_operations_success_total 0.0\n"));
        assertTrue(registry.scrape().contains("application_operations_error_total 1.0\n"));
    }

    @Test
    void applyAdminPromoCode_validSecret_appliesDiscount() {
        Order order = devService.placeOrder(1, bob, Arrays.asList(pizza, sushi, salad));
        Order discounted = devService.applyAdminPromoCode(order, "ADMIN200", 200.0, "test-promo-secret");
        assertEquals(200.0, discounted.getDiscount());
        assertEquals(800.0, discounted.getTotal());
    }

    @Test
    void applyAdminPromoCode_invalidSecret_throwsSecurityException() {
        Order order = devService.placeOrder(1, bob, Arrays.asList(pizza, sushi, salad));
        assertThrows(SecurityException.class,
            () -> devService.applyAdminPromoCode(order, "ADMIN200", 200.0, "wrong-secret"));
    }

    @Test
    void applyAdminPromoCode_missingConfiguredSecret_throwsSecurityException() {
        ApplicationConfig noSecretConfig = ApplicationConfig.load(Paths.get("config/dev.properties"), null);
        OrderService serviceWithoutSecret = new OrderService(new InMemoryOrderRepository(), registry, noSecretConfig);
        Order order = serviceWithoutSecret.placeOrder(1, bob, Arrays.asList(pizza, sushi, salad));
        assertThrows(SecurityException.class,
            () -> serviceWithoutSecret.applyAdminPromoCode(order, "ADMIN200", 200.0, "anything"));
    }
}
