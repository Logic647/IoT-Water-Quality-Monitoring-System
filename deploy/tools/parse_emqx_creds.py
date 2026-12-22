#!/usr/bin/env python3
"""从 /root/emqx-credentials.txt 文本中提取 water-sim / water-app 密码候选。

只输出候选项列表，不校验、不写日志。真实凭据文件不要提交仓库。
用法: python parse_emqx_creds.py <credentials_file>
"""
import json
import re
import sys

LABELS = {
    "user", "username", "pass", "passwd", "password", "pwd", "mqtt", "emqx",
    "water-sim", "water-app", "publish", "subscribe", "acl", "none", "true", "false",
    "账号", "用户", "用户名", "密码", "权限", "仅", "可", "无", "备注", "说明",
}


def candidates(text, user):
    other = "water-app" if user == "water-sim" else "water-sim"
    found = []

    def add(value, score):
        value = (value or "").strip().strip("\"'`").strip()
        if not value or len(value) < 4 or len(value) > 128:
            return
        low = value.lower()
        if low in LABELS or low == other or low.startswith("```"):
            return
        if re.search(r"[\u4e00-\u9fff]", value):
            return
        if value.startswith("-") or value in {"|", ":", "=", "/"}:
            return
        found.append((score, value))

    lines = text.splitlines()
    for i, line in enumerate(lines):
        if user not in line and not (i > 0 and user in lines[i - 1]):
            continue
        # 同一行带 password/密码 标签
        for pattern in (
            rf"{re.escape(user)}[^\n]*(?:pass(?:word)?|pwd|密码)\s*[:=：]\s*([^\s,，;；|]+)",
            rf"(?:pass(?:word)?|pwd|密码)\s*[:=：]\s*([^\s,，;；|]+)[^\n]*{re.escape(user)}",
            rf"{re.escape(user)}\s*[:=：]\s*([^\s,，;；|]+)",
            rf"=\s*([^\s,，;；|]+)",
        ):
            for match in re.finditer(pattern, line, re.I):
                add(match.group(1), 60)
        # 表格行 | water-sim | pass | ... |
        if "|" in line or "｜" in line:
            cells = [c.strip() for c in re.split(r"[|｜]", line) if c.strip()]
            for idx, cell in enumerate(cells):
                if user in cell:
                    for later in cells[idx + 1:]:
                        add(later, 50)
        # 下一行是密码标签
        if i + 1 < len(lines) and re.search(r"(?:pass|pwd|密码)", lines[i + 1], re.I):
            match = re.search(r"[:=：]\s*([^\s,，;；|]+)", lines[i + 1])
            if match:
                add(match.group(1), 55)
        # 同行普通 token 兜底
        for token in re.split(r"[\s|｜,，;；:=：]+", line):
            add(token, 10)

    # 用户名在上一行、密码在下一行
    for i, line in enumerate(lines):
        if user in line:
            for offset in (-2, -1, 1, 2):
                j = i + offset
                if 0 <= j < len(lines):
                    match = re.search(r"(?:pass(?:word)?|pwd|密码)\s*[:=：]\s*([^\s,，;；|]+)",
                                      lines[j], re.I)
                    if match:
                        add(match.group(1), 40)

    seen = set()
    ordered = []
    for score, value in sorted(found, key=lambda item: -item[0]):
        if value not in seen:
            seen.add(value)
            ordered.append(value)
    return ordered[:8]


def main():
    if len(sys.argv) != 2:
        print("usage: parse_emqx_creds.py <file>", file=sys.stderr)
        sys.exit(2)
    text = open(sys.argv[1], encoding="utf-8", errors="replace").read()
    result = {
        "sim": candidates(text, "water-sim"),
        "app": candidates(text, "water-app"),
    }
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    main()
