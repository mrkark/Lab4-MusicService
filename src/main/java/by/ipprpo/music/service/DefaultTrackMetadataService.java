package by.ipprpo.music.service;

import by.ipprpo.music.entity.Track;

public class DefaultTrackMetadataService implements TrackMetadataService {

    @Override
    public String fetchTrackInfo(Track track) {
        if (track == null) {
            throw new IllegalArgumentException("Трек не может быть null при получении метаданных");
        }
        return String.format(
                "TrackInfo{id=%d, artist='%s', title='%s', durationMinutes=%d, available=%s}",
                track.getId(),
                track.getArtist(),
                track.getTitle(),
                track.getDurationMinutes(),
                track.isAvailable());
    }
}
