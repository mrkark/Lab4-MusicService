package by.ipprpo.music;

import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.config.ConfigurationException;
import by.ipprpo.music.entity.Playlist;
import by.ipprpo.music.entity.Track;
import by.ipprpo.music.entity.User;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.repository.IPlaylistRepository;
import by.ipprpo.music.repository.PlaylistRepository;
import by.ipprpo.music.service.PlaylistService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DeploymentSmokeRunner {
    private static final Logger logger = LoggerFactory.getLogger(DeploymentSmokeRunner.class);

    public static void main(String[] args) {
        logger.info("=== Демонстрационный smoke-тест развертывания (ЛР №8, Вариант 11) ===");
        ApplicationConfig config;
        try {
            config = ApplicationConfig.load();
        } catch (ConfigurationException e) {
            logger.error("Smoke-тест остановлен из-за ошибки конфигурации: {}", e.getMessage());
            System.err.println("ОШИБКА КОНФИГУРАЦИИ: " + e.getMessage());
            System.exit(1);
            return;
        }

        IPlaylistRepository repository = new PlaylistRepository();
        MetricsManager metricsManager = MetricsManager.getInstance();
        PlaylistService playlistService = new PlaylistService(repository, metricsManager, config);

        SmokeTestReport report = runAndVerify(playlistService, repository, config);
        if (!report.isPassed()) {
            logger.error("SMOKE-ТЕСТ ПРОВАЛЕН: {}", report.getFailureReason());
            System.err.println("SMOKE TEST FAILED: " + report.getFailureReason());
            System.exit(1);
            return;
        }
        logger.info("SMOKE-ТЕСТ УСПЕШНО ПРОЙДЕН: {}", report.formatSummary());
    }

    public static SmokeTestReport runAndVerify(
            PlaylistService playlistService,
            IPlaylistRepository repository,
            ApplicationConfig config) {
        logger.info("--- Запуск сценария Варианта 11: app='{}', окружение='{}', maxTracks={}, maxDemoMinutes={} ---",
                config.getAppName(),
                config.getEnvironment(),
                config.getMaxTracksPerPlaylist(),
                config.getMaxDemoListeningMinutes());

        String expectedEnv = System.getProperty("expected.env");
        if (expectedEnv != null && !expectedEnv.isBlank()
                && !expectedEnv.trim().equalsIgnoreCase(config.getEnvironment())) {
            return SmokeTestReport.failed(config, 0, 0, 0, 0,
                    "Ожидалось окружение '" + expectedEnv.trim()
                            + "', но загружено '" + config.getEnvironment() + "'");
        }

        User user = new User(1, "Ivan");
        playlistService.createPlaylist(1, user, "Imagine Dragons - Mix");

        List<Track> candidateTracks = List.of(
                new Track(1, "Believer", "Imagine Dragons", true, 2),
                new Track(2, "Natural", "Imagine Dragons", true, 3),
                new Track(3, "Thunder", "Imagine Dragons", true, 2),
                new Track(4, "Demons", "Imagine Dragons", true, 3),
                new Track(5, "Whatever It Takes", "Imagine Dragons", true, 2),
                new Track(6, "Bones", "Imagine Dragons", true, 3),
                new Track(7, "Enemy", "Imagine Dragons", true, 2),
                new Track(8, "Sharks", "Imagine Dragons", true, 3)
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

        int expectedAdded = Math.min(candidateTracks.size(), config.getMaxTracksPerPlaylist());
        int expectedRejected = candidateTracks.size() - expectedAdded;
        Playlist playlist = repository.findById(1);
        if (playlist == null || playlist.getTracks().size() != expectedAdded || addedCount != expectedAdded) {
            return SmokeTestReport.failed(config, addedCount, rejectedCount, 0, 0,
                    "Ожидалось добавление " + expectedAdded + " треков при лимите "
                            + config.getMaxTracksPerPlaylist() + ", фактически добавлено: " + addedCount);
        }
        if (rejectedCount != expectedRejected) {
            return SmokeTestReport.failed(config, addedCount, rejectedCount, 0, 0,
                    "Ожидалось отклонение " + expectedRejected + " треков сверх лимита, фактически отклонено: "
                            + rejectedCount);
        }

        logger.info("--- 2. Демонстрационное прослушивание (лимит: {} мин) ---",
                config.getMaxDemoListeningMinutes());
        int expectedUsedMinutes = 0;
        int demoRejectedCount = 0;
        int totalPlaylistMinutes = 0;
        for (Track track : playlist.getTracks()) {
            totalPlaylistMinutes += track.getDurationMinutes();
            boolean shouldAllow = expectedUsedMinutes + track.getDurationMinutes()
                    <= config.getMaxDemoListeningMinutes();
            boolean played = playlistService.playTrackInDemoMode(1, track.getId());
            if (played != shouldAllow) {
                return SmokeTestReport.failed(config, addedCount, rejectedCount,
                        playlistService.getUsedDemoListeningMinutes(user.getId()), demoRejectedCount,
                        "Некорректное применение лимита демо-прослушивания для трека '"
                                + track.getTitle() + "' (" + track.getDurationMinutes()
                                + " мин): ожидалось allowed=" + shouldAllow + ", получено=" + played);
            }
            if (played) {
                expectedUsedMinutes += track.getDurationMinutes();
            } else {
                demoRejectedCount++;
            }
        }

        int actualUsedMinutes = playlistService.getUsedDemoListeningMinutes(user.getId());
        int remainingMinutes = playlistService.getRemainingDemoListeningMinutes(user.getId());
        logger.info("Итог демо-прослушивания [{}]: использовано {} из {} мин (осталось {} мин, отклонено={})",
                config.getEnvironment(), actualUsedMinutes, config.getMaxDemoListeningMinutes(),
                remainingMinutes, demoRejectedCount);

        if (actualUsedMinutes != expectedUsedMinutes || actualUsedMinutes > config.getMaxDemoListeningMinutes()) {
            return SmokeTestReport.failed(config, addedCount, rejectedCount, actualUsedMinutes, demoRejectedCount,
                    "Нарушен лимит демо-прослушивания: использовано " + actualUsedMinutes
                            + " мин при лимите " + config.getMaxDemoListeningMinutes());
        }
        if (totalPlaylistMinutes > config.getMaxDemoListeningMinutes() && demoRejectedCount == 0) {
            return SmokeTestReport.failed(config, addedCount, rejectedCount, actualUsedMinutes, demoRejectedCount,
                    "Ожидался хотя бы один отказ при превышении лимита времени прослушивания");
        }

        logger.info("--- 3. Проверка операции настроек учетной записи (секрет: {}) ---",
                config.hasAccountAdminSecret() ? "настроен" : "не задан");
        boolean updated = playlistService.updateAccountSettings(user, "LOSSLESS", false);
        if (config.hasAccountAdminSecret() && !updated) {
            return SmokeTestReport.failed(config, addedCount, rejectedCount, actualUsedMinutes, demoRejectedCount,
                    "Секрет настроен, но обновление настроек учетной записи завершилось отказом");
        }
        if (!config.hasAccountAdminSecret() && updated) {
            return SmokeTestReport.failed(config, addedCount, rejectedCount, actualUsedMinutes, demoRejectedCount,
                    "Секрет не задан, но обновление настроек учетной записи было ошибочно разрешено");
        }
        logger.info("Результат изменения настроек учетной записи: {} (quality='{}', notifications={})",
                updated ? "УСПЕШНО" : "ОТКЛОНЕНО (ожидаемо без секрета)",
                user.getPreferredQuality(),
                user.isNotificationsEnabled());

        return SmokeTestReport.passed(
                config, addedCount, rejectedCount, actualUsedMinutes, demoRejectedCount);
    }

    public static final class SmokeTestReport {
        private final boolean passed;
        private final String environment;
        private final int maxTracksLimit;
        private final int maxDemoMinutesLimit;
        private final int tracksAdded;
        private final int tracksRejected;
        private final int demoMinutesUsed;
        private final int demoTracksRejected;
        private final String failureReason;

        private SmokeTestReport(
                boolean passed,
                String environment,
                int maxTracksLimit,
                int maxDemoMinutesLimit,
                int tracksAdded,
                int tracksRejected,
                int demoMinutesUsed,
                int demoTracksRejected,
                String failureReason) {
            this.passed = passed;
            this.environment = environment;
            this.maxTracksLimit = maxTracksLimit;
            this.maxDemoMinutesLimit = maxDemoMinutesLimit;
            this.tracksAdded = tracksAdded;
            this.tracksRejected = tracksRejected;
            this.demoMinutesUsed = demoMinutesUsed;
            this.demoTracksRejected = demoTracksRejected;
            this.failureReason = failureReason;
        }

        private static SmokeTestReport passed(
                ApplicationConfig config,
                int tracksAdded,
                int tracksRejected,
                int demoMinutesUsed,
                int demoTracksRejected) {
            return new SmokeTestReport(
                    true,
                    config.getEnvironment(),
                    config.getMaxTracksPerPlaylist(),
                    config.getMaxDemoListeningMinutes(),
                    tracksAdded,
                    tracksRejected,
                    demoMinutesUsed,
                    demoTracksRejected,
                    null);
        }

        private static SmokeTestReport failed(
                ApplicationConfig config,
                int tracksAdded,
                int tracksRejected,
                int demoMinutesUsed,
                int demoTracksRejected,
                String reason) {
            return new SmokeTestReport(
                    false,
                    config.getEnvironment(),
                    config.getMaxTracksPerPlaylist(),
                    config.getMaxDemoListeningMinutes(),
                    tracksAdded,
                    tracksRejected,
                    demoMinutesUsed,
                    demoTracksRejected,
                    reason);
        }

        public boolean isPassed() {
            return passed;
        }

        public String getEnvironment() {
            return environment;
        }

        public int getMaxTracksLimit() {
            return maxTracksLimit;
        }

        public int getMaxDemoMinutesLimit() {
            return maxDemoMinutesLimit;
        }

        public int getTracksAdded() {
            return tracksAdded;
        }

        public int getTracksRejected() {
            return tracksRejected;
        }

        public int getDemoMinutesUsed() {
            return demoMinutesUsed;
        }

        public int getDemoTracksRejected() {
            return demoTracksRejected;
        }

        public String getFailureReason() {
            return failureReason;
        }

        public String formatSummary() {
            return String.format(
                    "env=%s, tracksAdded=%d/%d (rejected=%d), demoMinutesUsed=%d/%d (demoRejected=%d)",
                    environment,
                    tracksAdded,
                    maxTracksLimit,
                    tracksRejected,
                    demoMinutesUsed,
                    maxDemoMinutesLimit,
                    demoTracksRejected);
        }
    }
}
