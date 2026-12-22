#!/usr/bin/env python3
"""Write docs/requirements/traceability.md: acceptance criterion, the tests that name it, its issues.

Run it at the end of a milestone. It reads the issues with the GitHub CLI.
"""
import json
import re
import subprocess
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CRITERION = re.compile(r"AC-\d+")

HEADER = """# 验收用例追踪表

> 由 `scripts/traceability.py` 生成，不手工修改；每个里程碑结束时更新（需求规格 §11.3 第 6 条）。

- 测试：标题（`@DisplayName` 或 `it`）中写有该用例编号的测试类。有测试不等于用例的全部条件都已覆盖，覆盖范围以 issue 的验收项为准。
- Issue：正文写到该用例的 issue；还没有拆出 issue 的，列出所属 Epic。

有测试的用例：{covered} / {total}

| 用例 | 测试 | Issue |
| --- | --- | --- |
"""


def criteria():
  srs = (ROOT / "docs/requirements/srs.md").read_text(encoding="utf-8")
  return re.findall(r"^\| (AC-\d+) \|", srs, re.M)


def tests():
  found = defaultdict(set)
  for path in [*ROOT.glob("backend/src/test/**/*.java"), *ROOT.glob("frontend/src/**/*.spec.ts")]:
    for line in path.read_text(encoding="utf-8").splitlines():
      if re.search(r"@DisplayName|\bit(\.each)?\(", line):
        for criterion in CRITERION.findall(line):
          found[criterion].add(path.name.removesuffix(".java"))
  return found


def issues():
  output = subprocess.run(
    ["gh", "issue", "list", "--state", "all", "--limit", "1000", "--json", "number,title,body,labels"],
    cwd=ROOT, capture_output=True, text=True, check=True).stdout
  found, epics = defaultdict(set), defaultdict(set)
  for issue in json.loads(output):
    # What an issue leaves out is named at its end
    scope = issue["title"] + issue["body"].split("不在本 issue 范围")[0]
    is_epic = any(label["name"] == "epic" for label in issue["labels"])
    for criterion in CRITERION.findall(scope):
      (epics if is_epic else found)[criterion].add(issue["number"])
  return found, epics


def main():
  names, (numbers, epics) = tests(), issues()
  rows = []
  for criterion in criteria():
    test = "、".join(f"`{name}`" for name in sorted(names[criterion])) or "—"
    issue = "、".join(f"#{number}" for number in sorted(numbers[criterion]))
    epic = "Epic " + "、".join(f"#{number}" for number in sorted(epics[criterion])) if epics[criterion] else "—"
    rows.append(f"| {criterion} | {test} | {issue or epic} |")
  covered = sum(1 for criterion in criteria() if names[criterion])
  (ROOT / "docs/requirements/traceability.md").write_text(
    HEADER.format(covered=covered, total=len(rows)) + "\n".join(rows) + "\n", encoding="utf-8")


if __name__ == "__main__":
  main()
