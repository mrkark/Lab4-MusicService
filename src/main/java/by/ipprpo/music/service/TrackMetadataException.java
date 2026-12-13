package by.ipprpo.music.service;

public class TrackMetadataException extends RuntimeException {

    public TrackMetadataException(String message) {
        super(message);
    }

    public TrackMetadataException(String message, Throwable cause) {
        super(message, cause);
    }
}
