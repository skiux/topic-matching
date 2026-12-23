#!/usr/bin/env python3
"""Check the static rules of decision 0019, item 9: v-html, ${} in MyBatis SQL and the MySQL port.
Also refuse files with conflict markers, which nothing else notices in documents.

Usage: check-rules.py [repository root]
Prints file:line and the rule for every violation and exits with status 1 if there is any.
"""
import re
import subprocess
import sys
from pathlib import Path

# Sort fields that MyBatis SQL may insert with ${}, written as "TopicMapper.xml:sortColumn".
# Add one only if the Java code takes its value from a fixed list of columns.
SORT_FIELDS = set()


def read_files(root, *patterns, containing=""):
  """Return {path: text} for the files that match one of the glob patterns and contain the regular expression."""
  paths = {path for pattern in patterns for path in root.glob(pattern)}
  files = {path.relative_to(root).as_posix(): path.read_text(encoding="utf-8") for path in paths}
  return {name: text for name, text in files.items() if re.search(containing, text)}


def matches(files, pattern):
  """Yield (path, line number, match) for every match of a regular expression."""
  for name, text in files.items():
    for match in re.finditer(pattern, text):
      yield name, text.count("\n", 0, match.start()) + 1, match


def find_v_html(files):
  # Vue does not compile v-html without a value, so every use has a "=" after the name and its modifiers.
  # Looking for that skips comments that only mention v-html. Removing comments first would be riskier:
  # a stray "<!--" in a string could hide a use. Commented-out code is reported too.
  for name, number, _ in matches(files, r"(?<![\w:-])v-html([.:]\S*?)?\s*="):
    yield name, number, "v-html is not allowed"


def find_placeholders(files):
  for name, number, match in matches(files, r"\$\{\s*([^}\n]*)"):
    field = match[1].strip()
    # MyBatis rejects an empty ${}, so that can only be a mention in a comment
    if field and f"{Path(name).name}:{field}" not in SORT_FIELDS:
      yield name, number, "${} is only allowed for the sort fields listed in check-rules.py"


def yaml_lines(text):
  """Yield (line number, enclosing keys, content) for each line.

  The standard library has no YAML parser, so the nesting is read from the indentation.
  """
  parents = [(-1, "")]
  for number, line in enumerate(text.splitlines(), 1):
    line = re.sub(r"(^|\s)#.*", "", line)
    content = line.lstrip(" -")  # "- " counts as depth, because a list may start at the depth of its key
    if content:
      depth = len(line) - len(content)
      parents = [parent for parent in parents if parent[0] < depth]
      key = re.match(r"""["']?([\w.<-]+)["']?\s*:(\s|$)""", content)
      if key:
        parents.append((depth, key[1]))
      yield number, [parent[1] for parent in parents], content


def find_mysql_ports(files):
  lines = [(name, *line) for name, text in files.items() for line in yaml_lines(text)]
  # Collected over all files, because an override file need not repeat the image
  mysql_services = {keys[-2] for _, _, keys, content in lines if keys[-1] == "image" and "mysql" in content.lower()}
  for name, number, keys, content in lines:
    in_mysql = any(key in mysql_services or "mysql" in key.lower() for key in keys)
    # The second case is a service written as {...} on one line
    in_ports = "ports" in keys or re.search(r"""[{,]\s*["']?ports["']?\s*:""", content)
    if in_mysql:
      # A number, variable or alias; "ports: []" publishes nothing
      published = (in_ports and re.search(r"[\d$*]", content)) or (keys[-1] == "network_mode" and "host" in content)
    else:
      # Elsewhere the port number or name of MySQL is enough. This finds it in anchored blocks, extended
      # services, shared network namespaces and proxies without resolving them.
      published = in_ports and re.search(r"\b33060?\b|mysql", content, re.I)
    if published:
      yield name, number, "the MySQL port must stay inside the Compose network"


def find_conflict_markers(root):
  # Prints nothing outside of a git repository
  found = subprocess.run(["git", "grep", "-nIE", "^(<{7}|>{7}) "], cwd=root, capture_output=True, text=True).stdout
  for line in found.splitlines():
    name, number, _ = line.split(":", 2)
    yield name, int(number), "conflict marker"


def main():
  root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent
  if not root.is_dir():
    sys.exit(f"Not a directory: {root}")

  vue = read_files(root, "frontend/src/**/*.vue")
  mybatis = {
    **read_files(root, "backend/src/main/resources/mapper/**/*.xml"),
    # MyBatis also loads mapper XML from the package of its interface
    **read_files(root, "backend/src/main/**/*.xml", containing=r"<mapper\b"),
    **read_files(
      root, "backend/src/main/**/*.java",
      containing=r"org\.apache\.ibatis|@(Select|Insert|Update|Delete)\b",
    ),
  }
  # Compose files in the usual places, and those that git tracks anywhere else
  git = subprocess.run(["git", "ls-files", "*.yml", "*.yaml"], cwd=root, capture_output=True, text=True)
  others = git.stdout.splitlines() if git.returncode == 0 else ["**/*.y*ml"]
  compose = read_files(
    root, "*.y*ml", "backend/*.y*ml", "deploy/**/*.y*ml", *others,
    containing=r"""(?m)^["']?services["']?\s*:""",
  )

  violations = sorted({
    *find_v_html(vue), *find_placeholders(mybatis), *find_mysql_ports(compose), *find_conflict_markers(root),
  })
  for name, number, rule in violations:
    print(f"{name}:{number}: {rule}")
  if violations:
    sys.exit(1)
  print(f"No rule violations in {len(vue)} .vue, {len(mybatis)} MyBatis and {len(compose)} Compose files")


if __name__ == "__main__":
  main()
