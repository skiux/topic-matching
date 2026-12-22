package com.topicmatching.common.config;

import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param businessZone the zone in which users read and enter dates; needed only to convert those,
 *                     never for stored times or comparisons (ADR 0003, item 5)
 */
@ConfigurationProperties("app")
public record AppProperties(ZoneId businessZone) {
}
