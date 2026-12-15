package by.ipprpo.music.service;

import by.ipprpo.music.entity.Track;

public class FailingTrackMetadataService implements TrackMetadataService {
    private final String failureMessage;

    public FailingTrackMetadataService() {
        this("Служба получения информации о треке временно недоступна (моделируемый сбой)");
    }

    public FailingTrackMetadataService(String failureMessage) {
        this.failureMessage = failureMessage;
    }

    @Override
    public String fetchTrackInfo(Track track) {
        throw new TrackMetadataException(failureMessage);
    }
}
