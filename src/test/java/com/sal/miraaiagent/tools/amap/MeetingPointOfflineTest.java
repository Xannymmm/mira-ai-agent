package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.sal.miraaiagent.model.MeetupCandidate;
import com.sal.miraaiagent.model.Participant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;
import java.util.function.BiFunction;

import static com.sal.miraaiagent.tools.amap.MeetupTestFixture.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MeetingPointOfflineTest {
    private static final String OTHER_ORIGIN = "120.001000,30.000000";
    private static final Participant FIRST = new Participant("小林", null, 120.0, 30.0, "walking");
    private static final Participant SECOND = new Participant("小陈", null, 120.001, 30.0, "walking");
    private static final String FAIR_POI = "120.002000,30.000000";
    private static final String SHORT_POI = "120.003000,30.000000";
    private static final String RATED_POI = "120.004000,30.000000";
    private final FakeAmapClient amap = new FakeAmapClient();

    @ParameterizedTest
    @CsvSource({
            "fair, fair,rated,short, 0.24",
            "shortest, short,rated,fair, 0.30666666666666667",
            "balanced, rated,short,fair, 0.27333333333333333"
    })
    void ranksCandidatesByStrategy(String strategy, String first, String second, String third, double score) {
        threeCandidates();

        var result = meetup(amap).recommend(request(strategy, 15, 30, FIRST, SECOND));

        assertThat(result.relaxed()).isFalse();
        assertThat(result.candidates()).extracting(candidate -> candidate.poi().id())
                .containsExactly(first, second, third);
        assertThat(result.candidates().getFirst().score())
                .isCloseTo(score, offset(1e-9));
    }

    @ParameterizedTest
    @CsvSource({"fair, 0.84, 0.04", "shortest, 0.84, 0.04", "balanced, 0.76, 0.06"})
    void includesZeroTravelAndExactConstraintBoundaries(String strategy, double atLimit, double missingRating) {
        mockRoutes(Map.of(FAIR_POI, new TravelTimes(30, 15), ORIGIN, new TravelTimes(0, 0)));
        amap.points = pois(poi("at-limit", FAIR_POI, 4.0), poi("zero", ORIGIN, 5.0),
                poi("unrated", ORIGIN, null));

        var result = meetup(amap).recommend(request(strategy, 15, 30, FIRST, SECOND));

        assertThat(result.relaxed()).isFalse();
        assertThat(result.candidates()).extracting(candidate -> candidate.poi().id())
                .containsExactly("zero", "unrated", "at-limit");
        MeetupCandidate zero = result.candidates().get(0);
        assertThat(zero.maxMinutes()).isZero();
        assertThat(zero.diffMinutes()).isZero();
        assertThat(zero.score()).isZero();
        assertThat(result.candidates().get(1).score())
                .isCloseTo(missingRating, offset(1e-9));
        MeetupCandidate limit = result.candidates().get(2);
        assertThat(limit.maxMinutes()).isEqualTo(30);
        assertThat(limit.diffMinutes()).isEqualTo(15);
        assertThat(limit.score()).isCloseTo(atLimit, offset(1e-9));
    }

    @Test
    void a3SameAddressHasZeroTravelTimeDifference() throws Exception {
        amap.geocodes = Map.of(ALICE.address(), geocode(ORIGIN, CITY, CITY_CODE));
        amap.points = pois(poi("park", FAIR_POI, 4.5));
        amap.routeTimes = (origin, destination) -> 12;
        var sameAddress = new Participant(BOB.name(), ALICE.address(), null, null, "walking");

        search(amap, request("fair", 15, 30, ALICE, sameAddress))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relaxed").value(false))
                .andExpect(jsonPath("$.candidates[0].diffMinutes").value(0))
                .andExpect(jsonPath("$.candidates[0].minMinutes").value(12))
                .andExpect(jsonPath("$.candidates[0].maxMinutes").value(12));
    }

    @Test
    void a4OneParticipantReturnsBadRequest() throws Exception {
        search(amap, request("fair", 15, 30, ALICE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("参与人数")));
    }

    @Test
    void a5UnresolvedAddressIdentifiesTheParticipant() throws Exception {
        amap.geocodes = Map.of(ALICE.address(), geocode(ORIGIN, CITY, CITY_CODE),
                BOB.address(), JSONUtil.parseObj("""
                        {"status":"1","geocodes":[]}
                        """));

        search(amap, request("fair", 15, 30, ALICE, BOB))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("无法解析参与者“" + BOB.name() + "”")))
                .andExpect(jsonPath("$.error").value(not(containsString(ALICE.name()))))
                .andExpect(jsonPath("$.candidates").doesNotHaveJsonPath());
    }

    @Test
    void a6AddressesInDifferentCitiesAreUnsupported() throws Exception {
        amap.geocodes = Map.of(ALICE.address(), geocode(ORIGIN, CITY, CITY_CODE),
                BOB.address(), geocode(OTHER_ORIGIN, "上海市", "021"));

        search(amap, request("fair", 15, 30, ALICE, BOB))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("暂不支持跨城会合")))
                .andExpect(jsonPath("$.candidates").doesNotHaveJsonPath());
    }

    @Test
    void a7OverlyStrictConstraintsReturnClosestCandidates() throws Exception {
        threeCandidates();

        search(amap, request("fair", 1, 1, FIRST, SECOND))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relaxed").value(true))
                .andExpect(jsonPath("$.notice").value(containsString("最接近结果")))
                .andExpect(jsonPath("$.candidates[*].poi.id", contains("fair", "rated", "short")))
                .andExpect(jsonPath("$.candidates[0].maxMinutes").value(20));
    }

    private void threeCandidates() {
        mockRoutes(Map.of(FAIR_POI, new TravelTimes(20, 20), SHORT_POI, new TravelTimes(10, 5),
                RATED_POI, new TravelTimes(16, 13)));
        amap.points = pois(poi("short", SHORT_POI, 4.0), poi("rated", RATED_POI, 5.0),
                poi("fair", FAIR_POI, 4.0));
    }

    private void mockRoutes(Map<String, TravelTimes> candidates) {
        amap.routeTimes = (origin, destination) -> {
            TravelTimes times = candidates.getOrDefault(destination, new TravelTimes(8, 8));
            return ORIGIN.equals(origin) ? times.first() : times.second();
        };
    }

    private record TravelTimes(int first, int second) {}

    private static final class FakeAmapClient extends AmapClient {
        private Map<String, JSONObject> geocodes = Map.of();
        private JSONObject points;
        private BiFunction<String, String, Integer> routeTimes;

        private FakeAmapClient() {
            super("test", "https://amap.invalid", 100, 60, 1, 0, (url, params, timeout) -> {
                throw new AssertionError("Unexpected AMap HTTP request: " + url);
            });
        }

        @Override
        public JSONObject geocode(String address, String city) {
            JSONObject response = geocodes.get(address);
            if (response == null) throw new AssertionError("Unexpected geocode for " + address);
            return response;
        }

        @Override
        public JSONObject searchPoi(String location, int radius, String keywords, String types, int pageSize) {
            if (points == null) throw new AssertionError("Unexpected POI search");
            return points;
        }

        @Override
        public JSONObject route(String origin, String destination, String mode, String city, String departTime) {
            if (routeTimes == null) throw new AssertionError("Unexpected route request");
            return MeetupTestFixture.route(routeTimes.apply(origin, destination));
        }
    }
}
