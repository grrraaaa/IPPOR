package food.delivery;

import food.delivery.config.ApplicationConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationConfigTest {

    @Test
    void load_devProperties_parsesAllValues() {
        ApplicationConfig config = ApplicationConfig.load(Paths.get("config/dev.properties"), "dummy-secret");
        assertEquals("dev", config.getEnvironment());
        assertEquals("FoodDelivery", config.getAppName());
        assertEquals(300.0, config.getMinOrderAmount());
        assertEquals(100.0, config.getDeliveryFee());
        assertEquals(8081, config.getPort());
        assertTrue(config.hasAdminPromoSecret());
        assertTrue(config.verifyAdminPromoSecret("dummy-secret"));
        assertFalse(config.verifyAdminPromoSecret("other"));
        assertFalse(config.toString().contains("dummy-secret"));
    }

    @Test
    void load_testProperties_parsesDifferentValues() {
        ApplicationConfig config = ApplicationConfig.load(Paths.get("config/test.properties"), null);
        assertEquals("test", config.getEnvironment());
        assertEquals(800.0, config.getMinOrderAmount());
        assertEquals(250.0, config.getDeliveryFee());
        assertEquals(8082, config.getPort());
        assertFalse(config.hasAdminPromoSecret());
    }

    @Test
    void load_nonExistentFile_throwsIllegalArgumentException() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> ApplicationConfig.load(Paths.get("config/does-not-exist.properties"), null));
        assertTrue(ex.getMessage().contains("not found"));
    }

    @Test
    void fromProperties_missingRequiredMinOrderAmount_throws() {
        Properties props = validProperties();
        props.remove("delivery.min.order.amount");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> ApplicationConfig.fromProperties(props, null));
        assertTrue(ex.getMessage().contains("delivery.min.order.amount"));
    }

    @Test
    void fromProperties_nonNumericMinOrderAmount_throws() {
        Properties props = validProperties();
        props.setProperty("delivery.min.order.amount", "abc");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> ApplicationConfig.fromProperties(props, null));
        assertTrue(ex.getMessage().contains("delivery.min.order.amount"));
    }

    @Test
    void fromProperties_zeroOrNegativeMinOrderAmount_throws() {
        Properties propsZero = validProperties();
        propsZero.setProperty("delivery.min.order.amount", "0");
        assertThrows(IllegalArgumentException.class, () -> ApplicationConfig.fromProperties(propsZero, null));

        Properties propsNeg = validProperties();
        propsNeg.setProperty("delivery.min.order.amount", "-100");
        assertThrows(IllegalArgumentException.class, () -> ApplicationConfig.fromProperties(propsNeg, null));
    }

    @Test
    void fromProperties_negativeDeliveryFee_throws() {
        Properties props = validProperties();
        props.setProperty("delivery.fee", "-50");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> ApplicationConfig.fromProperties(props, null));
        assertTrue(ex.getMessage().contains("delivery.fee"));
    }

    @Test
    void fromProperties_unsupportedEnvironment_throws() {
        Properties props = validProperties();
        props.setProperty("app.environment", "staging");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> ApplicationConfig.fromProperties(props, null));
        assertTrue(ex.getMessage().contains("staging"));
    }

    @Test
    void fromProperties_invalidPort_throws() {
        Properties props = validProperties();
        props.setProperty("delivery.port", "99999");
        assertThrows(IllegalArgumentException.class, () -> ApplicationConfig.fromProperties(props, null));
    }

    @Test
    void load_externalFileModifiedWithoutRebuild_readsUpdatedValues(@TempDir Path tempDir) throws IOException {
        Path external = tempDir.resolve("custom.properties");
        Files.write(external, ("app.environment=dev\n"
            + "delivery.min.order.amount=400\n"
            + "delivery.fee=50\n").getBytes(StandardCharsets.UTF_8));
        ApplicationConfig first = ApplicationConfig.load(external, null);
        assertEquals(400.0, first.getMinOrderAmount());
        assertEquals(50.0, first.getDeliveryFee());

        Files.write(external, ("app.environment=dev\n"
            + "delivery.min.order.amount=600\n"
            + "delivery.fee=120\n").getBytes(StandardCharsets.UTF_8));
        ApplicationConfig second = ApplicationConfig.load(external, null);
        assertEquals(600.0, second.getMinOrderAmount());
        assertEquals(120.0, second.getDeliveryFee());
    }

    private static Properties validProperties() {
        Properties props = new Properties();
        props.setProperty("app.environment", "dev");
        props.setProperty("delivery.min.order.amount", "300");
        props.setProperty("delivery.fee", "100");
        return props;
    }
}
