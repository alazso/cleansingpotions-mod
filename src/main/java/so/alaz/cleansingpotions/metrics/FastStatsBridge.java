package so.alaz.cleansingpotions.metrics;

import dev.faststats.Attributes;
import dev.faststats.ErrorTracker;
import dev.faststats.FastStatsContext;
import dev.faststats.Metrics;
import dev.faststats.SimpleContext;
import dev.faststats.config.SimpleConfig;
import dev.faststats.data.Metric;
import dev.faststats.screen.registry.FastStatsRegistry;
import so.alaz.cleansingpotions.Constants;
import so.alaz.cleansingpotions.config.CleansingConfig;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class FastStatsBridge {

    static final String PROJECT_TOKEN = "321f21c8899fa729330e9508a4b7fe34";

    /** Two requests at the SDK's 3 second timeout. */
    private static final long FINAL_SEND_WAIT_MILLIS = 6_000L;

    private static volatile ErrorTracker errorTracker;
    private static volatile Submission submission;
    private static volatile SimpleContext context;

    private FastStatsBridge() {
    }

    // Each id must match a data source defined in the FastStats dashboard (docs/faststats-data-sources.md).
    public static Metrics registerMetrics(Metrics.Factory factory) {
        return factory
            .addMetric(Metric.number("potions_consumed", CleansingMetrics.POTIONS_CONSUMED::peek))
            .addMetric(Metric.number("potions_thrown", CleansingMetrics.POTIONS_THROWN::peek))
            .addMetric(Metric.number("cleanse_operations", CleansingMetrics.CLEANSE_OPERATIONS::peek))
            .addMetric(Metric.number("effects_removed", CleansingMetrics.EFFECTS_REMOVED::peek))
            .addMetric(Metric.number("lingering_clouds_spawned", CleansingMetrics.LINGERING_CLOUDS::peek))
            .addMetric(Metric.number("potions_brewed", CleansingMetrics.POTIONS_BREWED::peek))
            .addMetric(Metric.number("cooldown_blocks", CleansingMetrics.COOLDOWN_BLOCKS::peek))
            .addMetric(Metric.number("permission_denials", CleansingMetrics.PERMISSION_DENIALS::peek))
            .addMetric(Metric.number("commands_executed", CleansingMetrics.COMMANDS_EXECUTED::peek))
            .addMetric(Metric.number("config_reloads", CleansingMetrics.CONFIG_RELOADS::peek))
            .addMetric(Metric.numberMap("cleanses_by_mode", CleansingMetrics::cleansesByMode))
            .addMetric(Metric.numberMap("potions_used_by_variant", CleansingMetrics::potionsByVariant))
            .addMetric(Metric.numberMap("effects_removed_by_disposition", CleansingMetrics::removedByDisposition))
            .addMetric(Metric.numberMap("effects_removed_by_type", CleansingMetrics::removedByType))
            .addMetric(Metric.numberMap("brews_by_recipe", CleansingMetrics::brewsByRecipe))
            .addMetric(Metric.number("effects_removed_per_cleanse", CleansingMetrics::removedPerCleanse))
            .addMetric(Metric.number("entities_affected_per_throw", CleansingMetrics::entitiesPerThrow))
            .addMetric(Metric.number("cleanse_radius", () -> CleansingConfig.get().radius))
            .addMetric(Metric.bool("cooldown_enabled", () -> CleansingConfig.get().cooldownEnabled))
            .addMetric(Metric.number("cooldown_seconds", () -> CleansingConfig.get().cooldownSeconds))
            .addMetric(Metric.bool("only_thrower", () -> CleansingConfig.get().onlyThrower))
            .addMetric(Metric.bool("brewing_enabled", () -> CleansingConfig.get().brewingEnabled))
            .addMetric(Metric.bool("splash_enabled", () -> CleansingConfig.get().splashEnabled))
            .addMetric(Metric.bool("lingering_enabled", () -> CleansingConfig.get().lingeringEnabled))
            .addMetric(Metric.bool("permissions_enabled", () -> CleansingConfig.get().permissionsEnabled))
            .addMetric(Metric.bool("cleanse_feedback", () -> CleansingConfig.get().cleanseFeedback))
            .addMetric(Metric.bool("impact_particles", () -> CleansingConfig.get().impactParticles))
            .addMetric(Metric.bool("check_for_updates", () -> CleansingConfig.get().checkForUpdates))
            .addMetric(Metric.stringArray("force_remove_effects",
                () -> CleansingConfig.get().forceRemove.toArray(new String[0])))
            .addMetric(Metric.stringArray("force_keep_effects",
                () -> CleansingConfig.get().forceKeep.toArray(new String[0])))
            // A counter supplier records what it read, and a flush subtracts only that.
            .onFlush(CleansingMetrics::commitAll)
            .create();
    }

    /**
     * Creates the context from the loader's context builder. Called by the loader's holder class, inside
     * the entrypoint's guard. The platform builder decides when the context is ready and when submission
     * starts and stops.
     */
    static void start(Supplier<FastStatsContext.ConsentBuilder> platform) {
        ErrorTracker tracker = ErrorTracker.contextAware();
        Submission tasks;
        SimpleContext built;
        try {
            tasks = new Submission();
            // Every mod and Minecraft share one class loader, so the SDK's loader check alone also
            // captures another mod's thread death. The tracker holds what it captures until a send, so
            // a death while errors will not send would go out with the first batch after consent.
            tracker.addExclusionRule((thread, error) -> !errorsWillSend() || !ErrorReporter.hasOwnFrame(error));
            built = ((SimpleContext.ConsentBuilder) platform.get())
                .token(PROJECT_TOKEN)
                .requireConsent()
                .scheduler(tasks)
                .metrics(FastStatsBridge::registerMetrics)
                .errorTrackerService(tracker)
                .onReady(ignored -> tasks.ready())
                .onShutdown(ignored -> tasks.close())
                .build();
        } catch (Throwable failure) {
            // ErrorTracker.contextAware installed the JVM default uncaught exception handler.
            tracker.detachErrorContext();
            throw failure;
        }
        // The context is live once built, so it must be published for stop to end it.
        boolean firstRun;
        try {
            firstRun = built.getConfig() instanceof SimpleConfig config && config.firstRun();
        } catch (LinkageError methodGone) {
            firstRun = false;
        }
        tasks.firstRun(firstRun);
        errorTracker = tracker;
        submission = tasks;
        context = built;
        CleansingMetrics.backendActive(true);
        ErrorReporter.flushPending();
    }

    /**
     * Ends all FastStats traffic for this process without a final send. The context is created only at
     * game start, so turning metrics back on needs a game restart. Callers run after the context is
     * ready: a dedicated server makes it ready at SERVER_STARTED, before any command can run, and a
     * context that becomes ready after a stop would start submitting again. Thread-safe: the reload
     * command and the config screen run on different threads. Does not wait for a {@link #sendFinalBatch}
     * still running: a request it already has in flight finishes on its own thread, and it makes no
     * further request.
     */
    public static synchronized void stop() {
        SimpleContext current = context;
        if (current == null) {
            return;
        }
        context = null;
        CleansingMetrics.backendActive(false);
        // A consent answer starts submission on every registered context. Unregistering waits for an
        // answer being applied, so the stop that follows also cancels what that answer started.
        try {
            FastStatsRegistry.instance().unregister(current);
        } catch (LinkageError registryGone) {
            Constants.LOG.warn("FastStats may restart sending at a consent answer while stopping ({})",
                registryGone.toString());
        }
        // SimpleContext.shutdown sends one last batch while submission is active.
        try {
            current.stopSubmission();
        } catch (LinkageError methodGone) {
            // The method is internal to the SDK, and another mod can nest a newer FastStats without it.
            Constants.LOG.warn("FastStats may send one last batch while stopping ({})", methodGone.toString());
        }
        current.shutdown();
        errorTracker.detachErrorContext();
    }

    /**
     * Shuts the context down, which sends one last batch and ends its traffic, and holds the calling
     * thread for at most 6 seconds while that happens. The send runs on a daemon thread, so one still
     * running after the wait continues until it finishes or JVM exit abandons it. Holds no lock during
     * the send, so {@link #stop} does not wait for it. Does nothing after {@link #stop}, which has
     * already ended traffic without that batch, and repeating the call after a finished send sends
     * nothing.
     */
    public static void sendFinalBatch() {
        sendFinalBatch(FINAL_SEND_WAIT_MILLIS);
    }

    /**
     * {@link #sendFinalBatch()} with the wait in milliseconds. The wait must be above zero, because
     * {@link Thread#join(long)} waits without limit at zero. An interrupt ends the wait and stays set on
     * the calling thread.
     */
    static void sendFinalBatch(long waitMillis) {
        SimpleContext current = context;
        if (current == null) {
            return;
        }
        Thread send = new Thread(current::shutdown, "cleansingpotions-faststats-final-send");
        send.setDaemon(true);
        send.start();
        try {
            send.join(waitMillis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Whether a tracked error will reach FastStats. False when no context exists, on a client until the
     * SDK's consent screen is closed with metrics or errors ticked, on a dedicated server during the run in
     * which this context's config read created config/faststats/config.properties, after the shutdown send,
     * or when error tracking is off in that file or on the consent screen. A dedicated server's context
     * starts submitting once the server has started, and until then a tracked error waits for the first
     * batch. When another FastStats mod's config read created that file earlier in the same run, the SDK
     * starts submission only if this context becomes ready before that mod's. Otherwise this is true until
     * the server has started, and the shutdown discards what was tracked.
     * A context has an error service in all of those cases, so {@code errorTrackerService()} being present
     * says nothing.
     */
    public static boolean errorsWillSend() {
        SimpleContext current = context;
        return current != null && current.getConfig().errorTracking() && submission.activeOrPending();
    }

    /**
     * Reports an error this mod caught and recovered from. Requires "Error Tracking" enabled in the
     * FastStats project Features.
     *
     * <p>FastStats captures errors on its own only when one kills a thread, and the mod platforms
     * register nothing else, so anything handled in a catch block reaches the dashboard only through
     * here.
     *
     * <p>Must be called through {@link ErrorReporter#report}, which is safe when the nested FastStats
     * mod is absent.
     */
    public static void report(String source, Throwable error) {
        track(error, true, Attributes.empty().put("source", source));
    }

    public static void reportTestError(String source) {
        RuntimeException error = new RuntimeException(
            "CleansingPotions intentional test error (triggered by " + source + ")");
        track(error, false, Attributes.empty()
            .put("source", source)
            .put("intentional", true));
    }

    private static void track(Throwable error, boolean handled, Attributes attributes) {
        SimpleContext current = context;
        if (current == null || !errorsWillSend()) {
            return;
        }
        current.errorTrackerService().ifPresent(service -> service.globalErrorTracker()
            .trackError(error)
            .handled(handled)
            .attributes(attributes));
    }

    /**
     * Runs the context's submission tasks on one daemon thread. The SDK schedules its tasks when
     * submission starts and cancels them when it stops, so a scheduled task means submission is active.
     */
    private static final class Submission implements SimpleContext.Scheduler {

        private final Set<ScheduledFuture<?>> scheduled = ConcurrentHashMap.newKeySet();
        private volatile boolean awaitingReady = true;
        private volatile boolean firstRun;
        private ScheduledExecutorService executor;

        @Override
        public Runnable scheduleAtFixedRate(Runnable task, long initialDelay, long period, TimeUnit unit) {
            ScheduledFuture<?> future;
            synchronized (this) {
                if (executor == null) {
                    executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                        Thread thread = new Thread(runnable, "cleansingpotions-faststats-submitter");
                        thread.setDaemon(true);
                        return thread;
                    });
                }
                future = executor.scheduleAtFixedRate(task, initialDelay, period, unit);
                scheduled.add(future);
            }
            return () -> {
                scheduled.remove(future);
                future.cancel(true);
            };
        }

        /**
         * Whether submission is active, or will start when the context becomes ready. A client context is
         * ready as soon as it is built, and a dedicated server's context at SERVER_STARTED, when the SDK
         * starts submission unless it is the SDK's first run. Before then, a first run is known only from
         * this context's own config read.
         */
        boolean activeOrPending() {
            return !scheduled.isEmpty() || (awaitingReady && !firstRun);
        }

        /** A ready hook of the context, which runs after the platform's own ready hook. */
        void ready() {
            awaitingReady = false;
        }

        void firstRun(boolean firstRun) {
            this.firstRun = firstRun;
        }

        /** A shutdown hook of the context, which runs after the SDK has stopped submission. */
        synchronized void close() {
            awaitingReady = false;
            scheduled.clear();
            if (executor != null) {
                executor.shutdown();
                executor = null;
            }
        }
    }
}
