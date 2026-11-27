package com.sal.miraaiagent.model;

import java.util.List;

public record TripPlan(String title, String city, int days, List<PlanDay> planDays,
                       Integer budgetEstimate, List<String> assumptions, List<String> sources) {}
