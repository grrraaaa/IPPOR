pipeline {
    agent any

    options {
        skipDefaultCheckout()
    }

    parameters {
        choice(
            name: 'ENVIRONMENT',
            choices: ['dev', 'test'],
            description: 'Target environment for deployment and smoke verification'
        )
    }

    environment {
        JAVA_HOME = 'C:/jdk17'
        DEPLOY_DIR = 'C:\\JenkinsDeploy\\FoodDelivery'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                bat 'git log -1 --pretty=format:"commit %%h | %%an | %%s"'
            }
        }
        stage('Build') {
            steps {
                bat 'mvn -B compile'
            }
        }
        stage('Static Analysis') {
            steps {
                bat 'mvn -B checkstyle:check'
            }
        }
        stage('Test') {
            steps {
                bat 'mvn -B test "-Dtest=!*ReliabilityTest"'
            }
        }
        stage('Reliability Testing') {
            steps {
                echo 'Running reliability tests (negative, boundary, failure simulation)...'
                bat 'mvn -B test "-Dtest=*ReliabilityTest"'
            }
        }
        stage('Package') {
            steps {
                bat 'mvn -B package -DskipTests'
                archiveArtifacts artifacts: 'target/delivery-*.jar', fingerprint: true
            }
        }
        stage('Deploy') {
            steps {
                bat '''
                    @echo off
                    if not exist "target\\delivery-1.0-SNAPSHOT.jar" (
                        echo ERROR: JAR artifact not found in target
                        exit /b 1
                    )
                    if not exist "config\\dev.properties" (
                        echo ERROR: config\\dev.properties not found
                        exit /b 1
                    )
                    if not exist "config\\test.properties" (
                        echo ERROR: config\\test.properties not found
                        exit /b 1
                    )
                    if not exist "%DEPLOY_DIR%" mkdir "%DEPLOY_DIR%" || exit /b 1
                    if not exist "%DEPLOY_DIR%\\config" mkdir "%DEPLOY_DIR%\\config" || exit /b 1
                    if not exist "%DEPLOY_DIR%\\backup" mkdir "%DEPLOY_DIR%\\backup" || exit /b 1
                    if exist "%DEPLOY_DIR%\\application.jar" (
                        echo Backing up previous version to %DEPLOY_DIR%\\backup\\previous-application.jar
                        copy /Y "%DEPLOY_DIR%\\application.jar" "%DEPLOY_DIR%\\backup\\previous-application.jar" || exit /b 1
                    ) else (
                        echo First deployment: no previous application.jar to back up
                    )
                    copy /Y "target\\delivery-1.0-SNAPSHOT.jar" "%DEPLOY_DIR%\\application.jar" || exit /b 1
                    copy /Y "config\\dev.properties" "%DEPLOY_DIR%\\config\\dev.properties" || exit /b 1
                    copy /Y "config\\test.properties" "%DEPLOY_DIR%\\config\\test.properties" || exit /b 1
                    if not exist "%DEPLOY_DIR%\\application.jar" exit /b 1
                    echo Deployed artifact and configs to %DEPLOY_DIR%
                '''
            }
        }
        stage('Run and Verify') {
            steps {
                script {
                    if (!(params.ENVIRONMENT in ['dev', 'test'])) {
                        error("Unsupported ENVIRONMENT: ${params.ENVIRONMENT}")
                    }
                    def configFile = "${env.DEPLOY_DIR}\\config\\${params.ENVIRONMENT}.properties"
                    echo "Running smoke verification for ${params.ENVIRONMENT} (${configFile})"
                    try {
                        withEnv(["APP_CONFIG=${configFile}"]) {
                            withCredentials([
                                string(credentialsId: 'delivery-admin-promo-secret', variable: 'APP_ADMIN_PROMO_SECRET')
                            ]) {
                                bat '"%JAVA_HOME%/bin/java" -jar "%DEPLOY_DIR%\\application.jar" --check-config'
                                bat '"%JAVA_HOME%/bin/java" -jar "%DEPLOY_DIR%\\application.jar" --demo'
                            }
                        }
                    } catch (err) {
                        echo "Verification failed: ${err.message}. Attempting rollback..."
                        bat '''
                            @echo off
                            if exist "%DEPLOY_DIR%\\backup\\previous-application.jar" (
                                copy /Y "%DEPLOY_DIR%\\backup\\previous-application.jar" "%DEPLOY_DIR%\\application.jar" || exit /b 1
                                echo ROLLBACK: restored previous-application.jar
                            ) else (
                                echo ROLLBACK skipped: no previous-application.jar available
                            )
                        '''
                        throw err
                    }
                }
            }
        }
    }

    post {
        success { echo "DEPLOY SUCCESS: Build -> Static Analysis -> Test -> Reliability Testing -> Package -> Deploy -> Run and Verify (${params.ENVIRONMENT}) passed" }
        failure { echo 'DEPLOY FAILURE: check Console Output (tests, deploy, smoke check or rollback)' }
    }
}
