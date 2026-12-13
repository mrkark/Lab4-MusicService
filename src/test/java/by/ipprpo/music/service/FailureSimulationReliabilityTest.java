package by.ipprpo.music.service;

import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.config.ConfigurationException;
import by.ipprpo.music.entity.Track;
import by.ipprpo.music.entity.User;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.repository.IPlaylistRepository;
import by.ipprpo.music.repository.PlaylistRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Моделирование сбоев, отказов зависимости и восстановления (ЛР №9, Вариант 11)")
public class FailureSimulationReliabilityTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Сценарий 1: Моделирование 5 некорректных входных ситуаций и регистрация метрик")
    void testFiveInvalidInputsSimulationAndMetrics() {
        IPlaylistRepository repository = new PlaylistRepository();
        MetricsManager metrics = new MetricsManager();
        ApplicationConfig config = ApplicationConfig.forTests("dev", 2, 2, null);
        PlaylistService service = new PlaylistService(repository, metrics, config);

        User user = new User(1, "Ivan");
        service.createPlaylist(1, user, "Dev Mix");
        service.addTrackToPlaylist(1, new Track(1, "Believer", "Imagine Dragons", true, 2));
        service.addTrackToPlaylist(1, new Track(2, "BadDur", "Artist", true, -1));

        double errorsBefore = metrics.getOperationsErrorTotal();
        double appErrorsBefore = metrics.getApplicationErrorsTotal();

        // 1. Отрицательный ID трека
        assertFalse(service.playTrack(1, -5));
        // 2. Отрицательная длительность трека в демо-режиме
        assertFalse(service.playTrackInDemoMode(1, 2));
        // 3. Несуществующий трек
        assertFalse(service.playTrack(1, 999));
        // 4. Null-трек при добавлении
        assertFalse(service.addTrackToPlaylist(1, null));
        // 5. Превышение лимита треков в плейлисте (dev = 2)
        assertFalse(service.addTrackToPlaylist(1, new Track(3, "Thunder", "Imagine Dragons", true, 2)));

        assertEquals(errorsBefore + 5.0, metrics.getOperationsErrorTotal(), 0.001);
        assertEquals(appErrorsBefore + 5.0, metrics.getApplicationErrorsTotal(), 0.001);
        assertEquals(2, repository.findById(1).getTracks().size(),
                "Состояние плейлиста должно сохраниться без некорректных изменений");
    }

    @Test
    @DisplayName("Сценарий 2: Моделирование ошибки конфигурации (временная копия без обязательного параметра)")
    void testConfigurationFailureSimulationOnTempCopy() throws IOException {
        String devContent = Files.readString(Path.of("config", "dev.properties"), StandardCharsets.UTF_8);
        String brokenContent = devContent.replace("music.playlist.max-tracks=2", "music.playlist.max-tracks=-2");
        Path brokenCopy = tempDir.resolve("dev-broken.properties");
        Files.writeString(brokenCopy, brokenContent, StandardCharsets.UTF_8);

        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.loadFromFile(brokenCopy));
        assertTrue(ex.getMessage().contains("music.playlist.max-tracks"));

        // Исходная конфигурация dev.properties остается корректной
        ApplicationConfig validDev = ApplicationConfig.loadFromFile(Path.of("config", "dev.properties"));
        assertEquals(2, validDev.getMaxTracksPerPlaylist());
    }

    @Test
    @DisplayName("Сценарий 3 (Вариант 11): Моделирование отказа службы получения информации о треке")
    void testTrackMetadataDependencyFailureSimulation() {
        IPlaylistRepository repository = new PlaylistRepository();
        MetricsManager metrics = new MetricsManager();
        ApplicationConfig config = ApplicationConfig.forTests("test", 10, 5, null);
        PlaylistService failingMetadataService = new PlaylistService(
                repository, metrics, config, new FailingTrackMetadataService());

        User user = new User(1, "Ivan");
        failingMetadataService.createPlaylist(1, user, "Mix");
        failingMetadataService.addTrackToPlaylist(1, new Track(1, "Believer", "Imagine Dragons", true, 2));

        // Прямой запрос информации о треке должен выбросить TrackMetadataException и зафиксировать ошибку
        TrackMetadataException ex = assertThrows(TrackMetadataException.class,
                () -> failingMetadataService.getTrackInfo(1, 1));
        assertTrue(ex.getMessage().contains("недоступна"));
        assertEquals(1.0, metrics.getTrackInfoErrorTotal(), 0.001);
        assertTrue(metrics.getApplicationErrorsTotal() >= 2.0);
        assertTrue(metrics.getRejectionsByReason("dependency_failure") >= 1.0);

        // Воспроизведение с необязательным обогащением метаданными не отменяется, но сбой фиксируется в метриках
        boolean played = failingMetadataService.playTrackWithMetadata(1, 1);
        assertTrue(played, "Основная операция воспроизведения не должна отменяться при сбое метаданных");
        assertEquals(2.0, metrics.getTrackInfoErrorTotal(), 0.001);
        assertEquals(1, repository.findById(1).getTracks().size());
    }

    @Test
    @DisplayName("Сценарий 4: Восстановление и продолжение работы после обработки ошибки + Prometheus scrape")
    void testRecoveryAfterErrorsAndPrometheusMetricsOutput() {
        IPlaylistRepository repository = new PlaylistRepository();
        MetricsManager metrics = new MetricsManager();
        ApplicationConfig config = ApplicationConfig.forTests("test", 10, 5, null);
        PlaylistService service = new PlaylistService(repository, metrics, config);

        User user = new User(1, "Ivan");
        service.createPlaylist(1, user, "Recovery Mix");
        service.addTrackToPlaylist(1, new Track(1, "Believer", "Imagine Dragons", true, 2));

        // 1. Корректная операция
        assertTrue(service.playTrack(1, 1));
        String info = service.getTrackInfo(1, 1);
        assertTrue(info.contains("Believer"));

        // 2. Моделируем ошибки
        assertFalse(service.playTrack(1, 999));
        assertThrows(IllegalArgumentException.class, () -> service.getTrackInfo(1, -1));

        // 3. Повторная корректная операция после ошибок
        assertTrue(service.playTrack(1, 1));
        assertTrue(service.playTrackInDemoMode(1, 1));

        assertEquals(6.0, metrics.getOperationsSuccessTotal(), 0.001);
        assertEquals(2.0, metrics.getOperationsErrorTotal(), 0.001);
        assertEquals(2.0, metrics.getApplicationErrorsTotal(), 0.001);

        String scrape = metrics.scrape();
        assertTrue(scrape.contains("application_operations_total"));
        assertTrue(scrape.contains("application_errors_total"));
        assertTrue(scrape.contains("application_reliability_operations_total{result=\"success\"}"));
        assertTrue(scrape.contains("application_reliability_operations_total{result=\"error\"}"));
        assertTrue(scrape.contains("music_service_rejections_total"));
    }
}
