package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.sal.miraaiagent.model.MeetupCandidate;
import com.sal.miraaiagent.model.MeetupRequest;
import com.sal.miraaiagent.model.MeetupResult;
import com.sal.miraaiagent.model.Participant;
import com.sal.miraaiagent.model.PersonTravel;
import com.sal.miraaiagent.model.PoiInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletionException;

/** Deterministic meeting-place recommendation; route times always come from AMap. */
@Component
public class MeetingPointTool {
    private static final double EARTH_RADIUS_METERS = 6_371_000;
    private final AmapClient amapClient;
    private final int defaultRadius;
    private final int maxRadius;
    private final int roughFilterSize;
    private final double fairMaxTimeWeight;
    private final double fairDifferenceWeight;
    private final double fairRatingWeight;
    private final double shortestMaxTimeWeight;
    private final double shortestDifferenceWeight;
    private final double shortestRatingWeight;
    private final double balancedMaxTimeWeight;
    private final double balancedDifferenceWeight;
    private final double balancedRatingWeight;

    public MeetingPointTool(AmapClient amapClient,
                            @Value("${trip.meetup.radius-m:3000}") int defaultRadius,
                            @Value("${trip.meetup.max-radius-m:5000}") int maxRadius,
                            @Value("${trip.meetup.rough-filter-size:8}") int roughFilterSize,
                            @Value("${trip.meetup.weights.fair.max-time:0.3}") double fairMaxTimeWeight,
                            @Value("${trip.meetup.weights.fair.difference:0.5}") double fairDifferenceWeight,
                            @Value("${trip.meetup.weights.fair.rating:0.2}") double fairRatingWeight,
                            @Value("${trip.meetup.weights.shortest.max-time:0.6}") double shortestMaxTimeWeight,
                            @Value("${trip.meetup.weights.shortest.difference:0.2}") double shortestDifferenceWeight,
                            @Value("${trip.meetup.weights.shortest.rating:0.2}") double shortestRatingWeight,
                            @Value("${trip.meetup.weights.balanced.max-time:0.4}") double balancedMaxTimeWeight,
                            @Value("${trip.meetup.weights.balanced.difference:0.3}") double balancedDifferenceWeight,
                            @Value("${trip.meetup.weights.balanced.rating:0.3}") double balancedRatingWeight) {
        this.amapClient = amapClient;
        this.defaultRadius = Math.max(1, defaultRadius);
        this.maxRadius = Math.max(this.defaultRadius, maxRadius);
        this.roughFilterSize = Math.max(1, roughFilterSize);
        this.fairMaxTimeWeight = fairMaxTimeWeight;
        this.fairDifferenceWeight = fairDifferenceWeight;
        this.fairRatingWeight = fairRatingWeight;
        this.shortestMaxTimeWeight = shortestMaxTimeWeight;
        this.shortestDifferenceWeight = shortestDifferenceWeight;
        this.shortestRatingWeight = shortestRatingWeight;
        this.balancedMaxTimeWeight = balancedMaxTimeWeight;
        this.balancedDifferenceWeight = balancedDifferenceWeight;
        this.balancedRatingWeight = balancedRatingWeight;
    }

    @Tool(description = "为同一城市的 2–6 位参与者寻找会合地点。必须用该工具得到路线耗时，不得估算或编造。")
    public String recommendMeetup(@ToolParam(description = "城市、参与者地址/坐标、交通方式和地点类别") MeetupRequest request) {
        try {
            return JSONUtil.toJsonStr(recommend(request));
        } catch (Exception e) {
            return JSONUtil.createObj().set("error", safeMessage(e)).toString();
        }
    }

