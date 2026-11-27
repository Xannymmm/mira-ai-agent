package com.sal.miraaiagent.controller;

import com.sal.miraaiagent.model.MeetupRequest;
import com.sal.miraaiagent.model.MeetupResult;
import com.sal.miraaiagent.tools.amap.MeetingPointTool;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/trip")
public class TripController {
    private final MeetingPointTool meetingPointTool;

    public TripController(MeetingPointTool meetingPointTool) {
        this.meetingPointTool = meetingPointTool;
    }

    @PostMapping(value = "/meetup/search", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> searchMeetup(@RequestBody MeetupRequest request) {
        try {
            MeetupResult result = meetingPointTool.recommend(request);
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", safeMessage(e)));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", safeMessage(e)));
        }
    }

    private String safeMessage(Exception e) {
        return e.getMessage() == null ? "会合点查询失败，请检查请求后重试。" : e.getMessage();
    }
}
