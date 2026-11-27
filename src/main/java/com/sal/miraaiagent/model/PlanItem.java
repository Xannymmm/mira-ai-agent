package com.sal.miraaiagent.model;

public record PlanItem(String startTime, int durationMin, String type,
                       String name, String address, Double lng, Double lat,
                       Integer cost, String tips, String transitFromPrev) {}
