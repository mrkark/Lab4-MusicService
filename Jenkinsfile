pipeline {
    agent any

    parameters {
        choice(
            name: 'APP_ENV',
            choices: ['dev', 'test'],
            description: 'Выбор окружения конфигурации приложения (dev или test)'
        )
    }

    environment {
        JAVA_HOME = 'D:\\Program Files\\Java\\jdk-23'
        PATH = "D:\\Program Files\\Java\\jdk-23\\bin;C:\\Program Files\\JetBrains\\IntelliJIdea2026.1\\plugins\\maven\\lib\\maven3\\bin;${env.PATH}"
    }

    triggers {
        pollSCM('*/2 * * * *')
    }

    stages {
        stage('Validate Environment') {
            steps {
                script {
                    if (!(params.APP_ENV in ['dev', 'test'])) {
                        error("Неподдерживаемое окружение: '${params.APP_ENV}'. Допустимые значения: dev, test.")
                    }
                    echo "Выбрано окружение конфигурации: ${params.APP_ENV}"
                }
            }
        }
        stage('Build') {
            steps {
                bat 'mvn compile'
            }
        }
        stage('Static Analysis') {
            steps {
                bat 'mvn checkstyle:check'
            }
        }
        stage('Test') {
            steps {
                bat 'mvn test'
            }
        }
        stage('Resolve Dependencies') {
            steps {
                bat 'mvn dependency:resolve'
            }
        }
        stage('Package') {
            steps {
                bat 'mvn package -DskipTests'
            }
        }
        stage('Config Check') {
            steps {
                bat "java -Dapp.config=config/${params.APP_ENV}.properties -jar target\\music-service-1.0-SNAPSHOT.jar --check-config"
            }
        }
        stage('Run Application Demo') {
            steps {
                withCredentials([string(credentialsId: 'music-account-secret', variable: 'ACCOUNT_ADMIN_SECRET')]) {
                    bat "java -Dapp.config=config/${params.APP_ENV}.properties -jar target\\music-service-1.0-SNAPSHOT.jar --demo"
                }
            }
        }
    }
    post {
        always {
            junit allowEmptyResults: true, testResults: 'target/surefire-reports/*.xml'
            archiveArtifacts allowEmptyArchive: true, artifacts: 'target/*.jar, target/checkstyle-result.xml, config/dev.properties, config/test.properties'
        }
        success {
            echo "Pipeline успешно завершен для окружения '${params.APP_ENV}'! Все этапы пройдены."
        }
        failure {
            echo "Сборка Pipeline завершилась с ошибкой для окружения '${params.APP_ENV}'!"
        }
    }
}
