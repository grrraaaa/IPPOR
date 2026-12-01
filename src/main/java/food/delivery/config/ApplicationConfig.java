package food.delivery.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

/**
 * Loads and validates external Food Delivery configuration (dev / test).
 * Priority for config path: -Dapp.config > APP_CONFIG > -Dapp.env / APP_ENV > config/dev.properties.
 * Secret is loaded only from -Dapp.admin.promo.secret or APP_ADMIN_PROMO_SECRET (never from config files).
 */
public final class ApplicationConfig {

    public static final String PROP_CONFIG_PATH = "app.config";
    public static final String ENV_CONFIG_PATH = "APP_CONFIG";
    public static final String PROP_ENV = "app.env";
    public static final String ENV_NAME = "APP_ENV";
    public static final String PROP_ADMIN_SECRET = "app.admin.promo.secret";
    public static final String ENV_ADMIN_SECRET = "APP_ADMIN_PROMO_SECRET";

    private static final Logger LOG = LoggerFactory.getLogger(ApplicationConfig.class);
    private static final Set<String> ALLOWED_ENVIRONMENTS = Collections.unmodifiableSet(
        new HashSet<>(Arrays.asList("dev", "test")));

    private static final String DEFAULT_CONFIG_PATH = "config/dev.properties";
    private static final String DEFAULT_APP_NAME = "FoodDelivery";
    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 8081;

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
        Path configPath = resolveConfigPath();
        String secret = resolveAdminPromoSecret();
        return load(configPath, secret);
    }

    public static ApplicationConfig load(Path configPath, String adminPromoSecret) {
        if (configPath == null) {
            LOG.error("Configuration check failed: config file path is not specified");
            throw new IllegalArgumentException("Configuration file path is not specified");
        }
        if (!Files.isRegularFile(configPath)) {
            LOG.error("Configuration check failed: file not found at '{}'", configPath);
            throw new IllegalArgumentException("Configuration file not found: " + configPath);
        }

        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(configPath)) {
            props.load(in);
        } catch (IOException e) {
            LOG.error("Configuration check failed: unable to read '{}'", configPath, e);
            throw new IllegalArgumentException("Unable to read configuration file: " + configPath, e);
        }

        ApplicationConfig config = fromProperties(props, adminPromoSecret);
        LOG.info("Configuration loaded from '{}': env={}, app={}, minOrderAmount={}, deliveryFee={}, "
                + "host={}:{}, adminPromoSecret={}",
            configPath, config.environment, config.appName, config.minOrderAmount, config.deliveryFee,
            config.host, config.port, config.hasAdminPromoSecret() ? "configured" : "not configured");
        return config;
    }

    public static ApplicationConfig fromProperties(Properties props, String adminPromoSecret) {
        if (props == null) {
            throw new IllegalArgumentException("Properties must not be null");
        }

        String env = requireNonBlank(props, "app.environment");
        if (!ALLOWED_ENVIRONMENTS.contains(env)) {
            LOG.error("Configuration check failed: unsupported app.environment='{}' (allowed: {})",
                env, ALLOWED_ENVIRONMENTS);
            throw new IllegalArgumentException(
                "Unsupported app.environment: '" + env + "'. Allowed: " + ALLOWED_ENVIRONMENTS);
        }

        double minOrderAmount = requirePositiveDouble(props, "delivery.min.order.amount");
        double deliveryFee = requireNonNegativeDouble(props, "delivery.fee");

        String appName = optionalString(props, "app.name", DEFAULT_APP_NAME);
        String host = overrideString("delivery.host",
            optionalString(props, "delivery.host", DEFAULT_HOST));
        int port = optionalPort(props, "delivery.port", DEFAULT_PORT);

        String normalizedSecret = (adminPromoSecret != null && !adminPromoSecret.trim().isEmpty())
            ? adminPromoSecret.trim()
            : null;

        return new ApplicationConfig(env, appName, host, port, minOrderAmount, deliveryFee, normalizedSecret);
    }

    static Path resolveConfigPath() {
        String sysPath = System.getProperty(PROP_CONFIG_PATH);
        if (sysPath != null) {
            if (sysPath.trim().isEmpty()) {
                LOG.error("Configuration check failed: -D{} is empty", PROP_CONFIG_PATH);
                throw new IllegalArgumentException("System property -D" + PROP_CONFIG_PATH + " is empty");
            }
            LOG.info("Using configuration path from -D{}: {}", PROP_CONFIG_PATH, sysPath.trim());
            return Paths.get(sysPath.trim());
        }

        String envPath = System.getenv(ENV_CONFIG_PATH);
        if (envPath != null && !envPath.trim().isEmpty()) {
            LOG.info("Using configuration path from {}: {}", ENV_CONFIG_PATH, envPath.trim());
            return Paths.get(envPath.trim());
        }

        String envName = System.getProperty(PROP_ENV);
        if (envName == null || envName.trim().isEmpty()) {
            envName = System.getenv(ENV_NAME);
        }
        if (envName != null && !envName.trim().isEmpty()) {
            String trimmed = envName.trim();
            if (!ALLOWED_ENVIRONMENTS.contains(trimmed)) {
                LOG.error("Configuration check failed: unsupported environment '{}'", trimmed);
                throw new IllegalArgumentException(
                    "Unsupported environment: '" + trimmed + "'. Allowed: " + ALLOWED_ENVIRONMENTS);
            }
            Path resolved = Paths.get("config", trimmed + ".properties");
            LOG.info("Resolved configuration path from environment '{}': {}", trimmed, resolved);
            return resolved;
        }

        LOG.info("No explicit config path provided; using default '{}'", DEFAULT_CONFIG_PATH);
        return Paths.get(DEFAULT_CONFIG_PATH);
    }

    private static String resolveAdminPromoSecret() {
        String sysSecret = System.getProperty(PROP_ADMIN_SECRET);
        if (sysSecret != null && !sysSecret.trim().isEmpty()) {
            return sysSecret.trim();
        }
        String envSecret = System.getenv(ENV_ADMIN_SECRET);
        if (envSecret != null && !envSecret.trim().isEmpty()) {
            return envSecret.trim();
        }
        return null;
    }

    private static String requireNonBlank(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            LOG.error("Configuration check failed: missing required parameter '{}'", key);
            throw new IllegalArgumentException("Missing required configuration parameter: " + key);
        }
        return value.trim();
    }

    private static double requirePositiveDouble(Properties props, String key) {
        String raw = requireNonBlank(props, key);
        double parsed;
        try {
            parsed = Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            LOG.error("Configuration check failed: parameter '{}' has non-numeric value '{}'", key, raw);
            throw new IllegalArgumentException("Invalid numeric value for '" + key + "': " + raw, e);
        }
        if (Double.isNaN(parsed) || Double.isInfinite(parsed) || parsed <= 0.0) {
            LOG.error("Configuration check failed: parameter '{}' must be > 0, got {}", key, parsed);
            throw new IllegalArgumentException("Parameter '" + key + "' must be > 0, got: " + parsed);
        }
        return parsed;
    }

    private static double requireNonNegativeDouble(Properties props, String key) {
        String raw = requireNonBlank(props, key);
        double parsed;
        try {
            parsed = Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            LOG.error("Configuration check failed: parameter '{}' has non-numeric value '{}'", key, raw);
            throw new IllegalArgumentException("Invalid numeric value for '" + key + "': " + raw, e);
        }
        if (Double.isNaN(parsed) || Double.isInfinite(parsed) || parsed < 0.0) {
            LOG.error("Configuration check failed: parameter '{}' must be >= 0, got {}", key, parsed);
            throw new IllegalArgumentException("Parameter '" + key + "' must be >= 0, got: " + parsed);
        }
        return parsed;
    }

    private static String optionalString(Properties props, String key, String defaultValue) {
        String value = props.getProperty(key);
        return (value == null || value.trim().isEmpty()) ? defaultValue : value.trim();
    }

    private static String overrideString(String sysPropKey, String fallback) {
        String override = System.getProperty(sysPropKey);
        return (override != null && !override.trim().isEmpty()) ? override.trim() : fallback;
    }

    private static int optionalPort(Properties props, String key, int defaultValue) {
        String raw = props.getProperty(key);
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            LOG.error("Configuration check failed: parameter '{}' has non-integer value '{}'", key, raw);
            throw new IllegalArgumentException("Invalid integer value for '" + key + "': " + raw, e);
        }
        if (parsed < 1 || parsed > 65535) {
            LOG.error("Configuration check failed: parameter '{}' out of range 1..65535, got {}", key, parsed);
            throw new IllegalArgumentException("Parameter '" + key + "' must be in 1..65535, got: " + parsed);
        }
        return parsed;
    }

    public String getEnvironment() {
        return environment;
    }

    public String getAppName() {
        return appName;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public double getMinOrderAmount() {
        return minOrderAmount;
    }

    public double getDeliveryFee() {
        return deliveryFee;
    }

    public boolean hasAdminPromoSecret() {
        return adminPromoSecret != null;
    }

    public boolean verifyAdminPromoSecret(String candidate) {
        if (adminPromoSecret == null || candidate == null || candidate.trim().isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(
            adminPromoSecret.getBytes(StandardCharsets.UTF_8),
            candidate.trim().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String toString() {
        return "ApplicationConfig{env='" + environment + "', app='" + appName + "', minOrderAmount="
            + minOrderAmount + ", deliveryFee=" + deliveryFee + ", host='" + host + "', port=" + port
            + ", adminPromoSecret=" + (hasAdminPromoSecret() ? "configured" : "not configured") + "}";
    }
}
