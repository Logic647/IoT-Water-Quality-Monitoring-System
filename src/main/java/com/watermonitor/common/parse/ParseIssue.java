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
    private String code;                                  // 问题编码（对应规范错误码）
    private ParseIssueLevel level;                        // 问题等级（警告/错误）
    private String message;                               // 问题描述
    private String topic;                                 // 出问题的 MQTT 主题
    private String rawPayload;                            // 出问题的原始报文内容
    private LocalDateTime occurredAt = LocalDateTime.now(); // 问题发生时间

    /** 无参构造：供反序列化用。 */
    public ParseIssue() {
    }

    /** 全参构造：填好一条解析问题（发生时间自动取当前）。 */
    public ParseIssue(String code, ParseIssueLevel level, String message,
                      String topic, String rawPayload) {
        this.code = code;             // 编码
        this.level = level;           // 等级
        this.message = message;       // 描述
        this.topic = topic;           // 主题
        this.rawPayload = rawPayload; // 原始报文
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
