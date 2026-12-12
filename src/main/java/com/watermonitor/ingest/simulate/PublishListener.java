package com.watermonitor.ingest.simulate;

import java.time.LocalDateTime;

/**
 * 模拟器发布回调，供界面展示“最近发送报文”与联调排查。
 *
 * @since 1.0
 */
@FunctionalInterface
public interface PublishListener {

    void onPublished(String topic, String payload, LocalDateTime publishedAt);
}
