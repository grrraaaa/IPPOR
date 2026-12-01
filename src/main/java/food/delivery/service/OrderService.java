package food.delivery.service;

import food.delivery.config.ApplicationConfig;
import food.delivery.model.Customer;
import food.delivery.model.Dish;
import food.delivery.model.Order;
import food.delivery.repository.OrderRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;

/**
 * Food delivery order service configured via external ApplicationConfig (DI through constructor).
 */
public class OrderService {

    private static final Logger LOG = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository repository;
    private final ApplicationConfig config;
    private final Counter operations;
    private final Counter successes;
    private final Counter errors;
    private final Counter belowMinimum;

    public OrderService(OrderRepository repository, MeterRegistry registry, ApplicationConfig config) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.config = Objects.requireNonNull(config, "config");
        this.operations = registry.counter("application.operations");
        this.successes = registry.counter("application.operations.success");
        this.errors = registry.counter("application.operations.error");
        this.belowMinimum = registry.counter("food.delivery.orders.below.minimum");
    }

    public Order placeOrder(int id, Customer customer, List<Dish> dishes) {
        try {
            Order order = saveOrder(id, customer, dishes);
            successes.increment();
            return order;
        } catch (RuntimeException e) {
            errors.increment();
            throw e;
        } finally {
            operations.increment();
        }
    }

    public Order applyAdminPromoCode(Order order, String promoCode, double discountAmount, String providedSecret) {
        try {
            Order discounted = applyPromoInternal(order, promoCode, discountAmount, providedSecret);
            successes.increment();
            return discounted;
        } catch (RuntimeException e) {
            errors.increment();
            throw e;
        } finally {
            operations.increment();
        }
    }

    private Order saveOrder(int id, Customer customer, List<Dish> dishes) {
        if (dishes == null || dishes.isEmpty()) {
            LOG.warn("Delivery order #{} rejected: cart is empty", id);
            throw new IllegalArgumentException("Order must contain at least one dish");
        }
        LOG.info("Delivery order #{} received [env={}]: {} dish(es)",
            id, config.getEnvironment(), dishes.size());
        double subtotal = dishes.stream().mapToDouble(Dish::getPrice).sum();
        double minOrderAmount = config.getMinOrderAmount();
        if (subtotal < minOrderAmount) {
            belowMinimum.increment();
            LOG.warn("Delivery order #{} rejected: subtotal {} is below minimum {}",
                id, subtotal, minOrderAmount);
            throw new IllegalArgumentException(
                "Order subtotal " + subtotal + " is below minimum " + minOrderAmount);
        }
        double deliveryFee = config.getDeliveryFee();
        Order order = new Order(id, customer, dishes, deliveryFee, 0.0);
        try {
            repository.save(order);
        } catch (RuntimeException e) {
            LOG.error("Delivery order #{} failed: could not save order", id, e);
            throw e;
        }
        LOG.info("Delivery order #{} placed for '{}': subtotal={}, deliveryFee={}, total={}",
            id, customer.getName(), order.getSubtotal(), order.getDeliveryFee(), order.getTotal());
        return order;
    }

    private Order applyPromoInternal(Order order, String promoCode, double discountAmount, String providedSecret) {
        Objects.requireNonNull(order, "order");
        if (promoCode == null || promoCode.trim().isEmpty()) {
            throw new IllegalArgumentException("Promo code must not be empty");
        }
        if (discountAmount <= 0.0) {
            throw new IllegalArgumentException("Discount amount must be > 0");
        }
        if (!config.hasAdminPromoSecret()) {
            LOG.warn("Admin promo '{}' rejected for order #{}: admin promo secret is not configured",
                promoCode, order.getId());
            throw new SecurityException("Admin promo secret is not configured");
        }
        if (!config.verifyAdminPromoSecret(providedSecret)) {
            LOG.warn("Admin promo '{}' rejected for order #{}: invalid secret", promoCode, order.getId());
            throw new SecurityException("Invalid admin promo secret");
        }
        double totalDiscount = order.getDiscount() + discountAmount;
        Order updated = new Order(order.getId(), order.getCustomer(), order.getDishes(),
            order.getDeliveryFee(), totalDiscount);
        repository.save(updated);
        LOG.info("Admin promo '{}' applied to order #{}: discount={}, total={}",
            promoCode, updated.getId(), updated.getDiscount(), updated.getTotal());
        return updated;
    }
}
