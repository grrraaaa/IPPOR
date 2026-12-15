# Lab 9 — Reliability Testing & Failure Handling (Food Delivery, Variant 5)

## Pipeline stages
`Checkout → Build → Static Analysis → Test → Reliability Testing → Package → Deploy → Run and Verify`

## Run tests
```powershell
mvn -B checkstyle:check
mvn -B test "-Dtest=!*ReliabilityTest"
mvn -B test "-Dtest=*ReliabilityTest"
mvn -B package -DskipTests
```

## Live Monitoring (Prometheus + Grafana)
```powershell
docker compose up -d
# Valid order (201)
Invoke-RestMethod -Method Post http://127.0.0.1:8081/orders
# Below minimum (400)
Invoke-WebRequest -Method Post http://127.0.0.1:8081/orders/below-minimum -SkipHttpErrorCheck
# Invalid negative quantity (400)
Invoke-WebRequest -Method Post http://127.0.0.1:8081/orders/invalid -SkipHttpErrorCheck
# Failing notification dependency (201, order saved, notification error metric++)
Invoke-RestMethod -Method Post http://127.0.0.1:8081/orders/notify-fail
# Prometheus: http://127.0.0.1:9090 | Grafana: http://127.0.0.1:3001
```
