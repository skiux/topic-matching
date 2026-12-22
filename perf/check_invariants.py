#!/usr/bin/env python3
"""Run the reconciliation queries of the backend on a database and print the rows that break an invariant.

Usage: check_invariants.py <database> <batch id>
"""
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

MAPPER = Path(__file__).resolve().parent.parent / (
  "backend/src/main/resources/mapper/reconciliation/ReconciliationMapper.xml")


def main():
  database, batch_id = sys.argv[1], int(sys.argv[2])
  violations = 0
  selects = ET.parse(MAPPER).getroot().findall("select")
  for select in selects:
    query = re.sub(r"#\{batchId}", str(batch_id), "".join(select.itertext()))
    rows = subprocess.run(["mysql", "-uroot", "--batch", "--skip-column-names", database, "-e", query],
                          capture_output=True, text=True, check=True).stdout.splitlines()
    violations += len(rows)
    for row in rows:
      print(select.get("id").removeprefix("select"), row, sep="\t")
  print(f"{violations} violations in {len(selects)} checks")
  sys.exit(violations > 0)


if __name__ == "__main__":
  main()
