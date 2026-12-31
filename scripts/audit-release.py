#!/usr/bin/env python3
"""Audit release evidence without signing, installing or publishing anything."""
import json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
EXTRA = ("oneplus-15", "galaxy-tab-s7", "encrypted-migration", "signed-upgrade",
         "connector-accounts", "combined-regression", "owner-acceptance")

def required():
    gates = re.findall(r"^\| (AC-F\d+) \|", (ROOT/"planning/ACCEPTANCE-CRITERIA.md").read_text(), re.M)
    sections = re.findall(r"^\| (\d+) \|", (ROOT/"planning/DIRECTIVE-AUDIT.md").read_text(), re.M)
    if sorted(gates) != [f"AC-F{i:02}" for i in range(1,73)] or sorted(map(int, sections)) != list(range(1,30)):
        raise ValueError("Review changed acceptance inventory before proceeding")
    return gates + ["section-"+s for s in sections] + list(EXTRA)

def audit(records, revision):
    if not re.fullmatch("[0-9a-f]{40}", revision) or not isinstance(records, list):
        raise ValueError("Expected a commit SHA and an array of evidence records")
    pending = dict.fromkeys(required(), "missing evidence")
    seen = set()
    for row in records:
        key = row["id"]
        if key in seen or key not in pending:
            raise ValueError("Duplicate or unknown entry: "+str(key))
        seen.add(key)
        if row.get("commit") != revision:
            pending[key] = "different revision"
        elif row.get("status") != "verified complete":
            pending[key] = "open"
        elif not all(isinstance(row.get(k), str) and row[k].strip() for k in
                     ("reviewer","observed","test","implementation","receipt")):
            pending[key] = "missing review details"
        elif not re.fullmatch(r"https://github\.com/OmniPy1/Auvia/actions/runs/[1-9]\d*", str(row.get("workflow"))):
            pending[key] = "missing workflow reference"
        else:
            del pending[key]
    return pending

if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("Usage: python3 scripts/audit-release.py COMMIT_SHA EVIDENCE.json")
    pending = audit(json.loads(Path(sys.argv[2]).read_text()), sys.argv[1])
    print(f"{len(pending)} of {len(required())} entries need evidence review")
    for key, reason in pending.items():
        print(key, reason)
    print("Checks record structure only. Verify receipts, workflow results and owner approval separately.")
    sys.exit(int(bool(pending)))
