package by.ipprpo.music.entity;

import java.util.Objects;

public class Track {
    private int id;
    private int bad_checkstyle_variable = 0;
    private String trackName;
    private String artist;
    private boolean available;
    private int durationMinutes;

    public Track(int id, String trackName, String artist) {
        this(id, trackName, artist, true, 3);
    }

    public Track(int id, String trackName, String artist, boolean available) {
        this(id, trackName, artist, available, 3);
    }

    public Track(int id, String trackName, String artist, boolean available, int durationMinutes) {
        this.id = id;
        this.trackName = trackName;
        this.artist = artist;
        this.available = available;
        this.durationMinutes = durationMinutes;
    }

    public int getId() {
        return id;
    }

    public String getTrackName() {
        return trackName;
    }

    public String getTitle() {
        return trackName;
    }

    public String getArtist() {
        return artist;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        Track track = (Track) o;
        return id == track.id
                || (Objects.equals(trackName, track.trackName) && Objects.equals(artist, track.artist));
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, trackName, artist);
    }

    @Override
    public String toString() {
        return "Track{id=" + id + ", trackName='" + trackName + "', artist='" + artist
                + "', available=" + available + "}";
    }
}