    public MeetupResult recommend(MeetupRequest request) {
        validate(request);
        List<ResolvedParticipant> participants = resolveParticipants(request);
        ensureOneCity(request.city(), participants);
        String cityCode = participants.stream().map(ResolvedParticipant::cityCode)
                .filter(Objects::nonNull).findFirst().orElse(request.city());

        Coordinate center = geometricCenter(participants);
        MeetupCandidate centerBest = null;
        Coordinate bestCenter = center;
        for (int i = 0; i <= 3; i++) {
            List<PersonTravel> travels = routeAll(participants, center, cityCode, request.departTime());
            MeetupCandidate centerScore = summarizeCenter(travels);
            if (centerBest == null || compareFairness(centerScore, centerBest) < 0) {
                centerBest = centerScore;
                bestCenter = center;
            }
            if (i == 3) break;
            PersonTravel slowest = travels.stream().max(Comparator.comparingInt(PersonTravel::minutes)).orElseThrow();
            ResolvedParticipant slowestParticipant = participants.stream()
                    .filter(p -> p.participant().name().equals(slowest.name())).findFirst().orElseThrow();
            center = moveToward(center, slowestParticipant.coordinate(), 0.2);
        }
        center = bestCenter;

        List<PoiInfo> pois = searchPois(center, request.categories(), defaultRadius);
        if (pois.isEmpty() && maxRadius > defaultRadius) pois = searchPois(center, request.categories(), maxRadius);
        if (request.avgCostMax() != null && request.avgCostMax() >= 0 && isFoodSearch(request.categories())) {
            pois = pois.stream().filter(p -> p.avgCost() == null || p.avgCost() <= request.avgCostMax()).toList();
        }
        if (pois.isEmpty()) return new MeetupResult(List.of(), true, "高德地图未找到符合类别的附近地点，请调整类别或搜索半径。");

        int maxDiff = request.maxDiffMinutes() == null ? 15 : Math.max(1, request.maxDiffMinutes());
        int maxMinutes = request.maxMinutes() == null ? 60 : Math.max(1, request.maxMinutes());
        List<PoiInfo> shortlisted = roughShortlist(pois, participants, maxDiff);
        List<MeetupCandidate> exact = exactRoutes(shortlisted, participants, cityCode, request.departTime(), request.strategy());
        Comparator<MeetupCandidate> order = Comparator.comparingDouble(MeetupCandidate::score);
        List<MeetupCandidate> strict = exact.stream()
                .filter(c -> c.diffMinutes() <= maxDiff && c.maxMinutes() <= maxMinutes)
                .filter(c -> c.poi().rating() == null || c.poi().rating() >= 4.0)
                .sorted(order).toList();
        int topN = request.topN() == null ? 5 : Math.max(3, Math.min(5, request.topN()));
        if (!strict.isEmpty()) return new MeetupResult(strict.stream().limit(topN).toList(), false, "路线耗时来自高德路径规划结果；营业时间请以现场或商家信息为准。");

        List<MeetupCandidate> relaxed = exact.stream()
                .filter(c -> c.diffMinutes() <= maxDiff * 2 && c.maxMinutes() <= maxMinutes)
                .filter(c -> c.poi().rating() == null || c.poi().rating() >= 4.0)
                .sorted(order).toList();
        if (!relaxed.isEmpty()) return new MeetupResult(relaxed.stream().limit(topN).toList(), true,
                "未找到完全满足时间差条件的地点，以下结果已放宽时间差上限。");

        List<MeetupCandidate> closest = exact.stream().sorted(order).limit(Math.min(3, topN)).toList();
        return new MeetupResult(closest, true, "未找到满足全部条件的地点，以下为按路线数据计算的最接近结果；请核对最长耗时和营业信息。");
    }

    private List<ResolvedParticipant> resolveParticipants(MeetupRequest request) {
        List<ResolvedParticipant> resolved = new ArrayList<>();
        for (Participant participant : request.participants()) {
            if (participant.lng() != null && participant.lat() != null) {
                resolved.add(new ResolvedParticipant(participant, new Coordinate(participant.lng(), participant.lat()), null, request.city()));
                continue;
            }
            JSONObject response = amapClient.geocode(participant.address(), request.city());
            JSONObject geocode = firstObject(response.getJSONArray("geocodes"));
            if (geocode == null) throw new IllegalArgumentException("无法解析参与者“" + participant.name() + "”的地址，请修正后重试。");
            Coordinate coordinate = parseCoordinate(geocode.getStr("location"));
            if (coordinate == null) throw new IllegalArgumentException("高德无法解析参与者“" + participant.name() + "”的地址坐标，请修正后重试。");
            String cityCode = geocode.getStr("citycode");
            String cityName = firstNonBlank(geocode.getStr("city"), geocode.getStr("province"));
            resolved.add(new ResolvedParticipant(participant, coordinate, cityCode, cityName));
        }
        return resolved;
    }

