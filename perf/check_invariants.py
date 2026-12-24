#!/usr/bin/env python3
"""Run the reconciliation queries of the backend on a database and print the rows that break an invariant, then the
number of submitted applications.

Usage: check_invariants.py <database> <batch id> [command that starts the mysql client, default: mysql -uroot]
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
  mysql = sys.argv[3:] or ["mysql", "-uroot"]

  def select_rows(query):
    return subprocess.run([*mysql, "--batch", "--skip-column-names", database, "-e", query],
                          capture_output=True, text=True, check=True).stdout.splitlines()

  violations = 0
  selects = ET.parse(MAPPER).getroot().findall("select")
  for select in selects:
    rows = select_rows(re.sub(r"#\{batchId}", str(batch_id), "".join(select.itertext())))
    violations += len(rows)
    for row in rows:
      print(select.get("id").removeprefix("select"), row, sep="\t")
  print(f"{violations} violations in {len(selects)} checks")
  submitted = select_rows(f"""
      SELECT COUNT(*) FROM application a JOIN selection_round r ON r.id = a.round_id
      WHERE r.batch_id = {batch_id} AND a.status = 'SUBMITTED'""")
  print(f"{submitted[0]} submitted applications")
  sys.exit(violations > 0)


if __name__ == "__main__":
  main()
