package com.watermonitor.common.parse;

/**
 * 站点存在性校验，供 A 的解析器在 E07 校验时回调 B1 档案服务。
 *
 * @since 1.0
 */
@FunctionalInterface
public interface StationValidator {

    boolean exists(String stationCode);
}
