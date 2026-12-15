package food.delivery;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import food.delivery.config.ApplicationConfig;
import food.delivery.model.Customer;
import food.delivery.model.Dish;
import food.delivery.model.Order;
import food.delivery.repository.InMemoryOrderRepository;
import food.delivery.repository.OrderRepository;
import food.delivery.service.OrderService;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class Application {

    private static final Logger LOG = LoggerFactory.getLogger(Application.class);

    public static void main(String[] args) throws IOException {
        ApplicationConfig config;
        try {
            config = ApplicationConfig.load();
        } catch (IllegalArgumentException e) {
            LOG.error("Application startup aborted due to invalid configuration: {}", e.getMessage());
            System.exit(1);
            return;
        }

        if (args.length == 1 && "--check-config".equals(args[0])) {
            LOG.info("Configuration check passed: {}", config);
            return;
        }

        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        if (args.length == 1 && "--demo".equals(args[0])) {
            try {
                runDemo(config, registry);
            } finally {
                registry.close();
            }
            return;
        }

        OrderRepository repo = new InMemoryOrderRepository();
        OrderService service = new OrderService(repo, registry, config);
        OrderService failingNotifyService = new OrderService(repo, registry, config, msg -> {
            throw new IllegalStateException("Notification service is unavailable");
        });
        AtomicInteger orderIds = new AtomicInteger();
        Customer alice = new Customer(1, "Alice");
        Dish pizza = new Dish("Pizza", 300);
        Dish sushi = new Dish("Sushi", 450);

        HttpServer server = HttpServer.create(new InetSocketAddress(config.getHost(), config.getPort()), 0);
        server.createContext("/", exchange -> {
            switch (exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath()) {
                case "GET /metrics":
                    exchange.getResponseHeaders().set("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
                    respond(exchange, 200, registry.scrape());
                    break;
                case "POST /orders":
                    submitOrder(exchange, service, orderIds.incrementAndGet(), alice,
                        Arrays.asList(pizza, sushi, sushi));
                    break;
                case "POST /orders/below-minimum":
                    submitOrder(exchange, service, orderIds.incrementAndGet(), alice,
                        Collections.singletonList(new Dish("Cola", 100)));
                    break;
                case "POST /orders/invalid":
                    submitInvalidOrder(exchange, service, orderIds.incrementAndGet(), alice, pizza, -2);
                    break;
                case "POST /orders/notify-fail":
                    submitOrder(exchange, failingNotifyService, orderIds.incrementAndGet(), alice,
                        Arrays.asList(pizza, sushi, sushi));
                    break;
                default:
                    respond(exchange, 404, "Endpoint not found\n");
            }
        });
        server.start();
        LOG.info("{} listening on {}:{} [env={}, minOrderAmount={}, deliveryFee={}]",
            config.getAppName(), config.getHost(), config.getPort(),
            config.getEnvironment(), config.getMinOrderAmount(), config.getDeliveryFee());
    }

    private static void submitOrder(HttpExchange exchange, OrderService service, int id,
                                    Customer customer, List<Dish> dishes) throws IOException {
        Order order;
        try {
            order = service.placeOrder(id, customer, dishes);
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage() + "\n");
            return;
        } catch (RuntimeException e) {
            respond(exchange, 500, "Order could not be saved\n");
            return;
        }
        respond(exchange, 201, "Created order #" + order.getId() + ", total=" + order.getTotal() + "\n");
    }

    private static void submitInvalidOrder(HttpExchange exchange, OrderService service, int id,
                                           Customer customer, Dish dish, int quantity) throws IOException {
        try {
            service.placeOrder(id, customer, dish, quantity);
            respond(exchange, 201, "Created order #" + id + "\n");
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, e.getMessage() + "\n");
        }
    }

    private static void respond(HttpExchange exchange, int status, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        try {
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        } finally {
            exchange.close();
        }
    }

    private static void runDemo(ApplicationConfig config, PrometheusMeterRegistry registry) {
        OrderRepository repo = new InMemoryOrderRepository();
        OrderService service = new OrderService(repo, registry, config);

        Customer alice = new Customer(1, "Alice");
        Dish pizza = new Dish("Pizza", 300);
        Dish cola = new Dish("Cola", 100);
        Dish salad = new Dish("Salad", 150);
        Dish sushi = new Dish("Sushi", 450);

        LOG.info("Starting {} demo [env={}, minOrderAmount={}, deliveryFee={}]",
            config.getAppName(), config.getEnvironment(), config.getMinOrderAmount(), config.getDeliveryFee());

        // Order #1: subtotal 550 (accepted in dev where min=300, rejected in test where min=800)
        Order mediumOrder = placeOrder(service, 1, alice, Arrays.asList(pizza, cola, salad));
        boolean expectMediumAccepted = 550.0 >= config.getMinOrderAmount();
        if (expectMediumAccepted != (mediumOrder != null)) {
            throw new IllegalStateException("Smoke check failed: unexpected result for order #1");
        }

        // Order #2: subtotal 900 (accepted in both dev and test, final total depends on deliveryFee)
        Order largeOrder = placeOrder(service, 2, alice, Arrays.asList(pizza, sushi, salad));
        if (largeOrder == null || largeOrder.getTotal() != 900.0 + config.getDeliveryFee()) {
            throw new IllegalStateException("Smoke check failed: unexpected total for order #2");
        }

        // Order #3: subtotal 100 (below minimum in both dev and test)
        Order smallOrder = placeOrder(service, 3, alice, Collections.singletonList(cola));
        if (100.0 < config.getMinOrderAmount() && smallOrder != null) {
            throw new IllegalStateException("Smoke check failed: order #3 below minimum must be rejected");
        }

        // Admin promo code scenario using secret from environment/Jenkins Credentials
        if (config.hasAdminPromoSecret()) {
            Order discounted = service.applyAdminPromoCode(
                largeOrder, "ADMIN200", 200.0, System.getenv(ApplicationConfig.ENV_ADMIN_SECRET));
            LOG.info("DEMO RESULT: admin promo applied to order #{}, final total={}",
                discounted.getId(), discounted.getTotal());
        } else {
            LOG.info("DEMO RESULT: admin promo skipped (no {} secret provided)",
                ApplicationConfig.ENV_ADMIN_SECRET);
        }
        LOG.info("SMOKE CHECK PASSED [env={}, minOrder={}, deliveryFee={}]",
            config.getEnvironment(), config.getMinOrderAmount(), config.getDeliveryFee());
    }

    private static Order placeOrder(OrderService service, int id, Customer customer, List<Dish> dishes) {
        try {
            Order order = service.placeOrder(id, customer, dishes);
            LOG.info("ACCEPTED order #{} for {}: subtotal={}, deliveryFee={}, total={}",
                order.getId(), order.getCustomer().getName(),
                order.getSubtotal(), order.getDeliveryFee(), order.getTotal());
            return order;
        } catch (RuntimeException e) {
            LOG.info("REJECTED order #{}: {}", id, e.getMessage());
            return null;
        }
    }
}
