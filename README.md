# Lab 8 — Automated Deployment with Jenkins (Food Delivery, Variant 5)

## Pipeline stages
`Checkout → Build → Static Analysis → Test → Package → Deploy (with Backup) → Run and Verify (with Rollback)`

## Deployment directory (outside project)
```
C:\JenkinsDeploy\FoodDelivery\
├── application.jar
├── config\
│   ├── dev.properties
│   └── test.properties
└── backup\
    └── previous-application.jar
```

## Run deployed JAR manually
```powershell
$env:APP_ADMIN_PROMO_SECRET = "demo-secret-123"
$env:APP_CONFIG = "C:\JenkinsDeploy\FoodDelivery\config\dev.properties"
java -jar C:\JenkinsDeploy\FoodDelivery\application.jar --demo

$env:APP_CONFIG = "C:\JenkinsDeploy\FoodDelivery\config\test.properties"
java -jar C:\JenkinsDeploy\FoodDelivery\application.jar --demo
```





git commit -am "test: break smoke check"
git push origin lab8


  
powershell
git revert --no-edit HEAD
git push origin lab8