package com.sal.miraaiagent.agent.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Pattern;

/** Validates the model's plan and converts accepted aliases to the SSE plan format. */
final class TripPlanValidator {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern START_TIME = Pattern.compile("^([01]?\\d|2[0-3]):[0-5]\\d\\b");

    private TripPlanValidator() {
    }

    static ObjectNode findCompletePlan(String text) {
        if (text == null) return null;
        for (int start = text.indexOf('{'); start >= 0; start = text.indexOf('{', start + 1)) {
            try (var parser = MAPPER.createParser(text.substring(start))) {
                JsonNode parsed = MAPPER.readTree(parser);
                JsonNode plan = firstField(parsed, "tripPlan", "trip_plan");
                ObjectNode validated = validate(plan.isMissingNode() ? parsed : plan);
                if (validated != null) return validated;
            } catch (IOException ignored) {
                // The assistant text can contain prose before or after the plan.
            }
        }
        return null;
    }

    private static ObjectNode validate(JsonNode input) {
        if (!(input instanceof ObjectNode plan)) return null;
        JsonNode dayCount = plan.path("days");
        JsonNode days = firstField(plan, "planDays", "plan_days");
        JsonNode assumptions = plan.path("assumptions");
        JsonNode sources = plan.path("sources");
        if (!hasText(plan.path("title")) || !hasText(plan.path("city"))
                || !dayCount.isIntegralNumber() || !dayCount.canConvertToInt() || dayCount.intValue() < 1
                || !days.isArray() || days.size() != dayCount.intValue()
                || !plan.has("budgetEstimate") || !(assumptions.isArray() || assumptions.isObject())
                || !sources.isArray() || textList(sources).isEmpty()) return null;

        ArrayNode normalizedDays = MAPPER.createArrayNode();
        for (int index = 0; index < days.size(); index++) {
            ObjectNode day = normalizeDay(days.get(index), index + 1);
            if (day == null) return null;
            normalizedDays.add(day);
        }
        ObjectNode normalized = plan.deepCopy();
        normalized.set("planDays", normalizedDays);
        normalized.set("assumptions", textList(assumptions));
        normalized.set("sources", textList(sources));
        if (plan.path("budgetEstimate").isObject()) {
            normalized.set("budgetEstimate", plan.path("budgetEstimate").get("total"));
        }
        return normalized;
    }

    private static ObjectNode normalizeDay(JsonNode input, int expectedDay) {
        if (!(input instanceof ObjectNode day)) return null;
        JsonNode number = day.path("day");
        JsonNode items = firstField(day, "items", "planItems", "plan_items");
        if (!number.isIntegralNumber() || !number.canConvertToInt() || number.intValue() != expectedDay
                || !items.isArray() || items.isEmpty()) return null;

        ArrayNode normalizedItems = MAPPER.createArrayNode();
        boolean hasTimedStop = false;
        for (JsonNode value : items) {
            if (!(value instanceof ObjectNode item)) return null;
            JsonNode name = firstField(item, "name", "activity", "location");
            if (!hasText(name)) return null;
            String type = item.path("type").asText("").toLowerCase(Locale.ROOT);
            boolean transport = type.contains("transport") || type.contains("交通") || type.contains("换乘");
            var time = START_TIME.matcher(firstField(item, "startTime", "time").asText("").strip());
            boolean hasTime = time.find();
            if (!transport && !hasTime) return null;
            hasTimedStop |= !transport;
            ObjectNode normalized = item.deepCopy();
            normalized.set("name", name);
            if (hasTime) normalized.put("startTime", time.group());
            copyAlias(normalized, "address", "location");
            copyAlias(normalized, "tips", "notes", "details");
            copyAlias(normalized, "transitFromPrev", "transportation");
            copyCoordinates(normalized);
            normalizedItems.add(normalized);
        }
        if (!hasTimedStop) return null;

        ObjectNode normalized = day.deepCopy();
        normalized.set("items", normalizedItems);
        copyAlias(normalized, "weatherNote", "weather");
        return normalized;
    }

    private static void copyCoordinates(ObjectNode item) {
        if (!item.path("coordinates").isTextual()) return;
        String[] coordinates = item.path("coordinates").asText().split("[,，]", -1);
        if (coordinates.length != 2) return;
        try {
            double lng = Double.parseDouble(coordinates[0].strip());
            double lat = Double.parseDouble(coordinates[1].strip());
            if (!Double.isFinite(lng) || !Double.isFinite(lat)) return;
            if (!item.hasNonNull("lng")) item.put("lng", lng);
            if (!item.hasNonNull("lat")) item.put("lat", lat);
        } catch (NumberFormatException ignored) {
            // Coordinates are optional. The stop remains visible without a map marker.
        }
    }

    private static void copyAlias(ObjectNode object, String field, String... aliases) {
        if (object.hasNonNull(field)) return;
        JsonNode alias = firstField(object, aliases);
        if (!alias.isMissingNode()) object.set(field, alias);
    }

    private static ArrayNode textList(JsonNode input) {
        ArrayNode result = MAPPER.createArrayNode();
        input.forEach(value -> {
            if (hasText(value)) result.add(value);
        });
        return result;
    }

    private static JsonNode firstField(JsonNode node, String... names) {
        if (node != null) {
            for (String name : names) {
                if (node.hasNonNull(name)) return node.get(name);
            }
        }
        return MissingNode.getInstance();
    }

    private static boolean hasText(JsonNode value) {
        return value.isTextual() && !value.asText().isBlank();
    }
}
