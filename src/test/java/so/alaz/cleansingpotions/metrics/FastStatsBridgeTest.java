package so.alaz.cleansingpotions.metrics;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import dev.faststats.Config;
import dev.faststats.SimpleContext;
import dev.faststats.config.SimpleConfig;
import dev.faststats.internal.PlatformLoggerFactory;
import dev.faststats.screen.registry.FastStatsRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the bridge on real SDK contexts that send to a local HTTP sink. The sink's address replaces both
 * FastStats servers before any context exists, because the SDK reads them when it creates a service.
 */
class FastStatsBridgeTest {

    private static final String NEOFORGE_HOLDER = "so/alaz/cleansingpotions/metrics/NeoForgeFastStats.class";
    private static final String OWN_CLASS = "so.alaz.cleansingpotions.metrics.ErrorReporter";
    // The SDK's loader check loads each frame's class, so this one must exist on the test classpath.
    private static final String OTHER_CLASS = "org.assertj.core.api.Assertions";
    private static final String FINAL_SEND_THREAD = "cleansingpotions-faststats-final-send";
    private static final String SUBMITTER_THREAD = "cleansingpotions-faststats-submitter";
    private static final String METRICS_PATH = "/v1/collect";
    private static final long SHORT_WAIT_MILLIS = 100;
    private static final long RETURN_LIMIT_MILLIS = 5_000;
    // Below the SDK's 3 second request timeout, so a stop that waited for a stalled send fails.
    private static final long STOP_LIMIT_MILLIS = 1_000;
    private static final long STALL_MILLIS = 15_000;

    private static final Config ALL_ON = new TestConfig(true);
    private static final Config ERRORS_OFF = new TestConfig(false);

    /** A client whose consent screen was answered: the platform starts submission while building. */
    private static final Consumer<SimpleContext> CONSENTED_CLIENT = context -> {
        context.ready();
        context.startSubmission();
    };
    /** A client with the consent screen unanswered: ready, with submission off. */
    private static final Consumer<SimpleContext> CLIENT_AWAITING_CONSENT = SimpleContext::ready;
    /** A dedicated server before SERVER_STARTED: not ready yet. */
    private static final Consumer<SimpleContext> SERVER_NOT_STARTED = context -> {
    };

    private static final BlockingQueue<Request> REQUESTS = new LinkedBlockingQueue<>();
    private static volatile CountDownLatch stall;
    private static volatile int responseStatus = 200;
    private static HttpServer sink;
    private static ExecutorService sinkThreads;

    private record Request(String path, String body) {
    }

    private record TestConfig(boolean errorTracking) implements Config {

        @Override
        public UUID serverId() {
            return new UUID(0, 0);
        }

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public boolean submitMetrics() {
            return true;
        }

        @Override
        public boolean additionalMetrics() {
            return true;
        }

        @Override
        public boolean debug() {
            return false;
        }
    }

