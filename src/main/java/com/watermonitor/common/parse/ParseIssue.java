package com.watermonitor.common.parse;

import java.time.LocalDateTime;

/**
 * 一条解析/校验问题，错误码与《报文格式规范》§4 一一对应。
 *
 * <p>每条问题都必须写日志：时间、主题、原始载荷、原因。</p>
 *
 * @since 1.0
 */
public class ParseIssue {

    /** 如 E01、E04、W01、D01。 */
    private String code;
    private ParseIssueLevel level;
    private String message;
    private String topic;
    private String rawPayload;
    private LocalDateTime occurredAt = LocalDateTime.now();

    public ParseIssue() {
    }

    public ParseIssue(String code, ParseIssueLevel level, String message,
                      String topic, String rawPayload) {
        this.code = code;
        this.level = level;
        this.message = message;
        this.topic = topic;
        this.rawPayload = rawPayload;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public ParseIssueLevel getLevel() {
        return level;
    }

    public void setLevel(ParseIssueLevel level) {
        this.level = level;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public String getRawPayload() {
        return rawPayload;
    }

    public void setRawPayload(String rawPayload) {
        this.rawPayload = rawPayload;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(LocalDateTime occurredAt) {
        this.occurredAt = occurredAt;
    }

    @Override
    public String toString() {
        return "ParseIssue{" + code + ", " + level + ", " + message + '}';
    }
}
