# Lab 7 — Configuration Management (Food Delivery, Variant 5)

## Build, Static Analysis, Tests, Package
```powershell
mvn -B compile
mvn -B checkstyle:check
mvn -B test
mvn -B package -DskipTests
```

## Run with external configurations (same JAR, no rebuild)
```powershell
# DEV (min=300, fee=100)
$env:APP_ADMIN_PROMO_SECRET = "demo-secret-123"
java "-Dapp.config=config/dev.properties" -jar target/delivery-1.0-SNAPSHOT.jar --demo

# TEST (min=800, fee=250)
java "-Dapp.config=config/test.properties" -jar target/delivery-1.0-SNAPSHOT.jar --demo

# Via environment variable APP_ENV
$env:APP_ENV = "test"
java -jar target/delivery-1.0-SNAPSHOT.jar --demo
```

## Jenkins setup
1. Create a Secret Text credential in Jenkins (`Manage Jenkins -> Credentials -> Global`) with ID:
   `delivery-admin-promo-secret` (any dummy test value, e.g. `demo-promo-token-2026`).
2. Point Jenkins Pipeline Job to branch `lab7` of `https://github.com/grrraaaa/IPPOR.git`.
3. Run **Build with Parameters** and select `APP_ENV` = `dev` or `test`.
