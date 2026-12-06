package by.ipprpo.music.entity;

public class User {
    private int id;
    private String userName;
    private String preferredQuality;
    private boolean notificationsEnabled;

    public User(int id, String userName) {
        this.id = id;
        this.userName = userName;
        this.preferredQuality = "STANDARD";
        this.notificationsEnabled = true;
    }

    public int getId() {
        return id;
    }

    public String getUserName() {
        return userName;
    }

    public String getName() {
        return userName;
    }

    public String getPreferredQuality() {
        return preferredQuality;
    }

    public void setPreferredQuality(String preferredQuality) {
        this.preferredQuality = preferredQuality;
    }

    public boolean isNotificationsEnabled() {
        return notificationsEnabled;
    }

    public void setNotificationsEnabled(boolean notificationsEnabled) {
        this.notificationsEnabled = notificationsEnabled;
    }

    @Override
    public String toString() {
        return "User{id=" + id + ", userName='" + userName + "', preferredQuality='"
                + preferredQuality + "', notificationsEnabled=" + notificationsEnabled + "}";
    }
}
