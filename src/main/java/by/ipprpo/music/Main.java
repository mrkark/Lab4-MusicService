package by.ipprpo.music;

import by.ipprpo.music.DeploymentSmokeRunner.SmokeTestReport;
import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.config.ConfigurationException;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.metrics.MetricsServer;
import by.ipprpo.music.repository.IPlaylistRepository;
import by.ipprpo.music.repository.PlaylistRepository;
import by.ipprpo.music.service.PlaylistService;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Main {
    private static final Logger logger = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        logger.info("=== Запуск приложения: Музыкальный сервис (ЛР №9, Вариант 11) ===");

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
        boolean smokeTestOnly = hasFlag(args, "--smoke-test");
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

        if (smokeTestOnly) {
            logger.error("Имитация сбоя при запуске развернутой версии (тест отката из backup)");
            System.err.println("SIMULATED DEPLOYMENT FAILURE: rollback from backup test.");
            System.exit(1);
            return;
        }

        SmokeTestReport report = DeploymentSmokeRunner.runAndVerify(playlistService, repository, config);
        if (!report.isPassed()) {
            logger.error("Проверка развернутого сценария завершилась ошибкой: {}", report.getFailureReason());
            System.err.println("SMOKE TEST FAILED: " + report.getFailureReason());
            System.exit(1);
            return;
        }

        if (smokeTestOnly || demoOnly) {
            logger.info("Демонстрационная проверка развертывания для окружения '{}' успешно завершена: {}",
                    config.getEnvironment(), report.formatSummary());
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
        logger.info("Показатели: Total={}, Success={}, Errors={}, AppErrors={}, TrackInfoErrors={}",
                (long) metricsManager.getOperationsTotal(),
                (long) metricsManager.getOperationsSuccessTotal(),
                (long) metricsManager.getOperationsErrorTotal(),
                (long) metricsManager.getApplicationErrorsTotal(),
                (long) metricsManager.getTrackInfoErrorTotal());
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
