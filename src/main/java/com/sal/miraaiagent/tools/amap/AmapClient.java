package com.sal.miraaiagent.tools.amap;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.SocketTimeoutException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Shared HTTP client for AMap Web Service requests. */
public class AmapClient {
    private static final Logger log = LoggerFactory.getLogger(AmapClient.class);
    private static final int DEFAULT_MIN_REQUEST_INTERVAL_MS = 1_000;
    private static final int MAX_ATTEMPTS = 3;
    private static final long INITIAL_BACKOFF_MS = 1_000;
    private static final Set<String> RATE_LIMIT_CODES = Set.of("10014", "10019", "10020", "10021",
            "QPS_HAS_EXCEEDED_THE_LIMIT", "CQPS_HAS_EXCEEDED_THE_LIMIT",
            "CKQPS_HAS_EXCEEDED_THE_LIMIT", "CUQPS_HAS_EXCEEDED_THE_LIMIT");
    private static final Set<String> QUOTA_CODES = Set.of("10003", "10044", "40000",
            "DAILY_QUERY_OVER_LIMIT", "USER_DAILY_QUERY_OVER_LIMIT", "QUOTA_PLAN_RUN_OUT");

    private final String apiKey;
    private final String baseUrl;
    private final int timeoutMs;
    private final int cacheTtlSeconds;
    private final Transport transport;
    private final Semaphore requestSlots;
    private final long minRequestIntervalNanos;
    private final Object requestPacing = new Object();
    private long nextRequestNanos = System.nanoTime();
    private final Map<String, CacheEntry> routeCache = new ConcurrentHashMap<>();

    private record CacheEntry(JSONObject response, Instant expiresAt) {}

    @FunctionalInterface
    interface Transport {
        String get(String url, Map<String, Object> params, int timeoutMs);
    }

    public AmapClient(String apiKey, String baseUrl, int timeoutMs) {
        this(apiKey, baseUrl, timeoutMs, 10, 8);
    }

    public AmapClient(String apiKey, String baseUrl, int timeoutMs, int cacheTtlSeconds, int maxConcurrentRequests) {
        this(apiKey, baseUrl, timeoutMs, cacheTtlSeconds, maxConcurrentRequests, DEFAULT_MIN_REQUEST_INTERVAL_MS);
    }

    public AmapClient(String apiKey, String baseUrl, int timeoutMs, int cacheTtlSeconds,
                      int maxConcurrentRequests, int minRequestIntervalMs) {
        this(apiKey, baseUrl, timeoutMs, cacheTtlSeconds, maxConcurrentRequests, minRequestIntervalMs, HttpUtil::get);
    }

    AmapClient(String apiKey, String baseUrl, int timeoutMs, int cacheTtlSeconds,
               int maxConcurrentRequests, int minRequestIntervalMs, Transport transport) {
        if (minRequestIntervalMs < 0) {
            throw new IllegalArgumentException("trip.amap.min-request-interval-ms must be non-negative");
        }
        this.apiKey = apiKey;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.timeoutMs = timeoutMs;
        this.cacheTtlSeconds = Math.max(1, cacheTtlSeconds);
        this.transport = transport;
        this.requestSlots = new Semaphore(Math.max(1, maxConcurrentRequests));
        this.minRequestIntervalNanos = TimeUnit.MILLISECONDS.toNanos(minRequestIntervalMs);
    }

