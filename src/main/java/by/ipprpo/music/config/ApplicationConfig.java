package by.ipprpo.music.config;

import ch.qos.logback.classic.Level;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ApplicationConfig {
    private static final Logger logger = LoggerFactory.getLogger(ApplicationConfig.class);

    public static final String PROP_CONFIG_PATH = "app.config";
    public static final String ENV_CONFIG_PATH = "APP_CONFIG";
    public static final String PROP_ENV_NAME = "app.env";
    public static final String ENV_NAME = "APP_ENV";
    public static final String PROP_SECRETS_PATH = "app.secrets";
    public static final String ENV_SECRETS_PATH = "APP_SECRETS";
    public static final String PROP_ACCOUNT_SECRET = "account.admin.secret";
    public static final String ENV_ACCOUNT_SECRET = "ACCOUNT_ADMIN_SECRET";

    public static final String KEY_ENVIRONMENT = "app.environment";
    public static final String KEY_APP_NAME = "app.name";
    public static final String KEY_MAX_DEMO_LISTENING_MINUTES = "music.demo.max-listening-minutes";
    public static final String KEY_MAX_TRACKS_PER_PLAYLIST = "music.playlist.max-tracks";
    public static final String KEY_LOGGING_LEVEL = "logging.level";
    public static final String KEY_SERVER_PORT = "server.port";

    public static final String DEFAULT_APP_NAME = "Music Service";
    public static final String DEFAULT_LOGGING_LEVEL = "INFO";
    public static final int DEFAULT_SERVER_PORT = 8081;
    public static final String DEFAULT_LOCAL_SECRETS_PATH = "config/secrets.local.properties";

    private static final Set<String> SUPPORTED_ENVIRONMENTS = Set.of("dev", "test");
    private static final Set<String> SUPPORTED_LOG_LEVELS = Set.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR");

    private final String environment;
    private final String appName;
    private final int maxDemoListeningMinutes;
    private final int maxTracksPerPlaylist;
    private final String loggingLevel;
    private final int serverPort;
    private final String accountAdminSecret;

    private ApplicationConfig(
            String environment,
            String appName,
            int maxDemoListeningMinutes,
            int maxTracksPerPlaylist,
            String loggingLevel,
            int serverPort,
            String accountAdminSecret) {
        this.environment = environment;
        this.appName = appName;
        this.maxDemoListeningMinutes = maxDemoListeningMinutes;
        this.maxTracksPerPlaylist = maxTracksPerPlaylist;
        this.loggingLevel = loggingLevel;
        this.serverPort = serverPort;
        this.accountAdminSecret = accountAdminSecret;
    }

    public static ApplicationConfig load() {
        return load(System::getProperty, System::getenv);
    }

    public static ApplicationConfig load(
            Function<String, String> propertySource,
            Function<String, String> envSource) {
        Path configPath = resolveConfigPath(propertySource, envSource);
        String secret = resolveAccountSecret(propertySource, envSource);
        return loadFromFile(configPath, secret);
    }

    public static ApplicationConfig loadFromFile(Path configPath) {
        return loadFromFile(configPath, null);
    }

    public static ApplicationConfig loadFromFile(Path configPath, String accountAdminSecret) {
        if (configPath == null) {
            logger.error("Конфигурация отклонена: путь к файлу конфигурации равен null");
            throw new ConfigurationException("Не указан путь к файлу конфигурации");
        }
        if (!Files.exists(configPath) || !Files.isRegularFile(configPath)) {
            logger.error("Конфигурация отклонена: файл '{}' не найден", configPath);
            throw new ConfigurationException("Файл конфигурации не найден: " + configPath);
        }

        Properties properties = new Properties();
        try (BufferedReader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException e) {
            logger.error("Конфигурация отклонена: ошибка чтения файла '{}': {}", configPath, e.getMessage());
            throw new ConfigurationException("Не удалось прочитать файл конфигурации: " + configPath, e);
        }

        String environment = parseEnvironment(properties);
        int maxDemoMinutes = parsePositiveInt(properties, KEY_MAX_DEMO_LISTENING_MINUTES);
        int maxTracks = parsePositiveInt(properties, KEY_MAX_TRACKS_PER_PLAYLIST);

        String appName = parseOptionalString(properties, KEY_APP_NAME, DEFAULT_APP_NAME);
        String logLevel = parseLoggingLevel(properties);
        int port = parseServerPort(properties);

        applyLogLevel(logLevel);

        ApplicationConfig config = new ApplicationConfig(
                environment,
                appName,
                maxDemoMinutes,
                maxTracks,
                logLevel,
                port,
                normalizeSecret(accountAdminSecret)
        );

        logger.info("Конфигурация успешно загружена из '{}': окружение='{}', приложение='{}', "
                        + "maxDemoListeningMinutes={}, maxTracksPerPlaylist={}, loggingLevel={}, "
                        + "serverPort={}, accountAdminSecret={}",
                configPath,
                config.environment,
                config.appName,
                config.maxDemoListeningMinutes,
                config.maxTracksPerPlaylist,
                config.loggingLevel,
                config.serverPort,
                config.hasAccountAdminSecret() ? "[ЗАДАН]" : "[НЕ ЗАДАН]");

        return config;
    }

    public static ApplicationConfig forTests(
            String environment,
            int maxDemoListeningMinutes,
            int maxTracksPerPlaylist,
            String accountAdminSecret) {
        String normalizedEnv = validateEnvironmentValue(environment);
        if (maxDemoListeningMinutes <= 0) {
            throw new ConfigurationException(
                    "Недопустимое значение maxDemoListeningMinutes: " + maxDemoListeningMinutes);
        }
        if (maxTracksPerPlaylist <= 0) {
            throw new ConfigurationException(
                    "Недопустимое значение maxTracksPerPlaylist: " + maxTracksPerPlaylist);
        }
        return new ApplicationConfig(
                normalizedEnv,
                DEFAULT_APP_NAME,
                maxDemoListeningMinutes,
                maxTracksPerPlaylist,
                DEFAULT_LOGGING_LEVEL,
                DEFAULT_SERVER_PORT,
                normalizeSecret(accountAdminSecret)
        );
    }

    private static Path resolveConfigPath(
            Function<String, String> propertySource,
            Function<String, String> envSource) {
        String propPath = trimToNull(propertySource.apply(PROP_CONFIG_PATH));
        if (propPath != null) {
            logger.info("Источник конфигурации: системное свойство -D{}={}", PROP_CONFIG_PATH, propPath);
            return Path.of(propPath);
        }

        String envPath = trimToNull(envSource.apply(ENV_CONFIG_PATH));
        if (envPath != null) {
            logger.info("Источник конфигурации: переменная окружения {}={}", ENV_CONFIG_PATH, envPath);
            return Path.of(envPath);
        }

        String propEnv = trimToNull(propertySource.apply(PROP_ENV_NAME));
        if (propEnv != null) {
            String validEnv = validateEnvironmentValue(propEnv);
            Path resolved = Path.of("config", validEnv + ".properties");
            logger.info("Выбрано окружение через -D{}='{}' -> файл '{}'", PROP_ENV_NAME, validEnv, resolved);
            return resolved;
        }

        String envName = trimToNull(envSource.apply(ENV_NAME));
        if (envName != null) {
            String validEnv = validateEnvironmentValue(envName);
            Path resolved = Path.of("config", validEnv + ".properties");
            logger.info("Выбрано окружение через {}='{}' -> файл '{}'", ENV_NAME, validEnv, resolved);
            return resolved;
        }

        logger.error("Конфигурация отклонена: не задан путь к файлу или окружение "
                + "(-D{}, {}, -D{}, {})", PROP_CONFIG_PATH, ENV_CONFIG_PATH, PROP_ENV_NAME, ENV_NAME);
        throw new ConfigurationException(
                "Не задан путь к файлу конфигурации. Укажите -Dapp.config=<путь>, "
                        + "переменную APP_CONFIG или окружение (-Dapp.env / APP_ENV: dev или test).");
    }

    private static String resolveAccountSecret(
            Function<String, String> propertySource,
            Function<String, String> envSource) {
        String propSecret = trimToNull(propertySource.apply(PROP_ACCOUNT_SECRET));
        if (propSecret != null) {
            logger.debug("Секрет учетной записи получен из системного свойства {}", PROP_ACCOUNT_SECRET);
            return propSecret;
        }

        String envSecret = trimToNull(envSource.apply(ENV_ACCOUNT_SECRET));
        if (envSecret != null) {
            logger.debug("Секрет учетной записи получен из переменной окружения {}", ENV_ACCOUNT_SECRET);
            return envSecret;
        }

        String explicitSecretsPath = trimToNull(propertySource.apply(PROP_SECRETS_PATH));
        if (explicitSecretsPath == null) {
            explicitSecretsPath = trimToNull(envSource.apply(ENV_SECRETS_PATH));
        }

        Path secretsFile = explicitSecretsPath != null
                ? Path.of(explicitSecretsPath)
                : Path.of(DEFAULT_LOCAL_SECRETS_PATH);

        if (Files.exists(secretsFile) && Files.isRegularFile(secretsFile)) {
            Properties secretProps = new Properties();
            try (BufferedReader reader = Files.newBufferedReader(secretsFile, StandardCharsets.UTF_8)) {
                secretProps.load(reader);
                String fileSecret = trimToNull(secretProps.getProperty(PROP_ACCOUNT_SECRET));
                if (fileSecret != null) {
                    logger.debug("Секрет учетной записи загружен из локального файла '{}'", secretsFile);
                    return fileSecret;
                }
            } catch (IOException e) {
                logger.warn("Не удалось прочитать файл секретов '{}': {}", secretsFile, e.getMessage());
            }
        } else if (explicitSecretsPath != null) {
            logger.warn("Указанный файл секретов '{}' не найден", explicitSecretsPath);
        }

        return null;
    }

    private static String parseEnvironment(Properties properties) {
        String rawValue = trimToNull(properties.getProperty(KEY_ENVIRONMENT));
        if (rawValue == null) {
            logger.error("Конфигурация отклонена: отсутствует обязательный параметр '{}'", KEY_ENVIRONMENT);
            throw new ConfigurationException("Отсутствует обязательный параметр конфигурации: " + KEY_ENVIRONMENT);
        }
        return validateEnvironmentValue(rawValue);
    }

    private static String validateEnvironmentValue(String rawValue) {
        String normalized = trimToNull(rawValue);
        if (normalized == null) {
            logger.error("Конфигурация отклонена: параметр '{}' не может быть пустым", KEY_ENVIRONMENT);
            throw new ConfigurationException("Параметр конфигурации '" + KEY_ENVIRONMENT + "' не может быть пустым");
        }
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (!SUPPORTED_ENVIRONMENTS.contains(lower)) {
            logger.error("Конфигурация отклонена: неподдерживаемое окружение '{}' (допустимые: {})",
                    normalized, SUPPORTED_ENVIRONMENTS);
            throw new ConfigurationException(
                    "Неподдерживаемое окружение '" + normalized + "'. Допустимые значения: dev, test.");
        }
        return lower;
    }

    private static int parsePositiveInt(Properties properties, String key) {
        String rawValue = trimToNull(properties.getProperty(key));
        if (rawValue == null) {
            logger.error("Конфигурация отклонена: отсутствует обязательный числовой параметр '{}'", key);
            throw new ConfigurationException("Отсутствует обязательный параметр конфигурации: " + key);
        }
        int parsed;
        try {
            parsed = Integer.parseInt(rawValue);
        } catch (NumberFormatException e) {
            logger.error("Конфигурация отклонена: параметр '{}' содержит нечисловое значение '{}'", key, rawValue);
            throw new ConfigurationException(
                    "Некорректное числовое значение параметра '" + key + "': '" + rawValue + "'", e);
        }
        if (parsed <= 0) {
            logger.error("Конфигурация отклонена: параметр '{}' имеет недопустимое значение {} (должно быть > 0)",
                    key, parsed);
            throw new ConfigurationException(
                    "Недопустимое значение параметра '" + key + "': " + parsed + " (должно быть больше 0)");
        }
        return parsed;
    }

    private static String parseOptionalString(Properties properties, String key, String defaultValue) {
        String rawValue = trimToNull(properties.getProperty(key));
        if (rawValue == null) {
            logger.debug("Необязательный параметр '{}' не задан, используется значение по умолчанию: '{}'",
                    key, defaultValue);
            return defaultValue;
        }
        return rawValue;
    }

    private static String parseLoggingLevel(Properties properties) {
        String rawValue = trimToNull(properties.getProperty(KEY_LOGGING_LEVEL));
        if (rawValue == null) {
            logger.debug("Необязательный параметр '{}' не задан, используется значение по умолчанию: '{}'",
                    KEY_LOGGING_LEVEL, DEFAULT_LOGGING_LEVEL);
            return DEFAULT_LOGGING_LEVEL;
        }
        String upper = rawValue.toUpperCase(Locale.ROOT);
        if (!SUPPORTED_LOG_LEVELS.contains(upper)) {
            logger.error("Конфигурация отклонена: некорректный уровень логирования '{}' в '{}'",
                    rawValue, KEY_LOGGING_LEVEL);
            throw new ConfigurationException(
                    "Недопустимый уровень логирования '" + rawValue + "' в '" + KEY_LOGGING_LEVEL
                            + "'. Допустимые значения: " + SUPPORTED_LOG_LEVELS);
        }
        return upper;
    }

    private static int parseServerPort(Properties properties) {
        String rawValue = trimToNull(properties.getProperty(KEY_SERVER_PORT));
        if (rawValue == null) {
            logger.debug("Необязательный параметр '{}' не задан, используется порт по умолчанию: {}",
                    KEY_SERVER_PORT, DEFAULT_SERVER_PORT);
            return DEFAULT_SERVER_PORT;
        }
        int port;
        try {
            port = Integer.parseInt(rawValue);
        } catch (NumberFormatException e) {
            logger.error("Конфигурация отклонена: параметр '{}' содержит нечисловое значение '{}'",
                    KEY_SERVER_PORT, rawValue);
            throw new ConfigurationException(
                    "Некорректный порт в параметре '" + KEY_SERVER_PORT + "': '" + rawValue + "'", e);
        }
        if (port < 1 || port > 65535) {
            logger.error("Конфигурация отклонена: порт '{}' вне допустимого диапазона 1..65535", port);
            throw new ConfigurationException(
                    "Недопустимый порт в параметре '" + KEY_SERVER_PORT + "': " + port + " (ожидается 1..65535)");
        }
        return port;
    }

    private static void applyLogLevel(String levelName) {
        Logger packageLogger = LoggerFactory.getLogger("by.ipprpo.music");
        if (packageLogger instanceof ch.qos.logback.classic.Logger logbackLogger) {
            logbackLogger.setLevel(Level.toLevel(levelName, Level.INFO));
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String normalizeSecret(String secret) {
        return trimToNull(secret);
    }

    public String getEnvironment() {
        return environment;
    }

    public String getAppName() {
        return appName;
    }

    public int getMaxDemoListeningMinutes() {
        return maxDemoListeningMinutes;
    }

    public int getMaxTracksPerPlaylist() {
        return maxTracksPerPlaylist;
    }

    public String getLoggingLevel() {
        return loggingLevel;
    }

    public int getServerPort() {
        return serverPort;
    }

    public String getAccountAdminSecret() {
        return accountAdminSecret;
    }

    public boolean hasAccountAdminSecret() {
        return accountAdminSecret != null && !accountAdminSecret.isBlank();
    }

    public boolean verifyAccountAdminSecret(String candidateSecret) {
        if (!hasAccountAdminSecret() || candidateSecret == null || candidateSecret.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                accountAdminSecret.getBytes(StandardCharsets.UTF_8),
                candidateSecret.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    public String getSecretFingerprint() {
        if (!hasAccountAdminSecret()) {
            return "none";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(accountAdminSecret.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 4 && i < hash.length; i++) {
                hex.append(String.format("%02x", hash[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return "configured";
        }
    }

    @Override
    public String toString() {
        return "ApplicationConfig{"
                + "environment='" + environment + '\''
                + ", appName='" + appName + '\''
                + ", maxDemoListeningMinutes=" + maxDemoListeningMinutes
                + ", maxTracksPerPlaylist=" + maxTracksPerPlaylist
                + ", loggingLevel='" + loggingLevel + '\''
                + ", serverPort=" + serverPort
                + ", secretConfigured=" + hasAccountAdminSecret()
                + '}';
    }
}
