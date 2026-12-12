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

    private ParseStatus status = ParseStatus.REJECTED;
    private WaterQualityRecord record;
    private List<ParseIssue> issues = new ArrayList<>();
    private LocalDateTime parsedAt = LocalDateTime.now();

    public ParseResult() {
    }

    public ParseResult(ParseStatus status, WaterQualityRecord record, List<ParseIssue> issues) {
        this.status = status;
        this.record = record;
        this.issues = issues == null ? new ArrayList<>() : new ArrayList<>(issues);
    }

    /** 校验通过（含警告）的工厂方法。 */
    public static ParseResult accepted(WaterQualityRecord record, List<ParseIssue> issues) {
        List<ParseIssue> safeIssues = issues == null ? List.of() : issues;
        boolean hasWarning = safeIssues.stream()
                .anyMatch(issue -> issue.getLevel() == ParseIssueLevel.WARN);
        return new ParseResult(hasWarning ? ParseStatus.ACCEPTED_WITH_WARNING
                : ParseStatus.ACCEPTED, record, safeIssues);
    }

    /** 重复报文的工厂方法，不重复入库。 */
    public static ParseResult duplicate(WaterQualityRecord record, List<ParseIssue> issues) {
        return new ParseResult(ParseStatus.DUPLICATE, record, issues);
    }

    /** 校验失败的工厂方法。 */
    public static ParseResult rejected(List<ParseIssue> issues) {
        return new ParseResult(ParseStatus.REJECTED, null, issues);
    }

    public boolean isAccepted() {
        return status == ParseStatus.ACCEPTED || status == ParseStatus.ACCEPTED_WITH_WARNING;
    }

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
