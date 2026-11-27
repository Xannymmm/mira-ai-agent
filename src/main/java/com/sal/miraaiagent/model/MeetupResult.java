package com.sal.miraaiagent.model;

import java.util.List;

public record MeetupResult(List<MeetupCandidate> candidates, boolean relaxed, String notice) {}
