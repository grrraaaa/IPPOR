pipeline {
    agent any

    options {
        skipDefaultCheckout()
    }

    parameters {
        choice(
            name: 'APP_ENV',
            choices: ['dev', 'test'],
            description: 'Target environment configuration (config/dev.properties or config/test.properties)'
        )
    }

    environment {
        JAVA_HOME = 'C:/jdk17'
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
                bat 'mvn -B test'
            }
        }
        stage('Package') {
            steps {
                bat 'mvn -B package -DskipTests'
                archiveArtifacts artifacts: 'target/delivery-*.jar', fingerprint: true
            }
        }
        stage('Verify Configuration') {
            steps {
                script {
                    if (!(params.APP_ENV in ['dev', 'test'])) {
                        error("Unsupported APP_ENV: ${params.APP_ENV}")
                    }
                    def configFile = "config/${params.APP_ENV}.properties"
                    echo "Verifying configuration for environment: ${params.APP_ENV} (${configFile})"
                    withEnv(["APP_CONFIG=${configFile}"]) {
                        withCredentials([
                            string(credentialsId: 'delivery-admin-promo-secret', variable: 'APP_ADMIN_PROMO_SECRET')
                        ]) {
                            bat '"%JAVA_HOME%/bin/java" -jar target/delivery-1.0-SNAPSHOT.jar --check-config'
                            bat '"%JAVA_HOME%/bin/java" -jar target/delivery-1.0-SNAPSHOT.jar --demo'
                        }
                    }
                }
            }
        }
    }

    post {
        success { echo "BUILD SUCCESS: Build -> Static Analysis -> Test -> Package -> Verify Configuration (${params.APP_ENV}) passed" }
        failure { echo 'BUILD FAILURE: check Console Output (compilation, Checkstyle, tests or configuration check)' }
    }
}
