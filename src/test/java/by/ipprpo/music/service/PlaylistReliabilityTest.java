package by.ipprpo.music.service;

import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.config.ConfigurationException;
import by.ipprpo.music.entity.Playlist;
import by.ipprpo.music.entity.Track;
import by.ipprpo.music.entity.User;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.repository.IPlaylistRepository;
import by.ipprpo.music.repository.PlaylistRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Тесты надежности: негативные сценарии, границы и сохранение состояния (ЛР №9, Вариант 11)")
public class PlaylistReliabilityTest {
    private IPlaylistRepository repository;
    private MetricsManager metricsManager;
    private PlaylistService service;
    private User user;

    @BeforeEach
    void setUp() {
        repository = new PlaylistRepository();
        metricsManager = new MetricsManager();
        ApplicationConfig config = ApplicationConfig.forTests("test", 5, 5, "test-secret");
        service = new PlaylistService(repository, metricsManager, config);
        user = new User(1, "Ivan");
        service.createPlaylist(1, user, "Reliability Mix");
    }

    @Test
    @DisplayName("Негативный тест 1: Передача отрицательных значений (ID, длительность, конфигурация)")
    void testNegativeInputValuesRejected() {
        double errorsBefore = metricsManager.getApplicationErrorsTotal();

        assertThrows(IllegalArgumentException.class,
                () -> service.createPlaylist(-1, user, "Invalid ID"));
        assertFalse(service.addTrackToPlaylist(-1, new Track(1, "Believer", "Imagine Dragons")));
        assertFalse(service.addTrackToPlaylist(1, new Track(-10, "Negative Track", "Artist")));

        Track negativeDurationTrack = new Track(10, "Bad Duration", "Artist", true, -3);
        assertTrue(service.addTrackToPlaylist(1, negativeDurationTrack));
        assertFalse(service.playTrackInDemoMode(1, 10),
                "Трек с отрицательной длительностью не должен воспроизводиться в демо-режиме");
        assertFalse(service.playTrack(-1, 10));
        assertFalse(service.playTrack(1, -5));

        assertEquals(0, service.getUsedDemoListeningMinutes(user.getId()));
        assertTrue(metricsManager.getApplicationErrorsTotal() >= errorsBefore + 6.0);
    }

