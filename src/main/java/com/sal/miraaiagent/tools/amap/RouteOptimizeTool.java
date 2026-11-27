package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Finds a short in-city itinerary order using real AMap route durations. */
public class RouteOptimizeTool {
    private final AmapClient amapClient;

    public RouteOptimizeTool(AmapClient amapClient) { this.amapClient = amapClient; }

    @Tool(description = "优化同一天最多 8 个地点的游览顺序。必须根据高德路线耗时排序，不能估算交通时间。requestJson 包含 city、mode、可选 start 坐标和 points 数组。")
    public String optimize(@ToolParam(description = "包含 city、mode、可选 start{lng,lat} 和 points[{name,lng,lat,address}] 的 JSON") String requestJson) {
        try {
            return JSONUtil.toJsonStr(optimizeRoute(JSONUtil.parseObj(requestJson)));
        } catch (Exception e) {
            return JSONUtil.createObj().set("error", e.getMessage() == null ? "路线优化失败。" : e.getMessage()).toString();
        }
    }

    JSONObject optimizeRoute(JSONObject request) {
        String city = request.getStr("city");
        String mode = request.getStr("mode", "transit");
        if (city == null || city.isBlank()) throw new IllegalArgumentException("city is required");
        if (!List.of("driving", "transit", "walking", "bicycling").contains(mode.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("Unsupported mode: " + mode);
        JSONArray pointArray = request.getJSONArray("points");
        if (pointArray == null || pointArray.isEmpty() || pointArray.size() > 8)
            throw new IllegalArgumentException("points must contain between 1 and 8 locations");
        List<RoutePoint> input = new ArrayList<>();
        for (Object value : pointArray) {
            JSONObject point = (JSONObject) value;
            Double lng = point.getDouble("lng"), lat = point.getDouble("lat");
            if (lng == null || lat == null) throw new IllegalArgumentException("Every point needs lng and lat coordinates");
            input.add(new RoutePoint(point.getStr("name", "地点"), point.getStr("address"), lng, lat));
        }

        JSONObject startObject = request.getJSONObject("start");
        RoutePoint start;
        List<RoutePoint> stops;
        if (startObject != null && startObject.getDouble("lng") != null && startObject.getDouble("lat") != null) {
            start = new RoutePoint("出发点", startObject.getStr("address"), startObject.getDouble("lng"), startObject.getDouble("lat"));
            stops = input;
        } else {
            start = input.get(0);
            stops = new ArrayList<>(input.subList(1, input.size()));
        }

        List<RoutePoint> nodes = new ArrayList<>();
        nodes.add(start);
        nodes.addAll(stops);
        int[][] minutes = new int[nodes.size()][nodes.size()];
        int[][] distances = new int[nodes.size()][nodes.size()];
        for (int from = 0; from < nodes.size(); from++) {
            for (int to = 0; to < nodes.size(); to++) {
                if (from == to) continue;
                RouteMetrics metrics = route(nodes.get(from), nodes.get(to), mode, city, request.getStr("departTime"));
                minutes[from][to] = metrics.minutes();
                distances[from][to] = metrics.distanceM();
            }
        }

        List<Integer> order = new ArrayList<>();
        List<Integer> unvisited = new ArrayList<>();
        for (int i = 1; i < nodes.size(); i++) unvisited.add(i);
        int current = 0;
        while (!unvisited.isEmpty()) {
            final int from = current;
            int next = unvisited.stream().min((a, b) -> Integer.compare(minutes[from][a], minutes[from][b])).orElseThrow();
            order.add(next);
            unvisited.remove(Integer.valueOf(next));
            current = next;
        }
        improveTwoOpt(order, minutes);

        List<Object> orderedStops = new ArrayList<>();
        orderedStops.add(pointJson(start));
        for (int index : order) orderedStops.add(pointJson(nodes.get(index)));
        JSONArray legs = new JSONArray();
        int totalMinutes = 0;
        int totalDistance = 0;
        int previous = 0;
        for (int index : order) {
            JSONObject leg = JSONUtil.createObj().set("from", nodes.get(previous).name()).set("to", nodes.get(index).name())
                    .set("minutes", minutes[previous][index]).set("distanceM", distances[previous][index]);
            legs.add(leg);
            totalMinutes += minutes[previous][index];
            totalDistance += distances[previous][index];
            previous = index;
        }
        return JSONUtil.createObj().set("city", city).set("mode", mode).set("orderedStops", orderedStops)
                .set("legs", legs).set("totalTravelMinutes", totalMinutes).set("totalTravelDistanceM", totalDistance)
                .set("source", "AMap route planning");
    }

    private void improveTwoOpt(List<Integer> order, int[][] matrix) {
        if (order.size() < 2) return;
        boolean improved;
        do {
            improved = false;
            for (int i = 0; i < order.size() - 1; i++) {
                for (int j = i + 1; j < order.size(); j++) {
                    List<Integer> candidate = new ArrayList<>(order);
                    Collections.reverse(candidate.subList(i, j + 1));
                    if (totalMinutes(candidate, matrix) < totalMinutes(order, matrix)) {
                        order.clear();
                        order.addAll(candidate);
                        improved = true;
                    }
                }
            }
        } while (improved);
    }

    private int totalMinutes(List<Integer> order, int[][] matrix) {
        int total = 0, previous = 0;
        for (int next : order) { total += matrix[previous][next]; previous = next; }
        return total;
    }

    private RouteMetrics route(RoutePoint from, RoutePoint to, String mode, String city, String departTime) {
        String origin = coordinate(from.lng(), from.lat()), destination = coordinate(to.lng(), to.lat());
        if (origin.equals(destination)) return new RouteMetrics(0, 0);
        JSONObject response = amapClient.route(origin, destination, mode, city, departTime);
        JSONObject route = response.getJSONObject("route"), data = response.getJSONObject("data");
        JSONArray paths = route == null ? null : route.getJSONArray("paths");
        if (paths == null && route != null) paths = route.getJSONArray("transits");
        if (paths == null && data != null) paths = data.getJSONArray("paths");
        if (paths == null || paths.isEmpty()) throw new IllegalStateException("AMap did not return a route between " + from.name() + " and " + to.name());
        JSONObject path = paths.getJSONObject(0);
        int seconds = parseInt(path.getStr("duration"));
        int distance = parseInt(path.getStr("distance"));
        if (seconds < 0) throw new IllegalStateException("AMap route result is missing travel duration");
        return new RouteMetrics((int) Math.ceil(seconds / 60.0), Math.max(0, distance));
    }

    private JSONObject pointJson(RoutePoint point) {
        return JSONUtil.createObj().set("name", point.name()).set("address", point.address())
                .set("lng", point.lng()).set("lat", point.lat());
    }
    private String coordinate(double lng, double lat) { return String.format(Locale.ROOT, "%.6f,%.6f", lng, lat); }
    private int parseInt(String value) {
        try { return value == null ? -1 : (int) Double.parseDouble(value); }
        catch (NumberFormatException e) { return -1; }
    }
    private record RoutePoint(String name, String address, double lng, double lat) {}
    private record RouteMetrics(int minutes, int distanceM) {}
}
