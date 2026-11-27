package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class WeatherTool {
    private final AmapClient amapClient;

    public WeatherTool(AmapClient amapClient) { this.amapClient = amapClient; }

    @Tool(description = "查询中国城市当前天气或高德可提供日期范围内的天气预报。必须使用返回数据；日期超出预报范围时明确说明无法查询，不得推测天气。")
    public String getWeather(@ToolParam(description = "国内城市名称，例如杭州市") String city,
                             @ToolParam(description = "可选日期，格式 yyyy-MM-dd；不传则查询实况") String date) {
        try {
            JSONObject geoResponse = amapClient.geocode(city, city);
            JSONArray geocodes = geoResponse.getJSONArray("geocodes");
            if (geocodes == null || geocodes.isEmpty()) return error("无法识别城市“" + city + "”，请核对城市名称。");
            JSONObject geo = geocodes.getJSONObject(0);
            String adcode = geo.getStr("adcode");
            if (adcode == null || adcode.isBlank()) return error("高德未返回城市行政区编码，暂时无法查询天气。");

            boolean forecast = date != null && !date.isBlank();
            JSONObject response = amapClient.weather(adcode, forecast);
            if (!forecast) {
                JSONArray lives = response.getJSONArray("lives");
                if (lives == null || lives.isEmpty()) return error("高德天气接口未返回实况数据。");
                JSONObject live = lives.getJSONObject(0);
                return JSONUtil.createObj().set("city", live.getStr("city"))
                        .set("date", live.getStr("reporttime")).set("weather", live.getStr("weather"))
                        .set("temperatureC", live.getStr("temperature")).set("windDirection", live.getStr("winddirection"))
                        .set("windPower", live.getStr("windpower")).set("humidity", live.getStr("humidity"))
                        .set("source", "AMap weatherInfo live").toString();
            }

            JSONObject forecastData = response.getJSONObject("forecasts");
            JSONArray casts = forecastData == null ? null : forecastData.getJSONArray("casts");
            if (casts == null) return error("高德天气接口未返回预报数据。");
            for (Object item : casts) {
                JSONObject cast = (JSONObject) item;
                if (date.equals(cast.getStr("date"))) {
                    return JSONUtil.createObj().set("city", forecastData.getStr("city"))
                            .set("date", cast.getStr("date")).set("week", cast.getStr("week"))
                            .set("dayWeather", cast.getStr("dayweather")).set("nightWeather", cast.getStr("nightweather"))
                            .set("dayTemperatureC", cast.getStr("daytemp")).set("nightTemperatureC", cast.getStr("nighttemp"))
                            .set("dayWind", cast.getStr("daywind")).set("nightWind", cast.getStr("nightwind"))
                            .set("reportTime", forecastData.getStr("reporttime")).set("source", "AMap weatherInfo forecast").toString();
                }
            }
            return error("高德仅提供有限日期范围的预报，未返回 " + date + " 的天气；请勿据此推测天气。");
        } catch (Exception e) {
            return error(e.getMessage());
        }
    }

    private String error(String message) {
        return JSONUtil.createObj().set("error", message == null ? "天气查询失败。" : message).toString();
    }
}