    @BeforeAll
    static void startSink() throws IOException {
        sinkThreads = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "faststats-test-sink");
            thread.setDaemon(true);
            return thread;
        });
        sink = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        sink.setExecutor(sinkThreads);
        sink.createContext("/", exchange -> {
            try (InputStream body = new GZIPInputStream(exchange.getRequestBody())) {
                REQUESTS.add(new Request(exchange.getRequestURI().getPath(),
                    new String(body.readAllBytes(), StandardCharsets.UTF_8)));
            }
            CountDownLatch hold = stall;
            if (hold != null) {
                try {
                    hold.await(STALL_MILLIS, TimeUnit.MILLISECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        sink.start();
        String url = "http://127.0.0.1:" + sink.getAddress().getPort();
        System.setProperty("faststats.metrics-server", url);
        System.setProperty("faststats.error-tracker-server", url);
    }

    @AfterAll
    static void stopSink() {
        sink.stop(0);
        sinkThreads.shutdownNow();
        System.clearProperty("faststats.metrics-server");
        System.clearProperty("faststats.error-tracker-server");
    }

    @BeforeEach
    void clearRequests() {
        REQUESTS.clear();
    }

    @AfterEach
    void stopBridge() throws InterruptedException {
        FastStatsBridge.stop();
        stall = null;
        responseStatus = 200;
        for (Thread thread : threadsNamed(FINAL_SEND_THREAD)) {
            thread.join(STALL_MILLIS);
        }
    }

    /** Starts the bridge on a test platform builder, and runs the platform's part of the build. */
    private static SimpleContext start(Config config, Consumer<SimpleContext> platform) {
        assertThat(System.getProperty("faststats.metrics-server")).startsWith("http://127.0.0.1:");
        assertThat(System.getProperty("faststats.error-tracker-server")).startsWith("http://127.0.0.1:");
        AtomicReference<SimpleContext> built = new AtomicReference<>();
        FastStatsBridge.start(() -> new SimpleContext.ConsentBuilder("test")
            .loggerFactory(new PlatformLoggerFactory((level, throwable, message) -> {
            }))
            .config(config)
            .projectName("test")
            .onBuild((context, builder) -> {
                built.set(context);
                platform.accept(context);
            }));
        return built.get();
    }

    private static List<Throwable> captureContextErrors(SimpleContext context) {
        List<Throwable> captured = new ArrayList<>();
        context.errorTrackerService().orElseThrow().globalErrorTracker()
            .setContextErrorHandler((loader, error) -> captured.add(error));
        return captured;
    }

    /** Hands the throwable to the JVM default handler, which is how a dying thread reaches the SDK. */
    private static void threadDeath(String frameClass) {
        RuntimeException error = new RuntimeException("thread death");
        error.setStackTrace(new StackTraceElement[]{new StackTraceElement(frameClass, "run", "Source.java", 1)});
        Thread.getDefaultUncaughtExceptionHandler().uncaughtException(Thread.currentThread(), error);
    }

    private static List<Thread> threadsNamed(String name) {
        return Thread.getAllStackTraces().keySet().stream()
            .filter(thread -> thread.getName().equals(name))
            .toList();
    }

    private static Request takeRequest() throws InterruptedException {
        Request request = REQUESTS.poll(RETURN_LIMIT_MILLIS, TimeUnit.MILLISECONDS);
        assertThat(request).as("a request reached the sink").isNotNull();
        return request;
    }

    /**
     * Takes requests until one has the path. A report another test class queued while metrics were on
     * goes out first, because the SDK sends errors before metrics.
     */
    private static Request takeRequestTo(String path) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RETURN_LIMIT_MILLIS);
        while (true) {
            long left = deadline - System.nanoTime();
            Request request = left > 0 ? REQUESTS.poll(left, TimeUnit.NANOSECONDS) : null;
            assertThat(request).as("a request to " + path + " reached the sink").isNotNull();
            if (request.path().equals(path)) {
                return request;
            }
        }
    }

    private static List<JsonObject> errorsIn(Request request) {
        List<JsonObject> errors = new ArrayList<>();
        JsonParser.parseString(request.body()).getAsJsonObject().getAsJsonArray("errors")
            .forEach(error -> errors.add(error.getAsJsonObject()));
        return errors;
    }

    private static SimpleConfig simpleConfig(boolean firstRun, boolean client) {
        return new SimpleConfig(Path.of("config.properties"), new UUID(0, 0),
            true, true, false, true, true, firstRun, client, true);
    }

    private static void drainConsumedCounter() {
        CleansingMetrics.POTIONS_CONSUMED.peek();
        CleansingMetrics.commitAll();
    }

    @Test
    void automaticCaptureKeepsAThreadDeathWithAFrameInThisMod() {
        List<Throwable> captured = captureContextErrors(start(ALL_ON, CONSENTED_CLIENT));

        threadDeath(OWN_CLASS);

        assertThat(captured).hasSize(1);
    }

    @Test
    void automaticCaptureDropsAThreadDeathWithNoFrameInThisMod() {
        List<Throwable> captured = captureContextErrors(start(ALL_ON, CONSENTED_CLIENT));

        threadDeath(OTHER_CLASS);

        assertThat(captured).isEmpty();
    }

    @Test
    void automaticCaptureDropsAThreadDeathBeforeConsent() {
        List<Throwable> captured = captureContextErrors(start(ALL_ON, CLIENT_AWAITING_CONSENT));

        threadDeath(OWN_CLASS);

        assertThat(captured).isEmpty();
    }

    @Test
    void errorsWillSendOnceConsentStartsSubmission() {
        SimpleContext context = start(ALL_ON, CLIENT_AWAITING_CONSENT);
        assertThat(FastStatsBridge.errorsWillSend()).isFalse();

        context.startSubmission();

        assertThat(FastStatsBridge.errorsWillSend()).isTrue();
    }

    @Test
    void errorsWillNotSendOnceConsentStopsSubmission() {
        SimpleContext context = start(ALL_ON, CONSENTED_CLIENT);

        context.stopSubmission();

        assertThat(FastStatsBridge.errorsWillSend()).isFalse();
    }

    @Test
    void errorsWillSendOnAServerThatHasNotStarted() {
        start(ALL_ON, SERVER_NOT_STARTED);

        assertThat(FastStatsBridge.errorsWillSend()).isTrue();
    }

    @Test
    void errorsWillNotSendOnAServerDuringTheFirstRun() {
        start(simpleConfig(true, false), SERVER_NOT_STARTED);

        assertThat(FastStatsBridge.errorsWillSend()).isFalse();
    }

    @Test
    void errorsWillNotSendOnceAServerStartsWithoutSubmission() {
        SimpleContext context = start(ALL_ON, SERVER_NOT_STARTED);

        context.ready();

        assertThat(FastStatsBridge.errorsWillSend()).isFalse();
    }

    @Test
    void errorsWillNotSendWithErrorTrackingOff() {
        start(ERRORS_OFF, CONSENTED_CLIENT);

        assertThat(FastStatsBridge.errorsWillSend()).isFalse();
    }

    @Test
    void errorsWillNotSendAfterStop() {
        start(ALL_ON, CONSENTED_CLIENT);

        FastStatsBridge.stop();

        assertThat(FastStatsBridge.errorsWillSend()).isFalse();
    }

    @Test
    void bridgeRequiresConsent() {
        AtomicBoolean required = new AtomicBoolean();
        FastStatsBridge.start(() -> new SimpleContext.ConsentBuilder("test")
            .loggerFactory(new PlatformLoggerFactory((level, throwable, message) -> {
            }))
            .config(ALL_ON)
            .projectName("test")
            .onBuild((context, builder) ->
                required.set(((SimpleContext.ConsentBuilder) builder).isConsentRequired())));

        assertThat(required).isTrue();
    }

    @Test
    void finalBatchSendsTheCountsAndCommitsThemOnceAccepted() throws InterruptedException {
        drainConsumedCounter();
        start(ALL_ON, CONSENTED_CLIENT);
        CleansingMetrics.potionConsumed();
        CleansingMetrics.potionConsumed();

        FastStatsBridge.sendFinalBatch();

        Request request = takeRequestTo(METRICS_PATH);
        JsonObject data = JsonParser.parseString(request.body()).getAsJsonObject().getAsJsonObject("data");
        assertThat(data.get("potions_consumed").getAsLong()).isEqualTo(2);
        assertThat(data.has("check_for_updates")).isTrue();
        assertThat(CleansingMetrics.POTIONS_CONSUMED.peek()).isZero();
    }

    @Test
    void finalBatchKeepsTheCountsWhenTheSendIsRefused() throws InterruptedException {
        drainConsumedCounter();
        responseStatus = 500;
        start(ALL_ON, CONSENTED_CLIENT);
        CleansingMetrics.potionConsumed();
        CleansingMetrics.potionConsumed();

        try {
            FastStatsBridge.sendFinalBatch();

            takeRequestTo(METRICS_PATH);
            assertThat(CleansingMetrics.POTIONS_CONSUMED.peek()).isEqualTo(2);
        } finally {
            drainConsumedCounter();
        }
    }

    @Test
    void reportedErrorGoesOutWithTheFinalBatch() throws InterruptedException {
        start(ALL_ON, CONSENTED_CLIENT);

        FastStatsBridge.reportTestError("command:testerror");
        FastStatsBridge.sendFinalBatch();

        Request request = takeRequest();
        assertThat(request.path()).isNotEqualTo(METRICS_PATH);
        assertThat(errorsIn(request))
            .filteredOn(error -> error.get("message").getAsString().contains("intentional test error"))
            .singleElement()
            .satisfies(error -> {
                assertThat(error.get("handled").getAsBoolean()).isFalse();
                JsonObject attributes = error.getAsJsonObject("context");
                assertThat(attributes.get("source").getAsString()).isEqualTo("command:testerror");
                assertThat(attributes.get("intentional").getAsBoolean()).isTrue();
            });
    }

    @Test
    void errorReportedBeforeConsentIsNotSentAfterIt() throws InterruptedException {
        SimpleContext context = start(ALL_ON, CLIENT_AWAITING_CONSENT);

        FastStatsBridge.reportTestError("command:testerror");
        context.startSubmission();
        FastStatsBridge.sendFinalBatch();

        assertThat(takeRequest().path()).isEqualTo(METRICS_PATH);
        assertThat(REQUESTS.poll(SHORT_WAIT_MILLIS, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void errorsWillNotSendAfterTheFinalBatchOnAServerThatHasNotStarted() {
        start(ALL_ON, SERVER_NOT_STARTED);
        assertThat(FastStatsBridge.errorsWillSend()).isTrue();

        FastStatsBridge.sendFinalBatch();

        assertThat(FastStatsBridge.errorsWillSend()).isFalse();
    }

    @Test
    void stopRestoresTheDefaultUncaughtExceptionHandler() {
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        start(ALL_ON, CONSENTED_CLIENT);
        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isNotSameAs(before);

        FastStatsBridge.stop();

        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isSameAs(before);
    }

    @Test
    void failedStartRestoresTheDefaultUncaughtExceptionHandler() {
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();

        assertThatThrownBy(() -> FastStatsBridge.start(() -> {
            throw new IllegalStateException("platform failed");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isSameAs(before);
        assertThat(FastStatsBridge.errorsWillSend()).isFalse();
    }

    @Test
    void stopTakesTheContextOutOfTheConsentRegistry() {
        SimpleContext context = start(simpleConfig(false, true), built -> {
            built.ready();
            FastStatsRegistry.instance().register(built, true);
        });
        assertThat(FastStatsRegistry.instance().contexts()).contains(context);

        FastStatsBridge.stop();

        assertThat(FastStatsRegistry.instance().contexts()).doesNotContain(context);
    }

    @Test
    void stopSendsNoFinalBatch() {
        start(ALL_ON, CONSENTED_CLIENT);

        FastStatsBridge.stop();
        FastStatsBridge.sendFinalBatch();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void repeatedFinalBatchSendsOnce() throws InterruptedException {
        start(ALL_ON, CONSENTED_CLIENT);

        FastStatsBridge.sendFinalBatch();
        takeRequestTo(METRICS_PATH);
        REQUESTS.clear();

        FastStatsBridge.sendFinalBatch();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void finalBatchWithoutAContextDoesNothing() {
        FastStatsBridge.sendFinalBatch();

        assertThat(REQUESTS).isEmpty();
    }

    @Test
    void shutdownEndsTheSubmitterThread() throws InterruptedException {
        start(ALL_ON, CONSENTED_CLIENT);
        List<Thread> submitters = threadsNamed(SUBMITTER_THREAD);
        assertThat(submitters).isNotEmpty();

        FastStatsBridge.stop();

        for (Thread submitter : submitters) {
            submitter.join(RETURN_LIMIT_MILLIS);
            assertThat(submitter.isAlive()).isFalse();
        }
    }

    @Test
    void finalBatchHoldsTheCallerOnlyForTheWaitWhileTheSendStalls() throws InterruptedException {
        start(ALL_ON, CONSENTED_CLIENT);
        CountDownLatch release = new CountDownLatch(1);
        stall = release;
        try {
            long start = System.nanoTime();
            FastStatsBridge.sendFinalBatch(SHORT_WAIT_MILLIS);
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

            assertThat(elapsedMillis).isGreaterThanOrEqualTo(SHORT_WAIT_MILLIS);
            assertThat(elapsedMillis).isLessThan(RETURN_LIMIT_MILLIS);
            takeRequest();
            assertThat(threadsNamed(FINAL_SEND_THREAD)).singleElement().satisfies(sender -> {
                assertThat(sender.isDaemon()).isTrue();
                assertThat(sender.isAlive()).isTrue();
            });
        } finally {
            release.countDown();
        }
    }

    @Test
    void stopDoesNotWaitForAStalledFinalBatch() throws InterruptedException {
        start(ALL_ON, CONSENTED_CLIENT);
        CountDownLatch release = new CountDownLatch(1);
        stall = release;
        // The wait outlasts the stall, so a class lock held across it fails the assertion.
        Thread caller = new Thread(() -> FastStatsBridge.sendFinalBatch(STALL_MILLIS));
        caller.setDaemon(true);
        try {
            caller.start();
            takeRequest();

            long start = System.nanoTime();
            FastStatsBridge.stop();
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

            assertThat(elapsedMillis).isLessThan(STOP_LIMIT_MILLIS);
        } finally {
            release.countDown();
            caller.join(STALL_MILLIS);
        }
    }

    @Test
    void neoForgeHolderListensForGameShutdown() throws IOException {
        try (InputStream in = FastStatsBridgeTest.class.getClassLoader().getResourceAsStream(NEOFORGE_HOLDER)) {
            assumeTrue(in != null, "the NeoForge holder exists only on NeoForge nodes");
            // Class names sit in the constant pool as plain ASCII.
            assertThat(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1))
                .contains("net/neoforged/neoforge/event/GameShuttingDownEvent");
        }
    }
}
