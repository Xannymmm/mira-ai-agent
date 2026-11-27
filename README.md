# 行程规划大师

基于 Spring Boot、Spring AI 和 Vue 3，提供多人会合点推荐、行程规划和城市知识库问答。项目结构和启动方式见[项目技术说明](项目技术说明（新）.md)。

## 高德 Web 服务配置

通过环境变量 `AMAP_WEB_KEY` 配置高德 Web 服务 Key。以下配置位于 `src/main/resources/application.yml`。

| 配置项 | 默认值 | 用途 |
| --- | ---: | --- |
| `trip.amap.min-request-interval-ms` | 1000 | 单个后端进程内，相邻高德 HTTP 请求的最小发出间隔，单位为毫秒 |
| `trip.amap.max-concurrent-requests` | 8 | 单个进程内同时处理的高德请求上限 |
| `trip.amap.route-cache-ttl-seconds` | 600 | 成功路线结果的缓存有效期，单位为秒 |
| `amap.timeout-ms` | 5000 | 高德 HTTP 请求超时，单位为毫秒 |

请求间隔默认值按个人 Key 的限额设定，配额更高可调小。多个进程共用同一个 Key 时，设置间隔要考虑合计调用量。路线缓存命中时直接返回缓存，不占用对外请求间隔。

高德返回短期限流（例如 `10021 / CUQPS_HAS_EXCEEDED_THE_LIMIT`）时，客户端按 1 秒、2 秒退避，最多重试两次。持续限流、调用额度耗尽或超时时，会合接口返回明确错误；路线时间和距离仍以高德返回值为准。
