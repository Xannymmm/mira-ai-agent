package com.sal.miraaiagent.model;

import java.util.List;

public record MeetupRequest(String city, List<Participant> participants, List<String> categories,
                            String departTime, Integer avgCostMax, String strategy,
                            Integer maxDiffMinutes, Integer maxMinutes, Integer topN) {}
