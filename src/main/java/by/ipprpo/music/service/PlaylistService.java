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
    private final TrackMetadataService trackMetadataService;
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
        this(repository, metricsManager, config, new DefaultTrackMetadataService());
    }

    public PlaylistService(
            IPlaylistRepository repository,
            MetricsManager metricsManager,
            ApplicationConfig config,
            TrackMetadataService trackMetadataService) {
        this.repository = Objects.requireNonNull(repository, "Репозиторий плейлистов не может быть null");
        this.metricsManager = Objects.requireNonNull(metricsManager, "MetricsManager не может быть null");
        this.config = Objects.requireNonNull(config, "Конфигурация приложения не может быть null");
        this.trackMetadataService = Objects.requireNonNull(
                trackMetadataService, "Служба метаданных треков не может быть null");
    }

    public ApplicationConfig getConfig() {
        return config;
    }

    public TrackMetadataService getTrackMetadataService() {
        return trackMetadataService;
    }

    public void createPlaylist(int playlistId, User owner, String playListName) {
        logger.info("Начало операции создания плейлиста: ID={}, название='{}', владелец={}",
                playlistId, playListName, (owner != null ? owner.getName() : "null"));

        if (playlistId <= 0) {
            logger.warn("Отказ из-за некорректных входных данных: ID плейлиста должен быть > 0 (передано {})",
                    playlistId);
            metricsManager.recordOperationError("invalid_input");
            throw new IllegalArgumentException("Идентификатор плейлиста должен быть положительным: " + playlistId);
        }
        if (owner == null) {
            logger.warn("Отказ из-за некорректных входных данных: владелец плейлиста ID={} равен null", playlistId);
            metricsManager.recordOperationError("invalid_input");
            throw new IllegalArgumentException("Владелец плейлиста не может быть null");
        }
        if (playListName == null || playListName.isBlank()) {
            logger.warn("Отказ из-за некорректных входных данных: пустое название плейлиста ID={}", playlistId);
            metricsManager.recordOperationError("invalid_input");
            throw new IllegalArgumentException("Название плейлиста не может быть пустым");
        }

        Playlist playlist = new Playlist(playlistId, playListName.trim(), owner);
        repository.save(playlist);
        metricsManager.recordOperationSuccess();
        logger.info("Плейлист успешно создан и сохранен: ID={}", playlistId);
    }

    public boolean addTrackToPlaylist(int playlistId, Track track) {
        logger.info("Запрос на добавление трека в плейлист ID={}", playlistId);

        if (playlistId <= 0) {
            logger.warn("Отказ из-за некорректных входных данных: недопустимый ID плейлиста {}", playlistId);
            metricsManager.recordOperationError("invalid_input");
            return false;
        }

        if (track == null) {
            logger.error("Отказ из-за некорректных входных данных: передан null трек для плейлиста ID={}", playlistId);
            metricsManager.recordOperationError("invalid_input");
            return false;
        }

        if (track.getId() <= 0 || track.getTitle() == null || track.getTitle().isBlank()) {
            logger.warn("Отказ из-за некорректных входных данных: некорректные атрибуты трека (ID={}, title='{}')",
                    track.getId(), track.getTitle());
            metricsManager.recordOperationError("invalid_input");
            return false;
        }

        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            logger.warn("Отказ: плейлист с ID={} не найден (трек '{}' не может быть добавлен)",
                    playlistId, track.getTitle());
            metricsManager.recordOperationError("missing_resource");
            return false;
        }

        if (playlist.getTracks().contains(track)) {
            logger.warn("Отказ из-за нарушения бизнес-ограничения: трек '{}' уже присутствует в плейлисте ID={}",
                    track.getTitle(), playlistId);
            metricsManager.recordOperationError("duplicate");
            return false;
        }

        int currentSize = playlist.getTracks().size();
        int maxTracks = config.getMaxTracksPerPlaylist();
        if (currentSize >= maxTracks) {
            logger.warn("Отказ из-за нарушения бизнес-ограничения [окружение={}]: достигнут лимит треков "
                            + "в плейлисте ID={} (текущее={}, максимум={}). Трек '{}' отклонен.",
                    config.getEnvironment(), playlistId, currentSize, maxTracks, track.getTitle());
            metricsManager.recordOperationError("limit_exceeded");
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

        if (playlistId <= 0 || track == null) {
            logger.error("Отказ из-за некорректных входных данных при удалении трека: playlistId={}, track={}",
                    playlistId, track);
            metricsManager.recordOperationError("invalid_input");
            return false;
        }

        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            logger.warn("Отказ: плейлист с ID={} не найден для удаления трека", playlistId);
            metricsManager.recordOperationError("missing_resource");
            return false;
        }

        boolean removed = playlist.removeTrack(track);
        if (!removed) {
            logger.warn("Отказ: трек '{}' отсутствует в плейлисте ID={}, удаление невозможно",
                    track.getTitle(), playlistId);
            metricsManager.recordOperationError("missing_resource");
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

        if (playlistId <= 0 || trackId <= 0) {
            logger.warn("Отказ из-за некорректных входных данных: playlistId={}, trackId={}", playlistId, trackId);
            metricsManager.recordPlaybackError("invalid_input");
            return false;
        }

        Track targetTrack = findPlayableTrack(playlistId, trackId, true);
        if (targetTrack == null) {
            return false;
        }

        long duration = System.currentTimeMillis() - startTime;
        metricsManager.recordPlaybackSuccess(Math.max(duration, 5));
        logger.info("Успех: воспроизведение трека '{}' - '{}' (ID={}) из плейлиста ID={}",
                targetTrack.getArtist(), targetTrack.getTitle(), trackId, playlistId);
        return true;
    }

    public boolean playTrackWithMetadata(int playlistId, int trackId) {
        boolean played = playTrack(playlistId, trackId);
        if (!played) {
            return false;
        }

        Track track = findTrackInPlaylist(playlistId, trackId);
        try {
            String details = trackMetadataService.fetchTrackInfo(track);
            logger.info("Получены метаданные воспроизводимого трека: {}", details);
        } catch (TrackMetadataException e) {
            logger.error("Сбой дополнительной зависимости при получении информации о треке ID={} "
                            + "(воспроизведение сохранено): {}", trackId, e.getMessage());
            metricsManager.recordTrackInfoError();
        }
        return true;
    }

    public String getTrackInfo(int playlistId, int trackId) {
        logger.info("Начало операции получения информации о треке: playlistId={}, trackId={}", playlistId, trackId);

        if (playlistId <= 0 || trackId <= 0) {
            logger.warn("Отказ из-за некорректных входных данных: playlistId={}, trackId={}", playlistId, trackId);
            metricsManager.recordOperationError("invalid_input");
            throw new IllegalArgumentException(
                    "Идентификаторы плейлиста и трека должны быть положительными: playlistId="
                            + playlistId + ", trackId=" + trackId);
        }

        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            logger.warn("Отказ: плейлист ID={} не найден при запросе информации о треке", playlistId);
            metricsManager.recordOperationError("missing_resource");
            throw new IllegalArgumentException("Плейлист не найден: ID=" + playlistId);
        }

        Track targetTrack = findTrackInPlaylist(playlistId, trackId);
        if (targetTrack == null) {
            logger.warn("Отказ: трек ID={} не найден в плейлисте ID={}", trackId, playlistId);
            metricsManager.recordOperationError("missing_resource");
            throw new IllegalArgumentException(
                    "Трек ID=" + trackId + " не найден в плейлисте ID=" + playlistId);
        }

        try {
            String info = trackMetadataService.fetchTrackInfo(targetTrack);
            metricsManager.recordOperationSuccess();
            logger.info("Успех: информация о треке ID={} получена: {}", trackId, info);
            return info;
        } catch (TrackMetadataException e) {
            logger.error("Возникновение исключения при обращении к службе метаданных трека ID={}: {}",
                    trackId, e.getMessage());
            metricsManager.recordTrackInfoError();
            metricsManager.recordOperationError("dependency_failure");
            throw e;
        }
    }

    public boolean playTrackInDemoMode(int playlistId, int trackId) {
        logger.info("Запрос на демо-прослушивание трека ID={} из плейлиста ID={} [окружение={}]",
                trackId, playlistId, config.getEnvironment());
        long startTime = System.currentTimeMillis();

        if (playlistId <= 0 || trackId <= 0) {
            logger.warn("Отказ демо-прослушивания из-за некорректных входных данных: playlistId={}, trackId={}",
                    playlistId, trackId);
            metricsManager.recordPlaybackError("invalid_input");
            return false;
        }

        Track targetTrack = findPlayableTrack(playlistId, trackId, true);
        if (targetTrack == null) {
            return false;
        }

        int trackDuration = targetTrack.getDurationMinutes();
        if (trackDuration <= 0) {
            logger.warn("Отказ демо-прослушивания из-за некорректных входных данных: "
                            + "недопустимая длительность трека '{}' ({} мин)",
                    targetTrack.getTitle(), trackDuration);
            metricsManager.recordPlaybackError("invalid_input");
            return false;
        }

        Playlist playlist = repository.findById(playlistId);
        int userId = playlist.getOwner() != null ? playlist.getOwner().getId() : -1;
        int usedMinutes = demoListeningMinutesByUser.getOrDefault(userId, 0);
        int limitMinutes = config.getMaxDemoListeningMinutes();
        int projectedMinutes = usedMinutes + trackDuration;

        if (projectedMinutes > limitMinutes) {
            logger.warn("Отказ демо-прослушивания из-за нарушения бизнес-ограничения [окружение={}]: "
                            + "превышен лимит времени для пользователя ID={} "
                            + "(использовано {} мин + трек '{}' {} мин = {} мин > лимит {} мин)",
                    config.getEnvironment(), userId, usedMinutes, targetTrack.getTitle(),
                    trackDuration, projectedMinutes, limitMinutes);
            metricsManager.recordPlaybackError("limit_exceeded");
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
        logger.info("Начало операции изменения настроек учетной записи пользователя {}",
                user != null ? user.getName() : "null");

        if (user == null) {
            logger.error("Отказ из-за некорректных входных данных: пользователь равен null");
            metricsManager.recordOperationError("invalid_input");
            return false;
        }
        if (newQuality == null || newQuality.isBlank()) {
            logger.warn("Отказ из-за некорректных входных данных для пользователя '{}': "
                    + "качество звука не может быть пустым", user.getName());
            metricsManager.recordOperationError("invalid_input");
            return false;
        }
        if (!config.hasAccountAdminSecret()) {
            logger.warn("Отказано в изменении настроек учетной записи пользователя '{}': "
                    + "секрет административного доступа не задан в конфигурации/окружении", user.getName());
            metricsManager.recordOperationError("auth_failed");
            return false;
        }
        if (!config.verifyAccountAdminSecret(providedSecret)) {
            logger.warn("Отказано в изменении настроек учетной записи пользователя '{}': "
                    + "неверный секрет доступа", user.getName());
            metricsManager.recordOperationError("auth_failed");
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

    private Track findTrackInPlaylist(int playlistId, int trackId) {
        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            return null;
        }
        for (Track track : playlist.getTracks()) {
            if (track.getId() == trackId) {
                return track;
            }
        }
        return null;
    }

    private Track findPlayableTrack(int playlistId, int trackId, boolean recordMetricsOnFailure) {
        Playlist playlist = repository.findById(playlistId);
        if (playlist == null) {
            logger.warn("Ошибка воспроизведения: плейлист ID={} не найден", playlistId);
            if (recordMetricsOnFailure) {
                metricsManager.recordPlaybackError("missing_resource");
            }
            return null;
        }

        Track targetTrack = findTrackInPlaylist(playlistId, trackId);
        if (targetTrack == null) {
            logger.warn("Ошибка воспроизведения: трек ID={} отсутствует в плейлисте ID={}",
                    trackId, playlistId);
            if (recordMetricsOnFailure) {
                metricsManager.recordPlaybackError("missing_resource");
            }
            return null;
        }

        if (!targetTrack.isAvailable()) {
            logger.warn("Ошибка воспроизведения: трек '{}' (ID={}) недоступен (заблокирован или удален)",
                    targetTrack.getTitle(), trackId);
            if (recordMetricsOnFailure) {
                metricsManager.recordPlaybackError("unavailable");
            }
            return null;
        }

        return targetTrack;
    }
}
