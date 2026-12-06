package by.ipprpo.music.service;

import by.ipprpo.music.config.ApplicationConfig;
import by.ipprpo.music.entity.Playlist;
import by.ipprpo.music.entity.Track;
import by.ipprpo.music.entity.User;
import by.ipprpo.music.metrics.MetricsManager;
import by.ipprpo.music.repository.IPlaylistRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PlaylistService {
    private static final Logger logger = LoggerFactory.getLogger(PlaylistService.class);
    private final IPlaylistRepository repository;
    private final MetricsManager metricsManager;
    private final ApplicationConfig config;
    private final Map<Integer, Integer> demoListeningMinutesByUser = new HashMap<>();

    public PlaylistService(IPlaylistRepository repository) {
        this(repository, MetricsManager.getInstance(), ApplicationConfig.forTests("test", 10, 100, null));
    }

    public PlaylistService(IPlaylistRepository repository, MetricsManager metricsManager) {
        this(repository, metricsManager, ApplicationConfig.forTests("test", 10, 100, null));
    }

    public PlaylistService(
            IPlaylistRepository repository,
            MetricsManager metricsManager,
            ApplicationConfig config) {
        this.repository = Objects.requireNonNull(repository, "Репозиторий плейлистов не может быть null");
        this.metricsManager = Objects.requireNonNull(metricsManager, "MetricsManager не может быть null");
        this.config = Objects.requireNonNull(config, "Конфигурация приложения не может быть null");
    }

    public ApplicationConfig getConfig() {
        return config;
    }

    public void createPlaylist(int playlistId, User owner, String playListName) {
        logger.info("Создание плейлиста: ID={}, название='{}', владелец={}",
                playlistId, playListName, (owner != null ? owner.getName() : "null"));
        Playlist playlist = new Playlist(playlistId, playListName, owner);
        repository.save(playlist);
        metricsManager.recordOperationSuccess();
        logger.info("Плейлист успешно создан и сохранен: ID={}", playlistId);
    }

    public boolean addTrackToPlaylist(int playlistId, Track track) {
        logger.info("Запрос на добавление трека в плейлист ID={}", playlistId);

        if (track == null) {
            logger.error("Критическая ошибка: передан null трек для плейлиста ID={}", playlistId);
            metricsManager.recordOperationError();
            return false;
        }

        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            logger.warn("Предупреждение: плейлист с ID={} не найден (трек '{}' не может быть добавлен)",
                    playlistId, track.getTitle());
            metricsManager.recordOperationError();
            return false;
        }

        if (playlist.getTracks().contains(track)) {
            logger.warn("Предупреждение: трек '{}' уже присутствует в плейлисте ID={} (отклонено как дубликат)",
                    track.getTitle(), playlistId);
            metricsManager.recordOperationError();
            return false;
        }

        int currentSize = playlist.getTracks().size();
        int maxTracks = config.getMaxTracksPerPlaylist();
        if (currentSize >= maxTracks) {
            logger.warn("Отказ [окружение={}]: достигнут лимит треков в плейлисте ID={} "
                            + "(текущее={}, максимум={}). Трек '{}' отклонен.",
                    config.getEnvironment(), playlistId, currentSize, maxTracks, track.getTitle());
            metricsManager.recordOperationError();
            return false;
        }

        playlist.addTrack(track);
        repository.save(playlist);
        metricsManager.recordOperationSuccess();
        logger.info("Успех: трек '{}' (исполнитель: '{}') добавлен в плейлист ID={}, "
                        + "треков: {}/{} [окружение={}]",
                track.getTitle(), track.getArtist(), playlistId,
                playlist.getTracks().size(), maxTracks, config.getEnvironment());
        return true;
    }

    public boolean removeTrackFromPlaylist(int playlistId, Track track) {
        logger.info("Запрос на удаление трека из плейлиста ID={}", playlistId);

        if (track == null) {
            logger.error("Критическая ошибка: передан null трек при удалении из плейлиста ID={}", playlistId);
            metricsManager.recordOperationError();
            return false;
        }

        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            logger.warn("Предупреждение: плейлист с ID={} не найден для удаления трека", playlistId);
            metricsManager.recordOperationError();
            return false;
        }

        boolean removed = playlist.removeTrack(track);
        if (!removed) {
            logger.warn("Предупреждение: трек '{}' отсутствует в плейлисте ID={}, удаление невозможно",
                    track.getTitle(), playlistId);
            metricsManager.recordOperationError();
            return false;
        }

        repository.save(playlist);
        metricsManager.recordOperationSuccess();
        logger.info("Успех: трек '{}' удален из плейлиста ID={}, осталось треков: {}",
                track.getTitle(), playlistId, playlist.getTracks().size());
        return true;
    }

    public boolean playTrack(int playlistId, int trackId) {
        logger.info("Запрос на воспроизведение трека ID={} из плейлиста ID={}", trackId, playlistId);
        long startTime = System.currentTimeMillis();

        Track targetTrack = findPlayableTrack(playlistId, trackId);
        if (targetTrack == null) {
            metricsManager.recordPlaybackError();
            return false;
        }

        long duration = System.currentTimeMillis() - startTime;
        metricsManager.recordPlaybackSuccess(Math.max(duration, 5));
        logger.info("Успех: воспроизведение трека '{}' - '{}' (ID={}) из плейлиста ID={}",
                targetTrack.getArtist(), targetTrack.getTitle(), trackId, playlistId);
        return true;
    }

    public boolean playTrackInDemoMode(int playlistId, int trackId) {
        logger.info("Запрос на демо-прослушивание трека ID={} из плейлиста ID={} [окружение={}]",
                trackId, playlistId, config.getEnvironment());
        long startTime = System.currentTimeMillis();

        Track targetTrack = findPlayableTrack(playlistId, trackId);
        if (targetTrack == null) {
            metricsManager.recordPlaybackError();
            return false;
        }

        int trackDuration = targetTrack.getDurationMinutes();
        if (trackDuration <= 0) {
            logger.warn("Ошибка демо-прослушивания: недопустимая длительность трека '{}' ({} мин)",
                    targetTrack.getTitle(), trackDuration);
            metricsManager.recordPlaybackError();
            return false;
        }

        Playlist playlist = repository.findById(playlistId);
        int userId = playlist.getOwner() != null ? playlist.getOwner().getId() : -1;
        int usedMinutes = demoListeningMinutesByUser.getOrDefault(userId, 0);
        int limitMinutes = config.getMaxDemoListeningMinutes();
        int projectedMinutes = usedMinutes + trackDuration;

        if (projectedMinutes > limitMinutes) {
            logger.warn("Отказ демо-прослушивания [окружение={}]: превышен лимит времени для пользователя ID={} "
                            + "(использовано {} мин + трек '{}' {} мин = {} мин > лимит {} мин)",
                    config.getEnvironment(), userId, usedMinutes, targetTrack.getTitle(),
                    trackDuration, projectedMinutes, limitMinutes);
            metricsManager.recordPlaybackError();
            return false;
        }

        demoListeningMinutesByUser.put(userId, projectedMinutes);
        long elapsed = System.currentTimeMillis() - startTime;
        metricsManager.recordPlaybackSuccess(Math.max(elapsed, 5));
        logger.info("Успех демо-прослушивания [окружение={}]: '{}' - '{}' ({} мин). Использовано {}/{} мин.",
                config.getEnvironment(), targetTrack.getArtist(), targetTrack.getTitle(),
                trackDuration, projectedMinutes, limitMinutes);
        return true;
    }

    public int getUsedDemoListeningMinutes(int userId) {
        return demoListeningMinutesByUser.getOrDefault(userId, 0);
    }

    public int getRemainingDemoListeningMinutes(int userId) {
        int remaining = config.getMaxDemoListeningMinutes() - getUsedDemoListeningMinutes(userId);
        return Math.max(0, remaining);
    }

    public boolean updateAccountSettings(User user, String newQuality, boolean notificationsEnabled) {
        return updateAccountSettings(user, newQuality, notificationsEnabled, config.getAccountAdminSecret());
    }

    public boolean updateAccountSettings(
            User user,
            String newQuality,
            boolean notificationsEnabled,
            String providedSecret) {
        if (user == null) {
            logger.error("Ошибка изменения настроек учетной записи: пользователь равен null");
            metricsManager.recordOperationError();
            return false;
        }
        if (newQuality == null || newQuality.isBlank()) {
            logger.warn("Отказано в изменении настроек учетной записи пользователя '{}': "
                    + "качество звука не может быть пустым", user.getName());
            metricsManager.recordOperationError();
            return false;
        }
        if (!config.hasAccountAdminSecret()) {
            logger.warn("Отказано в изменении настроек учетной записи пользователя '{}': "
                    + "секрет административного доступа не задан в конфигурации/окружении", user.getName());
            metricsManager.recordOperationError();
            return false;
        }
        if (!config.verifyAccountAdminSecret(providedSecret)) {
            logger.warn("Отказано в изменении настроек учетной записи пользователя '{}': "
                    + "неверный секрет доступа", user.getName());
            metricsManager.recordOperationError();
            return false;
        }

        user.setPreferredQuality(newQuality.trim());
        user.setNotificationsEnabled(notificationsEnabled);
        metricsManager.recordOperationSuccess();
        logger.info("Настройки учетной записи пользователя '{}' обновлены: preferredQuality='{}', "
                        + "notificationsEnabled={} (авторизация подтверждена, fingerprint={})",
                user.getName(), user.getPreferredQuality(), user.isNotificationsEnabled(),
                config.getSecretFingerprint());
        return true;
    }

    private Track findPlayableTrack(int playlistId, int trackId) {
        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            logger.warn("Ошибка воспроизведения: плейлист ID={} не найден", playlistId);
            return null;
        }

        Track targetTrack = null;
        for (Track track : playlist.getTracks()) {
            if (track.getId() == trackId) {
                targetTrack = track;
                break;
            }
        }

        if (targetTrack == null) {
            logger.warn("Ошибка воспроизведения: трек ID={} отсутствует в плейлисте ID={}",
                    trackId, playlistId);
            return null;
        }

        if (!targetTrack.isAvailable()) {
            logger.warn("Ошибка воспроизведения: трек '{}' (ID={}) недоступен (заблокирован или удален)",
                    targetTrack.getTitle(), trackId);
            return null;
        }

        return targetTrack;
    }
}
