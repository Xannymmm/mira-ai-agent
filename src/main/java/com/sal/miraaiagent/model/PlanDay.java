package com.sal.miraaiagent.model;

import java.util.List;

public record PlanDay(int day, String date, String theme, String weatherNote, List<PlanItem> items) {}
