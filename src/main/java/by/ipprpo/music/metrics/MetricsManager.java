package by.ipprpo.music.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class MetricsManager {
    private static final MetricsManager INSTANCE = new MetricsManager();

    private final PrometheusMeterRegistry registry;
    private final Counter operationsTotal;
    private final Counter operationsSuccessTotal;
    private final Counter operationsErrorTotal;
    private final Counter applicationErrorsTotal;
    private final Counter reliabilitySuccessTotal;
    private final Counter reliabilityErrorTotal;
    private final Counter playbackSuccessTotal;
    private final Counter playbackErrorTotal;
    private final Counter trackInfoErrorTotal;
    private final Timer playbackTimer;
    private final Map<String, Counter> rejectionCounters = new ConcurrentHashMap<>();

    public MetricsManager() {
        this.registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

        this.operationsTotal = Counter.builder("application_operations_total")
                .description("Total number of operations executed by the application")
                .register(registry);

        this.operationsSuccessTotal = Counter.builder("application_operations_success_total")
                .description("Total number of successfully executed operations")
                .register(registry);

        this.operationsErrorTotal = Counter.builder("application_operations_error_total")
                .description("Total number of failed operations")
                .register(registry);

        this.applicationErrorsTotal = Counter.builder("application_errors_total")
                .description("Total number of detected application errors and exceptions")
                .register(registry);

        this.reliabilitySuccessTotal = Counter.builder("application_reliability_operations_total")
                .tag("result", "success")
                .description("Reliability tracking: successful operations")
                .register(registry);

        this.reliabilityErrorTotal = Counter.builder("application_reliability_operations_total")
                .tag("result", "error")
                .description("Reliability tracking: failed or rejected operations")
                .register(registry);

        this.playbackSuccessTotal = Counter.builder("music_service_playback_success_total")
                .description("Total number of successful track playbacks")
                .register(registry);

        this.playbackErrorTotal = Counter.builder("music_service_playback_error_total")
                .description("Total number of failed playback attempts (e.g. unavailable track)")
                .register(registry);

        this.trackInfoErrorTotal = Counter.builder("music_service_track_info_errors_total")
                .description("Total number of track metadata dependency failures (Variant 11)")
                .register(registry);

        this.playbackTimer = Timer.builder("music_service_playback_duration_seconds")
                .description("Duration of track playback operations in seconds")
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(registry);
    }

    public static MetricsManager getInstance() {
        return INSTANCE;
    }

    public void recordOperationSuccess() {
        operationsTotal.increment();
        operationsSuccessTotal.increment();
        reliabilitySuccessTotal.increment();
    }

    public void recordOperationError() {
        recordOperationError("general");
    }

    public void recordOperationError(String reason) {
        operationsTotal.increment();
        operationsErrorTotal.increment();
        applicationErrorsTotal.increment();
        reliabilityErrorTotal.increment();
        incrementRejectionCounter(reason);
    }

    public void recordPlaybackSuccess(long durationMillis) {
        operationsTotal.increment();
        operationsSuccessTotal.increment();
        reliabilitySuccessTotal.increment();
        playbackSuccessTotal.increment();
        playbackTimer.record(durationMillis, TimeUnit.MILLISECONDS);
    }

    public void recordPlaybackError() {
        recordPlaybackError("playback_failed");
    }

    public void recordPlaybackError(String reason) {
        operationsTotal.increment();
        operationsErrorTotal.increment();
        applicationErrorsTotal.increment();
        reliabilityErrorTotal.increment();
        playbackErrorTotal.increment();
        incrementRejectionCounter(reason);
    }

    public void recordTrackInfoError() {
        applicationErrorsTotal.increment();
        trackInfoErrorTotal.increment();
        incrementRejectionCounter("dependency_failure");
    }

    private void incrementRejectionCounter(String reason) {
        String normalizedReason = (reason == null || reason.isBlank()) ? "unknown" : reason.trim();
        Counter counter = rejectionCounters.computeIfAbsent(normalizedReason, key ->
                Counter.builder("music_service_rejections_total")
                        .tag("reason", key)
                        .description("Rejected operations grouped by failure reason")
                        .register(registry));
        counter.increment();
    }

    public String scrape() {
        return registry.scrape();
    }

    public PrometheusMeterRegistry getRegistry() {
        return registry;
    }

    public double getOperationsTotal() {
        return operationsTotal.count();
    }

    public double getOperationsSuccessTotal() {
        return operationsSuccessTotal.count();
    }

    public double getOperationsErrorTotal() {
        return operationsErrorTotal.count();
    }

    public double getApplicationErrorsTotal() {
        return applicationErrorsTotal.count();
    }

    public double getReliabilitySuccessTotal() {
        return reliabilitySuccessTotal.count();
    }

    public double getReliabilityErrorTotal() {
        return reliabilityErrorTotal.count();
    }

    public double getPlaybackSuccessTotal() {
        return playbackSuccessTotal.count();
    }

    public double getPlaybackErrorTotal() {
        return playbackErrorTotal.count();
    }

    public double getTrackInfoErrorTotal() {
        return trackInfoErrorTotal.count();
    }

    public double getRejectionsByReason(String reason) {
        Counter counter = rejectionCounters.get(reason);
        return counter != null ? counter.count() : 0.0;
    }
}
