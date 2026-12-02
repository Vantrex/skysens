package de.vantrex.skysens.client.bi;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * What the BI uploader is doing, for the "Upload Status" line in the BI options. Written by the BI threads, read by
 * the config screen every frame, so every field is volatile and the text is built on demand.
 */
public final class BiStatus {

    /** Connection state, from the player's point of view. */
    public enum State {
        /** BI is off: nothing is queued or sent. */
        OFF("Off"),
        /** BI is on but nothing was tried yet. */
        STARTING("Starting"),
        /** The backend URL can't be used. */
        INVALID_URL("Backend URL is not a valid http(s) URL"),
        /** Login running. */
        LOGGING_IN("Logging in"),
        /** Login failed for a reason that a retry won't fix soon (e.g. not a premium session). */
        LOGIN_FAILED("Login failed"),
        /** The backend (or Mojang) didn't answer or answered with a server error; retried with backoff. */
        UNREACHABLE("Backend unreachable"),
        /** Logged in, sending a batch. */
        UPLOADING("Uploading"),
        /** Logged in, every closed segment is sent (the open one is sent when it closes). */
        UP_TO_DATE("Logged in, up to date");

        private final String label;

        State(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);

    private volatile State state = State.OFF;
    private volatile String playerName;
    private volatile long lastUploadAt;
    private volatile String lastError;
    private volatile long nextRetryAt;
    private volatile long queueBytes;
    private volatile int queueSegments;

    void state(State state) {
        this.state = state;
    }

    public State state() {
        return state;
    }

    void loggedInAs(String playerName) {
        this.playerName = playerName;
    }

    void uploaded(long at) {
        this.lastUploadAt = at;
    }

    void error(String error) {
        this.lastError = error;
    }

    void nextRetryAt(long at) {
        this.nextRetryAt = at;
    }

    void queue(long bytes, int segments) {
        this.queueBytes = bytes;
        this.queueSegments = segments;
    }

    /** Bytes waiting in this account's upload queue. */
    public long queueBytes() {
        return queueBytes;
    }

    /** Files in this account's upload queue. */
    public int queueSegments() {
        return queueSegments;
    }

    /** When the last batch was uploaded (epoch millis), 0 = never. */
    public long lastUploadAt() {
        return lastUploadAt;
    }

    /** When the next login/upload is tried after a failure (epoch millis), 0 = no retry pending. */
    public long nextRetryAt() {
        return nextRetryAt;
    }

    /** The last error text, or null. */
    public String lastError() {
        return lastError;
    }

    /** {@code 12.3 KB}. */
    public static String bytes(long bytes) {
        return formatBytes(bytes);
    }

    /** One status sentence for the options screen. */
    public String describe() {
        final StringBuilder text = new StringBuilder("Status: ").append(state.label());
        final State current = state;
        if (current == State.UPLOADING || current == State.UP_TO_DATE) {
            final String name = playerName;
            if (name != null) {
                text.append(" as ").append(name);
            }
        }
        final long retry = nextRetryAt;
        if ((current == State.UNREACHABLE || current == State.LOGIN_FAILED) && retry > 0) {
            final long seconds = Math.max(0, (retry - System.currentTimeMillis() + 999) / 1000);
            text.append(", retry in ").append(formatDuration(seconds));
        }
        text.append(". Queue: ").append(formatBytes(queueBytes)).append(" in ").append(queueSegments)
                .append(queueSegments == 1 ? " file" : " files");
        final long uploaded = lastUploadAt;
        text.append(". Last upload: ").append(uploaded == 0 ? "never" : formatTime(uploaded));
        final String error = lastError;
        if (error != null && current != State.OFF) {
            text.append(". Last error: ").append(error);
        }
        return text.append('.').toString();
    }

    private static String formatTime(long epochMillis) {
        return LocalTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault()).format(TIME);
    }

    private static String formatDuration(long seconds) {
        return seconds < 60 ? seconds + " s" : (seconds / 60) + " min " + (seconds % 60) + " s";
    }

    static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
