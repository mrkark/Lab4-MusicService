pipeline {
    agent any

    parameters {
        choice(
            name: 'ENVIRONMENT',
            choices: ['dev', 'test'],
            description: 'Выбор окружения конфигурации для развертывания и проверки (dev или test)'
        )
    }

    environment {
        JAVA_HOME = 'D:\\Program Files\\Java\\jdk-23'
        PATH = "D:\\Program Files\\Java\\jdk-23\\bin;C:\\Program Files\\JetBrains\\IntelliJIdea2026.1\\plugins\\maven\\lib\\maven3\\bin;${env.PATH}"
        DEPLOY_DIR = 'C:\\JenkinsDeploy\\MusicService'
        SOURCE_JAR = 'target\\music-service-1.0-SNAPSHOT.jar'
        DEPLOY_JAR = 'C:\\JenkinsDeploy\\MusicService\\application.jar'
        BACKUP_JAR = 'C:\\JenkinsDeploy\\MusicService\\backup\\previous-application.jar'
    }

    triggers {
        pollSCM('*/2 * * * *')
    }

    stages {
        stage('Validate Environment') {
            steps {
                script {
                    if (!(params.ENVIRONMENT in ['dev', 'test'])) {
                        error("Неподдерживаемое окружение: '${params.ENVIRONMENT}'. Допустимые значения: dev, test.")
                    }
                    echo "Выбрано окружение для развертывания: ${params.ENVIRONMENT}"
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
        stage('Reliability Testing') {
            steps {
                echo 'Running reliability tests (negative, boundary, failure simulation)...'
                bat 'mvn test -Preliability-tests'
            }
        }
        stage('Package') {
            steps {
                bat 'mvn package -DskipTests'
            }
        }
        stage('Deploy') {
            steps {
                bat '''
                    @echo off
                    echo === Этап Deploy: проверка артефактов и конфигураций ===
                    if not exist "%SOURCE_JAR%" (
                        echo [ERROR] Исполняемый JAR не найден: %SOURCE_JAR%
                        exit /b 1
                    )
                    if not exist "config\\dev.properties" (
                        echo [ERROR] Конфигурация dev не найдена: config\\dev.properties
                        exit /b 1
                    )
                    if not exist "config\\test.properties" (
                        echo [ERROR] Конфигурация test не найдена: config\\test.properties
                        exit /b 1
                    )

                    echo === Подготовка каталога развертывания: %DEPLOY_DIR% ===
                    if not exist "%DEPLOY_DIR%" mkdir "%DEPLOY_DIR%"
                    if errorlevel 1 (
                        echo [ERROR] Не удалось создать каталог развертывания: %DEPLOY_DIR%
                        exit /b 1
                    )
                    if not exist "%DEPLOY_DIR%\\config" mkdir "%DEPLOY_DIR%\\config"
                    if errorlevel 1 (
                        echo [ERROR] Не удалось создать каталог конфигураций: %DEPLOY_DIR%\\config
                        exit /b 1
                    )
                    if not exist "%DEPLOY_DIR%\\backup" mkdir "%DEPLOY_DIR%\\backup"
                    if errorlevel 1 (
                        echo [ERROR] Не удалось создать каталог резервных копий: %DEPLOY_DIR%\\backup
                        exit /b 1
                    )

                    echo === Backup: сохранение предыдущей версии JAR ===
                    if exist "%DEPLOY_JAR%" (
                        copy /Y "%DEPLOY_JAR%" "%BACKUP_JAR%"
                        if errorlevel 1 (
                            echo [ERROR] Не удалось сохранить резервную копию предыдущего JAR в %BACKUP_JAR%
                            exit /b 1
                        )
                        echo [OK] Предыдущая версия сохранена в %BACKUP_JAR%
                    ) else (
                        echo [INFO] Предыдущая версия application.jar отсутствует (первое развертывание).
                    )

                    echo === Копирование нового JAR и внешних конфигураций ===
                    copy /Y "%SOURCE_JAR%" "%DEPLOY_JAR%"
                    if errorlevel 1 (
                        echo [ERROR] Не удалось скопировать новый JAR в %DEPLOY_JAR%
                        exit /b 1
                    )
                    copy /Y "config\\dev.properties" "%DEPLOY_DIR%\\config\\dev.properties"
                    if errorlevel 1 (
                        echo [ERROR] Не удалось скопировать config\\dev.properties
                        exit /b 1
                    )
                    copy /Y "config\\test.properties" "%DEPLOY_DIR%\\config\\test.properties"
                    if errorlevel 1 (
                        echo [ERROR] Не удалось скопировать config\\test.properties
                        exit /b 1
                    )

                    if not exist "%DEPLOY_JAR%" (
                        echo [ERROR] Проверка после копирования: %DEPLOY_JAR% отсутствует
                        exit /b 1
                    )
                    if not exist "%DEPLOY_DIR%\\config\\dev.properties" (
                        echo [ERROR] Проверка после копирования: dev.properties отсутствует
                        exit /b 1
                    )
                    if not exist "%DEPLOY_DIR%\\config\\test.properties" (
                        echo [ERROR] Проверка после копирования: test.properties отсутствует
                        exit /b 1
                    )

                    echo === Содержимое каталога развертывания ===
                    dir "%DEPLOY_DIR%"
                    dir "%DEPLOY_DIR%\\config"
                    dir "%DEPLOY_DIR%\\backup"
                '''
            }
        }
        stage('Run and Verify') {
            steps {
                bat '''
                    @echo off
                    set "CONFIG_FILE=%DEPLOY_DIR%\\config\\%ENVIRONMENT%.properties"
                    echo === Этап Run and Verify: окружение=%ENVIRONMENT% ===
                    echo Используемый JAR: %DEPLOY_JAR%
                    echo Используемая конфигурация: %CONFIG_FILE%

                    if not exist "%DEPLOY_JAR%" (
                        echo [ERROR] Развернутый JAR не найден: %DEPLOY_JAR%
                        exit /b 1
                    )
                    if not exist "%CONFIG_FILE%" (
                        echo [ERROR] Файл конфигурации окружения не найден: %CONFIG_FILE%
                        exit /b 1
                    )

                    pushd "%DEPLOY_DIR%"
                    java -Dapp.config="%CONFIG_FILE%" -Dexpected.env=%ENVIRONMENT% -jar "%DEPLOY_JAR%" --smoke-test
                    set "APP_EXIT=%ERRORLEVEL%"
                    popd

                    if not "%APP_EXIT%"=="0" (
                        echo [ERROR] Smoke-тест развернутого приложения завершился с ошибкой (код %APP_EXIT%).
                        if exist "%BACKUP_JAR%" (
                            echo [ROLLBACK] Восстановление предыдущей версии из %BACKUP_JAR%...
                            copy /Y "%BACKUP_JAR%" "%DEPLOY_JAR%"
                            if errorlevel 1 (
                                echo [ROLLBACK ERROR] Не удалось восстановить %BACKUP_JAR%
                            ) else (
                                echo [ROLLBACK OK] Предыдущая версия %DEPLOY_JAR% успешно восстановлена.
                            )
                        ) else (
                            echo [ROLLBACK] Откат невозможен: резервная копия %BACKUP_JAR% отсутствует.
                        )
                        exit /b %APP_EXIT%
                    )

                    echo [OK] Smoke-тест в окружении '%ENVIRONMENT%' успешно пройден (код возврата 0).
                '''
            }
        }
    }
    post {
        always {
            junit allowEmptyResults: true, testResults: 'target/surefire-reports/*.xml'
            archiveArtifacts allowEmptyArchive: true, artifacts: 'target/*.jar, target/checkstyle-result.xml, config/dev.properties, config/test.properties, grafana_dashboard.json'
        }
        success {
            echo "Развертывание и проверка успешно завершены для окружения '${params.ENVIRONMENT}'!"
        }
        failure {
            echo "Pipeline развертывания завершился с ошибкой для окружения '${params.ENVIRONMENT}'!"
        }
    }
}