    private void ensureOneCity(String requestedCity, List<ResolvedParticipant> participants) {
        String firstCode = participants.stream().map(ResolvedParticipant::cityCode).filter(Objects::nonNull).findFirst().orElse(null);
        String firstName = participants.stream().map(ResolvedParticipant::cityName).filter(Objects::nonNull).findFirst().orElse(null);
        boolean mismatch = participants.stream().anyMatch(p ->
                firstCode != null && p.cityCode() != null && !firstCode.equals(p.cityCode())
                        || firstName != null && p.cityName() != null && !sameCity(firstName, p.cityName()));
        if (mismatch) throw new IllegalArgumentException("出发点不在同一城市，暂不支持跨城会合。");
        if (firstName != null && !sameCity(requestedCity, firstName)) {
            throw new IllegalArgumentException("参与者地址与所选城市不一致，请检查城市和地址。");
        }
    }

    private List<PoiInfo> searchPois(Coordinate center, List<String> categories, int radius) {
        String keywords = String.join("|", categories);
        JSONObject response = amapClient.searchPoi(center.toString(), radius, keywords, null, 20);
        JSONArray array = response.getJSONArray("pois");
        if (array == null) return List.of();
        return array.stream().filter(JSONObject.class::isInstance).map(JSONObject.class::cast)
                .map(this::toPoi).filter(Objects::nonNull).distinct().toList();
    }

    private List<PoiInfo> roughShortlist(List<PoiInfo> pois, List<ResolvedParticipant> participants, int maxDiff) {
        return pois.stream().filter(poi -> {
                    List<Integer> rough = participants.stream().map(p -> roughMinutes(p.coordinate(), poi, p.participant().mode())).toList();
                    int min = rough.stream().min(Integer::compareTo).orElse(0);
                    int max = rough.stream().max(Integer::compareTo).orElse(0);
                    return max - min <= Math.max(30, maxDiff * 3);
                })
                .sorted(Comparator.comparingDouble(poi -> roughScore(poi, participants)))
                .limit(roughFilterSize).toList();
    }

    private List<MeetupCandidate> exactRoutes(List<PoiInfo> pois, List<ResolvedParticipant> participants,
                                               String city, String departTime, String strategy) {
        return pois.parallelStream().map(poi -> {
            List<PersonTravel> travels = participants.stream().map(p -> route(p, poi, city, departTime)).toList();
            int max = travels.stream().mapToInt(PersonTravel::minutes).max().orElse(0);
            int min = travels.stream().mapToInt(PersonTravel::minutes).min().orElse(0);
            int diff = max - min;
            return new MeetupCandidate(poi, travels, max, min, diff, score(max, diff, poi.rating(), strategy));
        }).toList();
    }

    private List<PersonTravel> routeAll(List<ResolvedParticipant> participants, Coordinate destination, String city, String departTime) {
        return participants.parallelStream().map(p -> {
            String origin = p.coordinate().toString();
            if (origin.equals(destination.toString())) return new PersonTravel(p.participant().name(), 0, 0, p.participant().mode(), "起点与候选中心相同");
            return parseTravel(p.participant().name(), p.participant().mode(),
                    amapClient.route(origin, destination.toString(), p.participant().mode(), city, departTime));
        }).toList();
    }

    private PersonTravel route(ResolvedParticipant participant, PoiInfo poi, String city, String departTime) {
        String origin = participant.coordinate().toString();
        String destination = coordinate(poi.lng(), poi.lat());
        if (origin.equals(destination)) return new PersonTravel(participant.participant().name(), 0, 0, participant.participant().mode(), "起点与地点相同");
        JSONObject result = amapClient.route(origin, destination, participant.participant().mode(), city, departTime);
        return parseTravel(participant.participant().name(), participant.participant().mode(), result);
    }

