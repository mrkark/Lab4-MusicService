package by.ipprpo.music.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Тесты загрузки и валидации конфигурации (ЛР №7)")
public class ApplicationConfigTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Загрузка внешней конфигурации dev.properties")
    void testLoadDevConfiguration() {
        ApplicationConfig devConfig = ApplicationConfig.loadFromFile(Path.of("config", "dev.properties"));

        assertEquals("йййv", devConfig.getEnvironment());
        assertEquals(2, devConfig.getMaxDemoListeningMinutes());
        assertEquals(2, devConfig.getMaxTracksPerPlaylist());
        assertEquals("DEBUG", devConfig.getLoggingLevel());
        assertEquals(8081, devConfig.getServerPort());
    }

    @Test
    @DisplayName("Загрузка внешней конфигурации test.properties и отличие от dev")
    void testLoadTestConfigurationAndDiffersFromDev() {
        ApplicationConfig devConfig = ApplicationConfig.loadFromFile(Path.of("config", "dev.properties"));
        ApplicationConfig testConfig = ApplicationConfig.loadFromFile(Path.of("config", "test.properties"));

        assertEquals("test", testConfig.getEnvironment());
        assertEquals(10, testConfig.getMaxDemoListeningMinutes());
        assertEquals(5, testConfig.getMaxTracksPerPlaylist());
        assertEquals("INFO", testConfig.getLoggingLevel());

        assertNotEquals(devConfig.getMaxDemoListeningMinutes(), testConfig.getMaxDemoListeningMinutes(),
                "Лимит демо-прослушивания в dev и test должен отличаться");
        assertNotEquals(devConfig.getMaxTracksPerPlaylist(), testConfig.getMaxTracksPerPlaylist(),
                "Лимит треков в плейлисте в dev и test должен отличаться");
    }

    @Test
    @DisplayName("Приоритет источника конфигурации: -Dapp.config важнее APP_CONFIG и APP_ENV")
    void testConfigSourcePriority() {
        Map<String, String> props = Map.of(
                ApplicationConfig.PROP_CONFIG_PATH, "config/dev.properties",
                ApplicationConfig.PROP_ENV_NAME, "test"
        );
        Map<String, String> env = Map.of(
                ApplicationConfig.ENV_CONFIG_PATH, "config/test.properties",
                ApplicationConfig.ENV_NAME, "test",
                ApplicationConfig.ENV_ACCOUNT_SECRET, "dummy-secret-for-test"
        );

        ApplicationConfig loaded = ApplicationConfig.load(props::get, env::get);
        assertEquals("dev", loaded.getEnvironment());
        assertTrue(loaded.hasAccountAdminSecret());
    }

    @Test
    @DisplayName("Выбор конфигурации через переменную окружения APP_ENV")
    void testLoadByEnvironmentVariableName() {
        Map<String, String> props = Map.of();
        Map<String, String> env = Map.of(ApplicationConfig.ENV_NAME, "test");

        ApplicationConfig loaded = ApplicationConfig.load(props::get, env::get);
        assertEquals("test", loaded.getEnvironment());
        assertEquals(5, loaded.getMaxTracksPerPlaylist());
    }

    @Test
    @DisplayName("Ошибка при отсутствии пути к конфигурации и имени окружения")
    void testMissingConfigSourceThrowsException() {
        Map<String, String> empty = Map.of();
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.load(empty::get, empty::get));
        assertTrue(ex.getMessage().contains("app.config"));
    }

    @Test
    @DisplayName("Ошибка при несуществующем файле конфигурации")
    void testMissingFileThrowsException() {
        Path missing = tempDir.resolve("does-not-exist.properties");
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.loadFromFile(missing));
        assertTrue(ex.getMessage().contains("не найден"));
    }

    @Test
    @DisplayName("Ошибка при отсутствии обязательного параметра")
    void testMissingRequiredParameterThrowsException() throws IOException {
        Path file = writePropertiesFile("missing-limit.properties", """
                app.environment=dev
                music.demo.max-listening-minutes=5
                """);

        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.loadFromFile(file));
        assertTrue(ex.getMessage().contains(ApplicationConfig.KEY_MAX_TRACKS_PER_PLAYLIST));
    }

    @Test
    @DisplayName("Ошибка при нечисловом значении числового параметра")
    void testNonNumericParameterThrowsException() throws IOException {
        Path file = writePropertiesFile("non-numeric.properties", """
                app.environment=dev
                music.demo.max-listening-minutes=abc
                music.playlist.max-tracks=3
                """);

        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.loadFromFile(file));
        assertTrue(ex.getMessage().contains("abc"));
    }

    @Test
    @DisplayName("Вариант 11: Ошибка при нулевых и отрицательных ограничениях")
    void testZeroAndNegativeLimitsThrowException() throws IOException {
        Path zeroMinutes = writePropertiesFile("zero-minutes.properties", """
                app.environment=dev
                music.demo.max-listening-minutes=0
                music.playlist.max-tracks=3
                """);
        ConfigurationException exZeroMin = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.loadFromFile(zeroMinutes));
        assertTrue(exZeroMin.getMessage().contains("должно быть больше 0"));

        Path negativeTracks = writePropertiesFile("negative-tracks.properties", """
                app.environment=test
                music.demo.max-listening-minutes=5
                music.playlist.max-tracks=-4
                """);
        ConfigurationException exNegTracks = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.loadFromFile(negativeTracks));
        assertTrue(exNegTracks.getMessage().contains("-4"));
    }

    @Test
    @DisplayName("Ошибка при неподдерживаемом окружении")
    void testUnsupportedEnvironmentThrowsException() throws IOException {
        Path file = writePropertiesFile("unsupported-env.properties", """
                app.environment=prod
                music.demo.max-listening-minutes=5
                music.playlist.max-tracks=5
                """);

        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.loadFromFile(file));
        assertTrue(ex.getMessage().contains("prod"));
    }

    @Test
    @DisplayName("Необязательные параметры: значения по умолчанию и отклонение некорректного уровня логирования")
    void testOptionalDefaultsAndInvalidOptionalValue() throws IOException {
        Path minimalValid = writePropertiesFile("minimal.properties", """
                app.environment=dev
                music.demo.max-listening-minutes=3
                music.playlist.max-tracks=4
                """);
        ApplicationConfig loaded = ApplicationConfig.loadFromFile(minimalValid);
        assertEquals(ApplicationConfig.DEFAULT_APP_NAME, loaded.getAppName());
        assertEquals(ApplicationConfig.DEFAULT_LOGGING_LEVEL, loaded.getLoggingLevel());
        assertEquals(ApplicationConfig.DEFAULT_SERVER_PORT, loaded.getServerPort());

        Path invalidLog = writePropertiesFile("invalid-log.properties", """
                app.environment=dev
                music.demo.max-listening-minutes=3
                music.playlist.max-tracks=4
                logging.level=VERBOSE
                """);
        assertThrows(ConfigurationException.class, () -> ApplicationConfig.loadFromFile(invalidLog));
    }

    @Test
    @DisplayName("Безопасность: секрет не раскрывается в toString() и отпечатке")
    void testSecretIsNotExposedInLogsOrToString() {
        String dummySecret = "super-secret-dummy-value-999";
        ApplicationConfig config = ApplicationConfig.loadFromFile(
                Path.of("config", "dev.properties"), dummySecret);

        assertTrue(config.hasAccountAdminSecret());
        assertTrue(config.verifyAccountAdminSecret(dummySecret));
        assertFalse(config.verifyAccountAdminSecret("wrong-value"));
        assertFalse(config.toString().contains(dummySecret));
        assertFalse(config.getSecretFingerprint().contains(dummySecret));
    }

    private Path writePropertiesFile(String fileName, String content) throws IOException {
        Path file = tempDir.resolve(fileName);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }
}
