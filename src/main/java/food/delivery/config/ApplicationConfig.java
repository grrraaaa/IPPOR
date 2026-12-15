package food.delivery.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

public final class ApplicationConfig {

    public static final String ENV_ADMIN_SECRET = "APP_ADMIN_PROMO_SECRET";

    private static final Logger LOG = LoggerFactory.getLogger(ApplicationConfig.class);

    private final String environment;
    private final String appName;
    private final String host;
    private final int port;
    private final double minOrderAmount;
    private final double deliveryFee;
    private final String adminPromoSecret;

    private ApplicationConfig(String environment, String appName, String host, int port,
                              double minOrderAmount, double deliveryFee, String adminPromoSecret) {
        this.environment = environment;
        this.appName = appName;
        this.host = host;
        this.port = port;
        this.minOrderAmount = minOrderAmount;
        this.deliveryFee = deliveryFee;
        this.adminPromoSecret = adminPromoSecret;
    }

    public static ApplicationConfig load() {
        String path = System.getenv("APP_CONFIG");
        if (path == null || path.trim().isEmpty()) {
            throw fail("APP_CONFIG is not set");
        }
        return load(Paths.get(path.trim()), System.getenv(ENV_ADMIN_SECRET));
    }

    public static ApplicationConfig load(Path configPath, String adminPromoSecret) {
        if (configPath == null || !Files.isRegularFile(configPath)) {
            throw fail("Configuration file not found: " + configPath);
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(configPath)) {
            props.load(in);
        } catch (IOException e) {
            throw fail("Unable to read configuration file: " + configPath, e);
        }
        ApplicationConfig config = fromProperties(props, adminPromoSecret);
        LOG.info("Loaded config from '{}': {}", configPath, config);
        return config;
    }

    public static ApplicationConfig fromProperties(Properties props, String adminPromoSecret) {
        String env = require(props, "app.environment");
        if (!"dev".equals(env) && !"test".equals(env)) {
            throw fail("Unsupported app.environment: " + env);
        }
        double minOrder = requireNumber(props, "delivery.min.order.amount", false);
        double fee = requireNumber(props, "delivery.fee", true);
        String appName = props.getProperty("app.name", "FoodDelivery").trim();
        String envHost = System.getenv("DELIVERY_HOST");
        String host = (envHost != null && !envHost.trim().isEmpty())
            ? envHost.trim() : props.getProperty("delivery.host", "127.0.0.1").trim();
        int port = parsePort(props.getProperty("delivery.port", "8081").trim());
        String secret = (adminPromoSecret == null || adminPromoSecret.trim().isEmpty())
            ? null : adminPromoSecret.trim();
        return new ApplicationConfig(env, appName, host, port, minOrder, fee, secret);
    }

    private static String require(Properties props, String key) {
        String value = props == null ? null : props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            throw fail("Missing required parameter: " + key);
        }
        return value.trim();
    }

    private static double requireNumber(Properties props, String key, boolean allowZero) {
        String raw = require(props, key);
        double value;
        try {
            value = Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            throw fail("Invalid number for " + key + ": " + raw, e);
        }
        if (Double.isNaN(value) || Double.isInfinite(value) || (allowZero ? value < 0 : value <= 0)) {
            throw fail("Invalid range for " + key + ": " + value);
        }
        return value;
    }

    private static int parsePort(String raw) {
        int port;
        try {
            port = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw fail("Invalid delivery.port: " + raw, e);
        }
        if (port < 1 || port > 65535) {
            throw fail("delivery.port out of range: " + port);
        }
        return port;
    }

    private static IllegalArgumentException fail(String msg) {
        LOG.error("Config error: {}", msg);
        return new IllegalArgumentException(msg);
    }

    private static IllegalArgumentException fail(String msg, Throwable cause) {
        LOG.error("Config error: {}", msg, cause);
        return new IllegalArgumentException(msg, cause);
    }

    public String getEnvironment() { return environment; }
    public String getAppName() { return appName; }
    public String getHost() { return host; }
    public int getPort() { return port; }
    public double getMinOrderAmount() { return minOrderAmount; }
    public double getDeliveryFee() { return deliveryFee; }
    public boolean hasAdminPromoSecret() { return adminPromoSecret != null; }

    public boolean verifyAdminPromoSecret(String candidate) {
        return adminPromoSecret != null && candidate != null && adminPromoSecret.equals(candidate.trim());
    }

    @Override
    public String toString() {
        return "ApplicationConfig{env=" + environment + ", minOrder=" + minOrderAmount
            + ", fee=" + deliveryFee + ", secret=" + (hasAdminPromoSecret() ? "set" : "none") + "}";
    }
}
