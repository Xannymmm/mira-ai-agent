package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sal.miraaiagent.controller.TripController;
import com.sal.miraaiagent.model.MeetupRequest;
import com.sal.miraaiagent.model.Participant;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

final class MeetupTestFixture {
    static final String CITY = "杭州市";
    static final String CITY_CODE = "0571";
    static final String ORIGIN = "120.000000,30.000000";
    static final String DEPARTURE = "2026-01-01T09:00:00";
    static final Participant ALICE = new Participant("小林", "测试地址甲", null, null, "walking");
    static final Participant BOB = new Participant("小陈", "测试地址乙", null, null, "walking");

    private MeetupTestFixture() {}

    static MeetingPointTool meetup(AmapClient client) {
        return new MeetingPointTool(client, 3000, 5000, 8,
                0.3, 0.5, 0.2, 0.6, 0.2, 0.2, 0.4, 0.3, 0.3);
    }

    static MeetupRequest request(String strategy, int maxDiff, int maxMinutes, Participant... participants) {
        return new MeetupRequest(CITY, List.of(participants), List.of("公园"), DEPARTURE,
                null, strategy, maxDiff, maxMinutes, 5);
    }

    static ResultActions search(AmapClient client, MeetupRequest request) throws Exception {
        return standaloneSetup(new TripController(meetup(client))).build()
                .perform(post("/api/trip/meetup/search").contextPath("/api")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(new ObjectMapper().writeValueAsBytes(request)));
    }

    static JSONObject geocode(String location, String city, String cityCode) {
        return JSONUtil.createObj().set("status", "1").set("geocodes",
                List.of(JSONUtil.createObj().set("location", location).set("city", city).set("citycode", cityCode)));
    }

    static JSONObject poi(String id, String location, Double rating) {
        JSONObject poi = JSONUtil.createObj().set("id", id).set("name", id).set("location", location);
        return rating == null ? poi : poi.set("biz_ext", JSONUtil.createObj().set("rating", rating));
    }

    static JSONObject pois(JSONObject... entries) {
        return JSONUtil.createObj().set("status", "1").set("pois", List.of(entries));
    }

    static JSONObject route(int minutes) {
        return JSONUtil.createObj().set("status", "1").set("route", JSONUtil.createObj()
                .set("paths", List.of(JSONUtil.createObj().set("duration", minutes * 60).set("distance", 800))));
    }
}
