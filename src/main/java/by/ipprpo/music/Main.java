package by.ipprpo.music;

import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.config.ConfigurationException;
import by.ipprpo.music.entity.Track;
import by.ipprpo.music.entity.User;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.metrics.MetricsServer;
import by.ipprpo.music.repository.IPlaylistRepository;
import by.ipprpo.music.repository.PlaylistRepository;
import by.ipprpo.music.service.PlaylistService;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Main {
    private static final Logger logger = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        logger.info("=== Запуск приложения: Музыкальный сервис (ЛР №7, Вариант 11) ===");

        ApplicationConfig config;
        try {
            config = ApplicationConfig.load();
        } catch (ConfigurationException e) {
            logger.error("Запуск остановлен из-за ошибки конфигурации: {}", e.getMessage());
            System.err.println("ОШИБКА КОНФИГУРАЦИИ: " + e.getMessage());
            System.exit(1);
            return;
        }

        boolean checkConfigOnly = hasFlag(args, "--check-config");
        boolean demoOnly = hasFlag(args, "--demo");
        boolean exitImmediately = hasFlag(args, "--exit") || hasFlag(args, "--test");

        if (checkConfigOnly) {
            logger.info("Режим проверки конфигурации (--check-config): конфигурация окружения '{}' корректна.",
                    config.getEnvironment());
            logger.info("Параметры: maxDemoListeningMinutes={}, maxTracksPerPlaylist={}, "
                            + "loggingLevel={}, serverPort={}, secretConfigured={}",
                    config.getMaxDemoListeningMinutes(),
                    config.getMaxTracksPerPlaylist(),
                    config.getLoggingLevel(),
                    config.getServerPort(),
                    config.hasAccountAdminSecret());
            return;
        }

        IPlaylistRepository repository = new PlaylistRepository();
        MetricsManager metricsManager = MetricsManager.getInstance();
        PlaylistService playlistService = new PlaylistService(repository, metricsManager, config);

        runDomainScenario(playlistService, repository, config);

        if (demoOnly) {
            logger.info("Демонстрационный сценарий (--demo) для окружения '{}' завершен.",
                    config.getEnvironment());
            return;
        }

        int port = resolvePort(args, config.getServerPort());
        MetricsServer metricsServer = new MetricsServer(port, playlistService, metricsManager);
        try {
            metricsServer.start();
        } catch (IOException e) {
            logger.error("Не удалось запустить HTTP сервер метрик: {}", e.getMessage());
            System.exit(1);
            return;
        }

        logger.info("=================================================================");
        logger.info("Приложение '{}' готово к работе (окружение={})!",
                config.getAppName(), config.getEnvironment());
        logger.info("Endpoint метрик: http://localhost:{}/metrics", port);
        logger.info("Веб-интерфейс:   http://localhost:{}/", port);
        logger.info("Показатели: Total={}, Success={}, Errors={}",
                (long) metricsManager.getOperationsTotal(),
                (long) metricsManager.getOperationsSuccessTotal(),
                (long) metricsManager.getOperationsErrorTotal());
        logger.info("=================================================================");

        if (exitImmediately) {
            metricsServer.stop();
            logger.info("Флаг немедленного завершения обнаружен. Остановка.");
            return;
        }

        Runtime.getRuntime().addShutdownHook(new Thread(metricsServer::stop));

        try {
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            metricsServer.stop();
        }
    }

    private static void runDomainScenario(
            PlaylistService playlistService,
            IPlaylistRepository repository,
            ApplicationConfig config) {
        logger.info("--- Сценарий Варианта 11: окружение='{}', maxTracks={}, maxDemoMinutes={} ---",
                config.getEnvironment(),
                config.getMaxTracksPerPlaylist(),
                config.getMaxDemoListeningMinutes());

        User user = new User(1, "Ivan");
        playlistService.createPlaylist(1, user, "Imagine Dragons - Mix");

        List<Track> candidateTracks = List.of(
                new Track(1, "Believer", "Imagine Dragons", true, 2),
                new Track(2, "Natural", "Imagine Dragons", true, 3),
                new Track(3, "Thunder", "Imagine Dragons", true, 2),
                new Track(4, "Demons", "Imagine Dragons", true, 3),
                new Track(5, "Whatever It Takes", "Imagine Dragons", true, 2),
                new Track(6, "Bones", "Imagine Dragons", true, 3)
        );

        logger.info("--- 1. Добавление треков в плейлист (лимит: {}) ---", config.getMaxTracksPerPlaylist());
        int addedCount = 0;
        int rejectedCount = 0;
        for (Track track : candidateTracks) {
            if (playlistService.addTrackToPlaylist(1, track)) {
                addedCount++;
            } else {
                rejectedCount++;
            }
        }
        logger.info("Итог добавления в плейлист [{}]: добавлено={}, отклонено по лимиту={}",
                config.getEnvironment(), addedCount, rejectedCount);

        logger.info("--- 2. Демонстрационное прослушивание (лимит: {} мин) ---",
                config.getMaxDemoListeningMinutes());
        for (Track track : repository.findById(1).getTracks()) {
            playlistService.playTrackInDemoMode(1, track.getId());
        }
        logger.info("Итог демо-прослушивания [{}]: использовано {} из {} мин (осталось {} мин)",
                config.getEnvironment(),
                playlistService.getUsedDemoListeningMinutes(user.getId()),
                config.getMaxDemoListeningMinutes(),
                playlistService.getRemainingDemoListeningMinutes(user.getId()));

        logger.info("--- 3. Тестовая операция изменения настроек учетной записи ---");
        boolean updated = playlistService.updateAccountSettings(user, "LOSSLESS", false);
        logger.info("Результат изменения настроек учетной записи: {} (quality='{}', notifications={})",
                updated ? "УСПЕШНО" : "ОТКЛОНЕНО",
                user.getPreferredQuality(),
                user.isNotificationsEnabled());
    }

    private static boolean hasFlag(String[] args, String flag) {
        for (String arg : args) {
            if (flag.equals(arg)) {
                return true;
            }
        }
        return false;
    }

    private static int resolvePort(String[] args, int defaultPort) {
        for (String arg : args) {
            if (!arg.startsWith("--")) {
                try {
                    return Integer.parseInt(arg);
                } catch (NumberFormatException ignored) {
                    // ignore non-numeric arguments
                }
            }
        }
        return defaultPort;
    }
}
