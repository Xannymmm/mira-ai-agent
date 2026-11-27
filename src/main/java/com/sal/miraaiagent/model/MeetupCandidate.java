package com.sal.miraaiagent.model;

import java.util.List;

public record MeetupCandidate(PoiInfo poi, List<PersonTravel> travels,
                              int maxMinutes, int minMinutes, int diffMinutes, double score) {}
