package by.ipprpo.music;

import by.ipprpo.music.DeploymentSmokeRunner.SmokeTestReport;
import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.repository.IPlaylistRepository;
import by.ipprpo.music.repository.PlaylistRepository;
import by.ipprpo.music.service.PlaylistService;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Smoke-тесты развертывания для окружений dev и test (ЛР №8, Вариант 11)")
public class DeploymentSmokeRunnerTest {

    @Test
    @DisplayName("Smoke-проверка для конфигурации dev: 2 трека, 2 мин демо")
    void testSmokeScenarioForDevEnvironment() {
        ApplicationConfig devConfig = ApplicationConfig.loadFromFile(Path.of("config", "dev.properties"));
        IPlaylistRepository repository = new PlaylistRepository();
        PlaylistService service = new PlaylistService(repository, new MetricsManager(), devConfig);

        SmokeTestReport report = DeploymentSmokeRunner.runAndVerify(service, repository, devConfig);

        assertTrue(report.isPassed());
        assertEquals("dev", report.getEnvironment());
        assertEquals(2, report.getTracksAdded());
        assertEquals(6, report.getTracksRejected());
        assertEquals(2, report.getDemoMinutesUsed());
        assertEquals(1, report.getDemoTracksRejected());
    }

    @Test
    @DisplayName("Smoke-проверка для конфигурации test: 5 треков, 10 мин демо")
    void testSmokeScenarioForTestEnvironment() {
        ApplicationConfig testConfig = ApplicationConfig.loadFromFile(Path.of("config", "test.properties"));
        IPlaylistRepository repository = new PlaylistRepository();
        PlaylistService service = new PlaylistService(repository, new MetricsManager(), testConfig);

        SmokeTestReport report = DeploymentSmokeRunner.runAndVerify(service, repository, testConfig);

        assertTrue(report.isPassed());
        assertEquals("test", report.getEnvironment());
        assertEquals(5, report.getTracksAdded());
        assertEquals(3, report.getTracksRejected());
        assertEquals(10, report.getDemoMinutesUsed());
        assertEquals(1, report.getDemoTracksRejected());
    }
}