    private PersonTravel parseTravel(String name, String mode, JSONObject response) {
        JSONObject route = response.getJSONObject("route");
        JSONObject data = response.getJSONObject("data");
        JSONArray paths = route == null ? null : route.getJSONArray("paths");
        if (paths == null && route != null) paths = route.getJSONArray("transits");
        if (paths == null && data != null) paths = data.getJSONArray("paths");
        JSONObject path = firstObject(paths);
        if (path == null) throw new IllegalStateException("高德路线接口没有返回可用路线。");
        int seconds = parseInt(path.getStr("duration"), -1);
        int distance = parseInt(path.getStr("distance"), 0);
        if (seconds < 0) throw new IllegalStateException("高德路线结果缺少耗时，无法生成推荐。");
        String summary = routeSummary(path);
        return new PersonTravel(name, (int) Math.ceil(seconds / 60.0), distance, mode, summary);
    }

    private MeetupCandidate summarizeCenter(List<PersonTravel> travels) {
        int max = travels.stream().mapToInt(PersonTravel::minutes).max().orElse(0);
        int min = travels.stream().mapToInt(PersonTravel::minutes).min().orElse(0);
        return new MeetupCandidate(null, travels, max, min, max - min, max * 1000.0 + (max - min));
    }

    private int compareFairness(MeetupCandidate a, MeetupCandidate b) {
        int difference = Integer.compare(a.diffMinutes(), b.diffMinutes());
        return difference != 0 ? difference : Integer.compare(a.maxMinutes(), b.maxMinutes());
    }

    private Coordinate geometricCenter(List<ResolvedParticipant> participants) {
        double lng = participants.stream().mapToDouble(p -> p.coordinate().lng()).average().orElseThrow();
        double lat = participants.stream().mapToDouble(p -> p.coordinate().lat()).average().orElseThrow();
        return new Coordinate(lng, lat);
    }

    private Coordinate moveToward(Coordinate from, Coordinate to, double fraction) {
        return new Coordinate(from.lng() + (to.lng() - from.lng()) * fraction,
                from.lat() + (to.lat() - from.lat()) * fraction);
    }

    private double score(int maxMinutes, int diffMinutes, Double rating, String strategy) {
        double w1 = balancedMaxTimeWeight, w2 = balancedDifferenceWeight, w3 = balancedRatingWeight;
        if ("fair".equalsIgnoreCase(strategy)) { w1 = fairMaxTimeWeight; w2 = fairDifferenceWeight; w3 = fairRatingWeight; }
        if ("shortest".equalsIgnoreCase(strategy)) { w1 = shortestMaxTimeWeight; w2 = shortestDifferenceWeight; w3 = shortestRatingWeight; }
        double ratingPenalty = rating == null ? 0.2 : (5 - Math.min(5, Math.max(0, rating))) / 5;
        return w1 * (maxMinutes / 30.0) + w2 * (diffMinutes / 15.0) + w3 * ratingPenalty;
    }

    private double roughScore(PoiInfo poi, List<ResolvedParticipant> participants) {
        List<Integer> rough = participants.stream().map(p -> roughMinutes(p.coordinate(), poi, p.participant().mode())).toList();
        int max = rough.stream().mapToInt(Integer::intValue).max().orElse(0);
        int min = rough.stream().mapToInt(Integer::intValue).min().orElse(0);
        return score(max, max - min, poi.rating(), "fair");
    }

    private int roughMinutes(Coordinate origin, PoiInfo poi, String mode) {
        double metersPerMinute = switch (mode.toLowerCase(Locale.ROOT)) {
            case "driving" -> 500;
            case "transit" -> 250;
            case "bicycling" -> 220;
            default -> 80;
        };
        return (int) Math.ceil(distanceMeters(origin.lng(), origin.lat(), poi.lng(), poi.lat()) / metersPerMinute);
    }

    private PoiInfo toPoi(JSONObject poi) {
        Coordinate coordinate = parseCoordinate(poi.getStr("location"));
        if (coordinate == null) return null;
        JSONObject biz = poi.getJSONObject("biz_ext");
        String ratingText = biz == null ? null : firstNonBlank(biz.getStr("rating"), poi.getStr("biz_ext.rating"));
        String costText = biz == null ? null : firstNonBlank(biz.getStr("cost"), poi.getStr("biz_ext.cost"));
        Double rating = parseDouble(ratingText);
        Integer cost = parseNullableInt(costText);
        return new PoiInfo(poi.getStr("id"), poi.getStr("name"), poi.getStr("address"), coordinate.lng(), coordinate.lat(),
                poi.getStr("type"), rating, cost, biz == null ? null : biz.getStr("open_time"));
    }

