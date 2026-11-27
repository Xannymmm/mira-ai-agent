package com.sal.miraaiagent.model;

public record PoiInfo(String id, String name, String address, double lng, double lat,
                      String category, Double rating, Integer avgCost, String openHours) {}
