package com.watermonitor.common.event;

import com.watermonitor.common.parse.ParseIssue;

/**
 * 报文校验异常监听器，供 C 的日志/异常列表面板展示。
 *
 * @since 1.0
 */
@FunctionalInterface
public interface ParseIssueListener {

    void onIssue(ParseIssue issue);
}
