package com.sal.miraaiagent.tools.amap;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.io.UncheckedIOException;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import static com.sal.miraaiagent.tools.amap.MeetupTestFixture.*;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AmapClientOfflineTest {
    private static final String FAKE_BASE_URL = "https://amap.invalid";
    private static final String DESTINATION = "120.002000,30.000000";
    private static final String RATE_LIMIT = """
            {"status":"0","infocode":"10021","info":"CUQPS_HAS_EXCEEDED_THE_LIMIT"}
            """;
    private static final String QUOTA_EXHAUSTED = """
            {"status":"0","infocode":"10003","info":"DAILY_QUERY_OVER_LIMIT"}
            """;

    @Test
    void identicalRouteRequestsUseCachedResponse() {
        var transport = new FakeTransport(attempt -> route(attempt).toString());
        var client = client(60, transport);

        var first = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, DEPARTURE);
        var again = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, DEPARTURE);

        assertEquals(first, again);
        assertThat(transport.routeAttempts).hasSize(1);
    }

    @Test
    void departuresInSameTenMinuteBucketUseCachedResponse() {
        var transport = new FakeTransport(attempt -> route(attempt).toString());
        var client = client(60, transport);

        var first = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, DEPARTURE);
        var sameBucket = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, "2026-01-01T09:09:59");

        assertEquals(first, sameBucket);
        assertThat(transport.routeAttempts).hasSize(1);
    }

    @Test
    void departuresAcrossTenMinuteBoundaryRequestFreshRoute() {
        var transport = new FakeTransport(attempt -> route(attempt).toString());
        var client = client(60, transport);

        var first = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, "2026-01-01T09:09:59");
        var nextBucket = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, "2026-01-01T09:10:00");

        assertNotEquals(first, nextBucket);
        assertThat(transport.routeAttempts).hasSize(2);
    }

    @Test
    void expiredCacheEntryRequestsFreshRoute() throws InterruptedException {
        var transport = new FakeTransport(attempt -> route(attempt).toString());
        var client = client(1, transport);

        var first = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, DEPARTURE);
        MILLISECONDS.sleep(1100);
        var expired = client.route(ORIGIN, DESTINATION, "transit", CITY_CODE, DEPARTURE);

        assertNotEquals(first, expired);
        assertThat(transport.routeAttempts).hasSize(2);
    }

    @Test
    void rateLimitBacksOffAndRetriesSuccessfully() throws Exception {
        var transport = new FakeTransport(attempt -> attempt == 1 ? RATE_LIMIT : route(12).toString());
        var client = client(60, transport);

        search(client, request("fair", 15, 30, ALICE, BOB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates[0].maxMinutes").value(12));

        assertThat(transport.routeAttempts).hasSize(2);
        assertBackoff(transport.routeAttempts, 0, 1000);
    }

    @Test
    void sustainedRateLimitReturnsBadGatewayWithoutRecommendations() throws Exception {
        var transport = new FakeTransport(attempt -> RATE_LIMIT);
        var client = client(60, transport);

        expectBadGateway(search(client, request("fair", 15, 30, ALICE, BOB)), "请求频率超限（10021）");

        assertThat(transport.routeAttempts).hasSize(3);
        assertBackoff(transport.routeAttempts, 0, 1000);
        assertBackoff(transport.routeAttempts, 1, 2000);
    }

    @Test
    void quotaExhaustionReturnsBadGatewayWithoutRecommendations() throws Exception {
        var transport = new FakeTransport(attempt -> QUOTA_EXHAUSTED);
        var client = client(60, transport);

        expectBadGateway(search(client, request("fair", 15, 30, ALICE, BOB)), "额度已用尽（10003）");

        assertThat(transport.routeAttempts).hasSize(1);
    }

    @Test
    void repeatedTimeoutReturnsBadGatewayWithoutRecommendations() throws Exception {
        var transport = new FakeTransport(attempt -> {
            throw new UncheckedIOException(new SocketTimeoutException("simulated timeout"));
        });
        var client = client(60, transport);

        expectBadGateway(search(client, request("fair", 15, 30, ALICE, BOB)), "请求超时");

        assertThat(transport.routeAttempts).hasSize(2);
    }

    private static void assertBackoff(List<Long> requests, int first, long delayMs) {
        assertThat(requests.get(first + 1) - requests.get(first)).isGreaterThanOrEqualTo(MILLISECONDS.toNanos(delayMs));
    }

    private static void expectBadGateway(ResultActions response, String error) throws Exception {
        response.andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value(containsString(error)))
                .andExpect(jsonPath("$.candidates").doesNotHaveJsonPath());
    }

    private static AmapClient client(int ttl, FakeTransport transport) {
        return new AmapClient("test", FAKE_BASE_URL, 100, ttl, 8, 0, transport);
    }

    private static final class FakeTransport implements AmapClient.Transport {
        private final List<Long> routeAttempts = new CopyOnWriteArrayList<>();
        private final AtomicInteger attempts = new AtomicInteger();
        private final IntFunction<String> routeResponse;

        private FakeTransport(IntFunction<String> routeResponse) {
            this.routeResponse = routeResponse;
        }

        @Override
        public String get(String url, Map<String, Object> params, int timeoutMs) {
            return switch (url.substring(FAKE_BASE_URL.length())) {
                case "/v3/geocode/geo" -> geocode(ORIGIN, CITY, CITY_CODE).toString();
                case "/v3/place/around" -> pois(poi("park", DESTINATION, 4.5)).toString();
                case "/v3/direction/walking", "/v3/direction/transit/integrated" -> {
                    routeAttempts.add(System.nanoTime());
                    yield routeResponse.apply(attempts.incrementAndGet());
                }
                default -> throw new AssertionError("Unexpected AMap URL: " + url);
            };
        }
    }
}