    private String routeSummary(JSONObject path) {
        JSONArray steps = path.getJSONArray("steps");
        if (steps == null || steps.isEmpty()) steps = path.getJSONArray("segments");
        if (steps == null) return "高德路线规划";
        List<String> lines = steps.stream().filter(JSONObject.class::isInstance).map(JSONObject.class::cast)
                .map(step -> firstNonBlank(step.getStr("instruction"), step.getStr("assistant_action"), step.getStr("road")))
                .filter(Objects::nonNull).limit(4).toList();
        return lines.isEmpty() ? "高德路线规划" : String.join("；", lines);
    }

    private void validate(MeetupRequest request) {
        if (request == null || request.city() == null || request.city().isBlank()) throw new IllegalArgumentException("城市不能为空。");
        if (request.participants() == null || request.participants().size() < 2 || request.participants().size() > 6)
            throw new IllegalArgumentException("参与人数须为 2–6 人。");
        if (request.categories() == null || request.categories().isEmpty()) throw new IllegalArgumentException("至少选择一种地点类别。");
        if (request.strategy() != null && !List.of("fair", "shortest", "balanced").contains(request.strategy().toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("排序策略须为 fair、shortest 或 balanced。");
        for (Participant p : request.participants()) {
            if (p == null || p.name() == null || p.name().isBlank()) throw new IllegalArgumentException("每位参与者都需要昵称。");
            boolean hasCoordinates = p.lng() != null && p.lat() != null;
            if (!hasCoordinates && (p.address() == null || p.address().isBlank())) throw new IllegalArgumentException("参与者“" + p.name() + "”缺少地址或坐标。");
            if (p.mode() == null || !List.of("driving", "transit", "walking", "bicycling").contains(p.mode().toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("参与者“" + p.name() + "”的交通方式无效。");
        }
    }

    private static Coordinate parseCoordinate(String value) {
        if (value == null || value.isBlank()) return null;
        String[] parts = value.split(",");
        if (parts.length != 2) return null;
        try { return new Coordinate(Double.parseDouble(parts[0]), Double.parseDouble(parts[1])); }
        catch (NumberFormatException ignored) { return null; }
    }

    private static JSONObject firstObject(JSONArray array) {
        return array == null || array.isEmpty() ? null : array.getJSONObject(0);
    }

    private static String coordinate(double lng, double lat) { return String.format(Locale.ROOT, "%.6f,%.6f", lng, lat); }
    private static String firstNonBlank(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return null;
    }
    private static int parseInt(String value, int fallback) {
        try { return value == null || value.isBlank() ? fallback : (int) Double.parseDouble(value); }
        catch (NumberFormatException ignored) { return fallback; }
    }
    private static Integer parseNullableInt(String value) { int parsed = parseInt(value, -1); return parsed < 0 ? null : parsed; }
    private static Double parseDouble(String value) {
        try { return value == null || value.isBlank() ? null : Double.parseDouble(value); }
        catch (NumberFormatException ignored) { return null; }
    }
    private static boolean sameCity(String a, String b) { return normalizeCity(a).equals(normalizeCity(b)); }
    private static String normalizeCity(String city) { return city == null ? "" : city.replace("市", "").trim().toLowerCase(Locale.ROOT); }
    private static boolean isFoodSearch(List<String> categories) {
        return categories.stream().anyMatch(c -> c != null && (c.contains("美食") || c.contains("餐") || c.contains("餐饮")));
    }
    private static String safeMessage(Exception e) { return e instanceof CompletionException && e.getCause() != null ? e.getCause().getMessage() : e.getMessage(); }
    private static double distanceMeters(double lng1, double lat1, double lng2, double lat2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1), dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return EARTH_RADIUS_METERS * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private record Coordinate(double lng, double lat) {
        @Override public String toString() { return coordinate(lng, lat); }
    }
    private record ResolvedParticipant(Participant participant, Coordinate coordinate, String cityCode, String cityName) {}
}
