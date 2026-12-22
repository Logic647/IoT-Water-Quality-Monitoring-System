package com.watermonitor.common.parse;

import com.watermonitor.common.model.WaterQualityRecord;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 报文解析结果，包含状态、记录与全部校验问题。
 *
 * @since 1.0
 */
public class ParseResult {

    private ParseStatus status = ParseStatus.REJECTED;          // 解析状态，默认"被拒绝"
    private WaterQualityRecord record;                          // 解析出的记录（被拒时为 null）
    private List<ParseIssue> issues = new ArrayList<>();        // 全部校验问题列表
    private LocalDateTime parsedAt = LocalDateTime.now();       // 解析发生时间，默认当前

    /** 无参构造：供反序列化用。 */
    public ParseResult() {
    }

    /** 全参构造：指定状态、记录与问题列表。 */
    public ParseResult(ParseStatus status, WaterQualityRecord record, List<ParseIssue> issues) {
        this.status = status;                                          // 状态
        this.record = record;                                          // 记录
        this.issues = issues == null ? new ArrayList<>() : new ArrayList<>(issues); // 问题列表，空则给空表
    }

    /** 校验通过（含警告）的工厂方法：有警告记为"通过但有警告"，否则记为"通过"。 */
    public static ParseResult accepted(WaterQualityRecord record, List<ParseIssue> issues) {
        List<ParseIssue> safeIssues = issues == null ? List.of() : issues;   // 防止 null
        boolean hasWarning = safeIssues.stream()                            // 判断是否含"警告级"问题
                .anyMatch(issue -> issue.getLevel() == ParseIssueLevel.WARN);
        return new ParseResult(hasWarning ? ParseStatus.ACCEPTED_WITH_WARNING // 有警告
                : ParseStatus.ACCEPTED, record, safeIssues);             // 无警告
    }

    /** 重复报文的工厂方法，不重复入库。 */
    public static ParseResult duplicate(WaterQualityRecord record, List<ParseIssue> issues) {
        return new ParseResult(ParseStatus.DUPLICATE, record, issues);
    }

    /** 校验失败的工厂方法（记录置为 null）。 */
    public static ParseResult rejected(List<ParseIssue> issues) {
        return new ParseResult(ParseStatus.REJECTED, null, issues);
    }

    /** 是否通过（包括"通过但有警告"）。 */
    public boolean isAccepted() {
        return status == ParseStatus.ACCEPTED || status == ParseStatus.ACCEPTED_WITH_WARNING;
    }

    /** 是否重复报文。 */
    public boolean isDuplicate() {
        return status == ParseStatus.DUPLICATE;
    }

    public ParseStatus getStatus() {
        return status;
    }

    public void setStatus(ParseStatus status) {
        this.status = status;
    }

    /** 解析出的记录；被拒绝时为 {@code null}，调用前先判断 {@link #isAccepted()}。 */
    public WaterQualityRecord getRecord() {
        return record;
    }

    public void setRecord(WaterQualityRecord record) {
        this.record = record;
    }

    /** 全部问题；无问题时为空列表。 */
    public List<ParseIssue> getIssues() {
        return issues;
    }

    public void setIssues(List<ParseIssue> issues) {
        this.issues = issues == null ? new ArrayList<>() : new ArrayList<>(issues);
    }

    public LocalDateTime getParsedAt() {
        return parsedAt;
    }

    public void setParsedAt(LocalDateTime parsedAt) {
        this.parsedAt = parsedAt;
    }
}