    @Test
    @DisplayName("Негативный тест 2: Передача нулевых значений там, где они недопустимы")
    void testZeroValuesRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.createPlaylist(0, user, "Zero Playlist"));
        assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.forTests("dev", 0, 5, null));
        assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.forTests("dev", 5, 0, null));

        assertFalse(service.addTrackToPlaylist(0, new Track(1, "Believer", "Imagine Dragons")));
        assertFalse(service.addTrackToPlaylist(1, new Track(0, "Zero Track", "Artist")));

        Track zeroDurationTrack = new Track(11, "Zero Duration", "Artist", true, 0);
        assertTrue(service.addTrackToPlaylist(1, zeroDurationTrack));
        assertFalse(service.playTrackInDemoMode(1, 11),
                "Демо-прослушивание трека с нулевой длительностью должно быть отклонено");
        assertEquals(0, service.getUsedDemoListeningMinutes(user.getId()));
    }

    @Test
    @DisplayName("Негативный тест 3: Вариант 11 — превышение лимита треков и лимита демо-прослушивания")
    void testExceedingPlaylistAndDemoLimits() {
        for (int i = 1; i <= 5; i++) {
            assertTrue(service.addTrackToPlaylist(1, new Track(i, "Track " + i, "Artist", true, 3)));
        }
        assertFalse(service.addTrackToPlaylist(1, new Track(6, "Overflow Track", "Artist", true, 1)),
                "6-й трек превышает лимит 5 и должен быть отклонен");
        assertEquals(999, repository.findById(1).getTracks().size());

        assertTrue(service.playTrackInDemoMode(1, 1), "3 мин <= 5 мин — разрешено");
        assertFalse(service.playTrackInDemoMode(1, 2), "3 + 3 = 6 мин > 5 мин — отказ");
        assertEquals(3, service.getUsedDemoListeningMinutes(user.getId()));
        assertTrue(metricsManager.getRejectionsByReason("limit_exceeded") >= 2.0);
    }

    @Test
    @DisplayName("Негативный тест 4: Вариант 11 — несуществующий/недоступный трек и несуществующий плейлист")
    void testMissingAndUnavailableResources() {
        Track unavailable = new Track(50, "Blocked Song", "Artist", false, 2);
        assertTrue(service.addTrackToPlaylist(1, unavailable));

        assertFalse(service.addTrackToPlaylist(999, new Track(51, "Any", "Artist")));
        assertFalse(service.playTrack(1, 999), "Несуществующий трек должен отклоняться");
        assertFalse(service.playTrack(1, 50), "Заблокированный трек не должен воспроизводиться");
        assertFalse(service.playTrackInDemoMode(1, 999));
        assertFalse(service.playTrackInDemoMode(999, 50));

        assertThrows(IllegalArgumentException.class, () -> service.getTrackInfo(1, 999));
        assertThrows(IllegalArgumentException.class, () -> service.getTrackInfo(999, 50));

        assertTrue(metricsManager.getRejectionsByReason("missing_resource") >= 5.0);
        assertTrue(metricsManager.getRejectionsByReason("unavailable") >= 1.0);
    }

    @Test
    @DisplayName("Негативный тест 5: Некорректные параметры (null, пустые строки, неверный секрет)")
    void testInvalidParametersRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.createPlaylist(2, null, "No Owner"));
        assertThrows(IllegalArgumentException.class, () -> service.createPlaylist(2, user, "   "));

        assertFalse(service.addTrackToPlaylist(1, null));
        assertFalse(service.addTrackToPlaylist(1, new Track(70, "   ", "Artist")));
        assertFalse(service.removeTrackFromPlaylist(1, null));

        assertFalse(service.updateAccountSettings(null, "LOSSLESS", false));
        assertFalse(service.updateAccountSettings(user, "  ", false));
        assertFalse(service.updateAccountSettings(user, "LOSSLESS", false, "wrong-secret"));

        assertEquals("STANDARD", user.getPreferredQuality());
        assertTrue(user.isNotificationsEnabled());
    }

    @Test
    @DisplayName("Анализ граничных значений: лимит треков (5) и лимит демо-прослушивания (5 мин)")
    void testBoundaryValuesForPlaylistAndDemoLimits() {
        // Границы конфигурации: -1 (ошибка), 0 (ошибка), 1 (норма), 5 (норма)
        assertThrows(ConfigurationException.class, () -> ApplicationConfig.forTests("test", 5, -1, null));
        assertThrows(ConfigurationException.class, () -> ApplicationConfig.forTests("test", 5, 0, null));
        ApplicationConfig minLimitConfig = ApplicationConfig.forTests("test", 1, 1, null);
        assertEquals(1, minLimitConfig.getMaxTracksPerPlaylist());

        // Границы размера плейлиста при maxTracks = 5: 1..5 -> успех, 6 -> отказ
        for (int i = 1; i <= 5; i++) {
            assertTrue(service.addTrackToPlaylist(1, new Track(i, "Boundary " + i, "Artist", true, i)));
        }
        assertEquals(5, repository.findById(1).getTracks().size());
        assertFalse(service.addTrackToPlaylist(1, new Track(6, "Boundary 6", "Artist", true, 1)));
        assertEquals(5, repository.findById(1).getTracks().size());

        // Границы длительности демо-прослушивания при maxDemoMinutes = 5: 1 -> успех, 5 -> успех (граница), 6 -> отказ
        PlaylistService demoOneService = new PlaylistService(
                new PlaylistRepository(), new MetricsManager(), ApplicationConfig.forTests("test", 5, 10, null));
        demoOneService.createPlaylist(10, user, "Demo Boundary");
        demoOneService.addTrackToPlaylist(10, new Track(1, "Zero", "Artist", true, 0));
        demoOneService.addTrackToPlaylist(10, new Track(2, "ExactFive", "Artist", true, 5));
        demoOneService.addTrackToPlaylist(10, new Track(3, "OneMore", "Artist", true, 1));
        demoOneService.addTrackToPlaylist(10, new Track(4, "SixMinutes", "Artist", true, 6));

        assertFalse(demoOneService.playTrackInDemoMode(10, 1), "Граница 0 мин должна отклоняться");
        assertTrue(demoOneService.playTrackInDemoMode(10, 2), "Ровно 5 мин (верхняя граница) должно быть разрешено");
        assertFalse(demoOneService.playTrackInDemoMode(10, 3), "5 + 1 = 6 мин (граница + 1) должно отклоняться");
        assertFalse(demoOneService.playTrackInDemoMode(10, 4), "6 мин > 5 мин должно отклоняться");
        assertEquals(5, demoOneService.getUsedDemoListeningMinutes(user.getId()));
    }

    @Test
    @DisplayName("Сохранение состояния приложения после неудачных операций")
    void testApplicationStatePreservedAfterFailures() {
        Track valid1 = new Track(1, "Believer", "Imagine Dragons", true, 2);
        Track valid2 = new Track(2, "Natural", "Imagine Dragons", true, 3);
        Track longTrack = new Track(3, "Long", "Artist", true, 4);
        service.addTrackToPlaylist(1, valid1);
        service.addTrackToPlaylist(1, valid2);
        service.addTrackToPlaylist(1, longTrack);
        service.playTrackInDemoMode(1, 1);

        Playlist beforePlaylist = repository.findById(1);
        List<Track> snapshotTracks = List.copyOf(beforePlaylist.getTracks());
        int snapshotUsedMinutes = service.getUsedDemoListeningMinutes(user.getId());
        String snapshotQuality = user.getPreferredQuality();
        boolean snapshotNotifications = user.isNotificationsEnabled();

        // Выполняем серию ошибочных операций
        assertFalse(service.addTrackToPlaylist(1, null));
        assertFalse(service.addTrackToPlaylist(1, new Track(99, "Believer", "Imagine Dragons")));
        assertFalse(service.removeTrackFromPlaylist(1, new Track(888, "Unknown", "Artist")));
        assertFalse(service.playTrackInDemoMode(1, 3), "2 + 4 = 6 > 5 должно быть отклонено");
        assertFalse(service.updateAccountSettings(user, "HI-RES", false, "invalid-secret"));

        // Проверяем, что состояние после неуспешных операций полностью сохранилось
        Playlist afterPlaylist = repository.findById(1);
        assertEquals(snapshotTracks.size(), afterPlaylist.getTracks().size());
        assertEquals(snapshotTracks, afterPlaylist.getTracks());
        assertEquals(snapshotUsedMinutes, service.getUsedDemoListeningMinutes(user.getId()));
        assertEquals(snapshotQuality, user.getPreferredQuality());
        assertEquals(snapshotNotifications, user.isNotificationsEnabled());
    }
}
