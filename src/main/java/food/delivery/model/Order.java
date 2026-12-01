package food.delivery.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class Order {
    private final int id;
    private final Customer customer;
    private final List<Dish> dishes;
    private final double subtotal;
    private final double deliveryFee;
    private final double discount;
    private final double total;

    public Order(int id, Customer customer, List<Dish> dishes) {
        this(id, customer, dishes, 0.0, 0.0);
    }

    public Order(int id, Customer customer, List<Dish> dishes, double deliveryFee, double discount) {
        this.id = id;
        this.customer = Objects.requireNonNull(customer, "customer");
        this.dishes = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(dishes, "dishes")));
        this.subtotal = this.dishes.stream().mapToDouble(Dish::getPrice).sum();
        this.deliveryFee = deliveryFee;
        this.discount = discount;
        this.total = Math.max(0.0, this.subtotal + this.deliveryFee - this.discount);
    }

    public int getId() {
        return id;
    }

    public Customer getCustomer() {
        return customer;
    }

    public List<Dish> getDishes() {
        return dishes;
    }

    public double getSubtotal() {
        return subtotal;
    }

    public double getDeliveryFee() {
        return deliveryFee;
    }

    public double getDiscount() {
        return discount;
    }

    public double getTotal() {
        return total;
    }
}