    public JSONObject geocode(String address, String city) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("address", address);
        putIfPresent(params, "city", city);
        return get("/v3/geocode/geo", params);
    }

    public JSONObject weather(String adcode, boolean forecast) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("city", adcode);
        params.put("extensions", forecast ? "all" : "base");
        return get("/v3/weather/weatherInfo", params);
    }

    public JSONObject route(String origin, String destination, String mode, String city) {
        return route(origin, destination, mode, city, null);
    }

    public JSONObject route(String origin, String destination, String mode, String city, String departTime) {
        String roundedDeparture = roundDeparture(departTime);
        String cacheKey = String.join("|", origin, destination, mode == null ? "" : mode.toLowerCase(),
                city == null ? "" : city, roundedDeparture);
        CacheEntry cached = routeCache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) return cached.response();
        String path = switch (mode == null ? "" : mode.toLowerCase()) {
            case "driving" -> "/v3/direction/driving";
            case "transit" -> "/v3/direction/transit/integrated";
            case "walking" -> "/v3/direction/walking";
            case "bicycling" -> "/v4/direction/bicycling";
            default -> throw new IllegalArgumentException("Unsupported travel mode: " + mode);
        };
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("origin", origin);
        params.put("destination", destination);
        if ("transit".equalsIgnoreCase(mode)) {
            if (city == null || city.isBlank()) {
                throw new IllegalArgumentException("city is required for transit route planning");
            }
            params.put("city", city);
            if (departTime != null && !departTime.isBlank() && !"now".equalsIgnoreCase(departTime)) {
                try {
                    LocalDateTime departure = LocalDateTime.parse(departTime);
                    params.put("date", departure.format(DateTimeFormatter.ofPattern("yyyy-M-d")));
                    params.put("time", departure.format(DateTimeFormatter.ofPattern("HH:mm")));
                } catch (RuntimeException ignored) {
                    // An unparseable departure time is not sent to the API; the result uses current transit data.
                }
            }
        }
        JSONObject response = get(path, params);
        if (routeCache.size() > 5000) {
            Instant now = Instant.now();
            routeCache.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
        }
        routeCache.put(cacheKey, new CacheEntry(response, Instant.now().plusSeconds(cacheTtlSeconds)));
        return response;
    }

    public JSONObject searchPoi(String location, int radius, String keywords, String types, int pageSize) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("location", location);
        params.put("radius", Math.max(0, Math.min(radius, 50000)));
        params.put("offset", Math.max(1, Math.min(pageSize, 25)));
        params.put("page", 1);
        params.put("extensions", "all");
        putIfPresent(params, "keywords", keywords);
        putIfPresent(params, "types", types);
        return get("/v3/place/around", params);
    }

    private JSONObject get(String path, Map<String, Object> params) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("AMAP_WEB_KEY is not configured");
        }
        params.put("key", apiKey);
        params.put("output", "JSON");
        boolean transportRetried = false;
        int rateLimitCount = 0;
        for (int attempt = 1; ; attempt++) {
            JSONObject response;
            try {
                if (!requestSlots.tryAcquire(timeoutMs, TimeUnit.MILLISECONDS)) {
                    throw new IllegalStateException("高德地图请求排队超时，请稍后重试。");
                }
                try {
                    awaitRequestSlot();
                    try {
                        log.debug("AMap HTTP attempt: {}", path);
                        response = JSONUtil.parseObj(transport.get(baseUrl + path, params, timeoutMs));
                    } catch (RuntimeException e) {
                        if (transportRetried || attempt == MAX_ATTEMPTS) {
                            throw requestFailure(e);
                        }
                        transportRetried = true;
                        continue;
                    }
                } finally {
                    requestSlots.release();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("高德地图请求已中断。", e);
            }

            String infoCode = response.getStr("infocode", "");
            String info = response.getStr("info", response.getStr("errmsg", "unknown error"));
            String errorCode = infoCode.isEmpty() ? info : infoCode;
            if (RATE_LIMIT_CODES.contains(infoCode) || RATE_LIMIT_CODES.contains(info)) {
                long backoffMs = INITIAL_BACKOFF_MS << Math.min(rateLimitCount++, MAX_ATTEMPTS - 2);
                deferRequests(backoffMs);
                if (attempt == MAX_ATTEMPTS) {
                    throw new IllegalStateException("高德地图接口请求频率超限（" + errorCode + "），重试后仍未恢复，请稍后再试。");
                }
                log.warn("AMap rate limit {}; attempt {}/{}; next send deferred by at least {} ms",
                        errorCode, attempt, MAX_ATTEMPTS, backoffMs);
                continue;
            }
            if (QUOTA_CODES.contains(infoCode) || QUOTA_CODES.contains(info)) {
                throw new IllegalStateException("高德地图接口调用额度已用尽（" + errorCode + "），请检查高德配额。");
            }
            if ("1".equals(response.getStr("status")) || "0".equals(response.getStr("errcode"))) {
                return response;
            }
            throw new IllegalStateException("高德地图接口返回错误（" + errorCode + "）：" + info);
        }
    }

    private void awaitRequestSlot() throws InterruptedException {
        synchronized (requestPacing) {
            long remaining;
            while ((remaining = nextRequestNanos - System.nanoTime()) > 0) {
                TimeUnit.NANOSECONDS.timedWait(requestPacing, remaining);
            }
            nextRequestNanos = System.nanoTime() + minRequestIntervalNanos;
        }
    }

    private void deferRequests(long backoffMs) {
        synchronized (requestPacing) {
            long eligible = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(backoffMs);
            if (eligible - nextRequestNanos > 0) {
                nextRequestNanos = eligible;
                requestPacing.notifyAll();
            }
        }
    }

    private static IllegalStateException requestFailure(RuntimeException error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException) {
                return new IllegalStateException("高德地图接口请求超时，请稍后重试。", error);
            }
        }
        return new IllegalStateException("高德地图接口请求失败，请稍后重试。", error);
    }

    private static void putIfPresent(Map<String, Object> params, String key, String value) {
        if (value != null && !value.isBlank()) params.put(key, value);
    }

    private static String roundDeparture(String departTime) {
        if (departTime == null || departTime.isBlank() || "now".equalsIgnoreCase(departTime)) {
            LocalDateTime now = LocalDateTime.now();
            int minute = (now.getMinute() / 10) * 10;
            return now.withMinute(minute).withSecond(0).withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
        try {
            LocalDateTime time = LocalDateTime.parse(departTime);
            int minute = (time.getMinute() / 10) * 10;
            return time.withMinute(minute).withSecond(0).withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (RuntimeException ignored) {
            return departTime;
        }
    }
}
