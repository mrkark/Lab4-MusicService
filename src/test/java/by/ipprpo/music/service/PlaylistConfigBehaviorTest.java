package by.ipprpo.music.service;

import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.entity.Track;
import by.ipprpo.music.entity.User;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.repository.IPlaylistRepository;
import by.ipprpo.music.repository.PlaylistRepository;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Тесты поведения сервиса при разных конфигурациях (ЛР №7, Вариант 11)")
public class PlaylistConfigBehaviorTest {

    @Test
    @DisplayName("Лимит треков в плейлисте из dev.properties (2) и test.properties (5)")
    void testPlaylistTrackLimitDiffersBetweenDevAndTest() {
        ApplicationConfig devConfig = ApplicationConfig.loadFromFile(Path.of("config", "dev.properties"));
        ApplicationConfig testConfig = ApplicationConfig.loadFromFile(Path.of("config", "test.properties"));

        IPlaylistRepository devRepo = new PlaylistRepository();
        PlaylistService devService = new PlaylistService(devRepo, new MetricsManager(), devConfig);
        User user = new User(1, "Ivan");
        devService.createPlaylist(1, user, "Dev Mix");

        Track t1 = new Track(1, "Track 1", "Artist", true, 2);
        Track t2 = new Track(2, "Track 2", "Artist", true, 2);
        Track t3 = new Track(3, "Track 3", "Artist", true, 2);

        assertTrue(devService.addTrackToPlaylist(1, t1));
        assertTrue(devService.addTrackToPlaylist(1, t2));
        assertFalse(devService.addTrackToPlaylist(1, t3),
                "В dev лимит равен 2, третий трек должен быть отклонен");
        assertEquals(2, devRepo.findById(1).getTracks().size());

        IPlaylistRepository testRepo = new PlaylistRepository();
        PlaylistService testService = new PlaylistService(testRepo, new MetricsManager(), testConfig);
        testService.createPlaylist(1, user, "Test Mix");

        assertTrue(testService.addTrackToPlaylist(1, t1));
        assertTrue(testService.addTrackToPlaylist(1, t2));
        assertTrue(testService.addTrackToPlaylist(1, t3),
                "В test лимит равен 5, третий трек должен успешно добавиться");
        assertTrue(testService.addTrackToPlaylist(1, new Track(4, "Track 4", "Artist", true, 2)));
        assertTrue(testService.addTrackToPlaylist(1, new Track(5, "Track 5", "Artist", true, 2)));
        assertFalse(testService.addTrackToPlaylist(1, new Track(6, "Track 6", "Artist", true, 2)),
                "В test лимит равен 5, шестой трек должен быть отклонен");
        assertEquals(5, testRepo.findById(1).getTracks().size());
    }

    @Test
    @DisplayName("Лимит времени демо-прослушивания в dev (2 мин) и test (10 мин)")
    void testDemoListeningLimitInDevAndTest() {
        ApplicationConfig devConfig = ApplicationConfig.loadFromFile(Path.of("config", "dev.properties"));
        ApplicationConfig testConfig = ApplicationConfig.loadFromFile(Path.of("config", "test.properties"));
        User user = new User(1, "Ivan");

        PlaylistService devService = new PlaylistService(new PlaylistRepository(), new MetricsManager(), devConfig);
        devService.createPlaylist(1, user, "Dev Demo");
        devService.addTrackToPlaylist(1, new Track(1, "Short", "Artist", true, 2));
        devService.addTrackToPlaylist(1, new Track(2, "Medium", "Artist", true, 3));

        assertTrue(devService.playTrackInDemoMode(1, 1), "2 мин укладываются в лимит dev=2 мин");
        assertEquals(2, devService.getUsedDemoListeningMinutes(user.getId()));
        assertEquals(0, devService.getRemainingDemoListeningMinutes(user.getId()));
        assertFalse(devService.playTrackInDemoMode(1, 2), "2 + 3 = 5 мин превышает лимит dev=2 мин");
        assertEquals(2, devService.getUsedDemoListeningMinutes(user.getId()));

        PlaylistService testService = new PlaylistService(new PlaylistRepository(), new MetricsManager(), testConfig);
        testService.createPlaylist(1, user, "Test Demo");
        testService.addTrackToPlaylist(1, new Track(1, "Short", "Artist", true, 2));
        testService.addTrackToPlaylist(1, new Track(2, "Medium", "Artist", true, 3));
        testService.addTrackToPlaylist(1, new Track(3, "Long", "Artist", true, 6));

        assertTrue(testService.playTrackInDemoMode(1, 1));
        assertTrue(testService.playTrackInDemoMode(1, 2));
        assertEquals(5, testService.getUsedDemoListeningMinutes(user.getId()));
        assertEquals(5, testService.getRemainingDemoListeningMinutes(user.getId()));
        assertFalse(testService.playTrackInDemoMode(1, 3), "5 + 6 = 11 мин превышает лимит test=10 мин");
    }

    @Test
    @DisplayName("Тестовая операция изменения настроек учетной записи с использованием секрета")
    void testAccountSettingsUpdateRequiresConfiguredSecret() {
        ApplicationConfig withoutSecret = ApplicationConfig.loadFromFile(Path.of("config", "dev.properties"));
        PlaylistService serviceNoSecret = new PlaylistService(
                new PlaylistRepository(), new MetricsManager(), withoutSecret);
        User user = new User(7, "Elena");

        assertFalse(serviceNoSecret.updateAccountSettings(user, "LOSSLESS", false),
                "Без сконфигурированного секрета операция должна быть отклонена");
        assertEquals("STANDARD", user.getPreferredQuality());
        assertTrue(user.isNotificationsEnabled());

        String dummySecret = "dummy-test-token-777";
        ApplicationConfig withSecret = ApplicationConfig.loadFromFile(
                Path.of("config", "test.properties"), dummySecret);
        PlaylistService serviceWithSecret = new PlaylistService(
                new PlaylistRepository(), new MetricsManager(), withSecret);

        assertFalse(serviceWithSecret.updateAccountSettings(user, "LOSSLESS", false, "invalid-token"),
                "Неверный секрет должен отклоняться");
        assertEquals("STANDARD", user.getPreferredQuality());

        assertTrue(serviceWithSecret.updateAccountSettings(user, "LOSSLESS", false),
                "Корректный секрет должен разрешать изменение настроек учетной записи");
        assertEquals("LOSSLESS", user.getPreferredQuality());
        assertFalse(user.isNotificationsEnabled());
    }
}
