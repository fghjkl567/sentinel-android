"""Query OSV only for resolved Maven names and versions, with explicit opt-in."""
import argparse
import json
from pathlib import Path
import time
import urllib.request


def query(rows):
    for offset in range(0, len(rows), 75):
        group = rows[offset:offset + 75]
        queries = [
            {"package": {"ecosystem": "Maven", "name": item["name"]}, "version": item["version"]}
            for item in group
        ]
        request = urllib.request.Request(
            "https://api.osv.dev/v1/querybatch", data=json.dumps({"queries": queries}).encode(),
            headers={"Content-Type": "application/json"},
        )
        with urllib.request.urlopen(request, timeout=60) as response:
            results = json.load(response)["results"]
        if len(results) != len(group) or any(row.get("next_page_token") for row in results):
            raise RuntimeError("Incomplete OSV response")
        for item, result in zip(group, results):
            item["ids"] = [v["id"] for v in result.get("vulns", [])]
        if offset + 75 < len(rows):
            time.sleep(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inventory", type=Path)
    parser.add_argument("--query-osv", required=True, action="store_true")
    args = parser.parse_args()
    rows = []
    for line in args.inventory.read_text(encoding="utf-8").splitlines():
        coordinate, scopes = line.split("\t")
        name, version = coordinate.rsplit(":", 1)
        rows.append(dict(name=name, version=version, scopes=scopes.split(",")))
    if not rows:
        raise RuntimeError("Empty dependency inventory")
    query(rows)
    print(json.dumps(rows, indent=2))
    return int(any(row["ids"] for row in rows))


if __name__ == "__main__":
    raise SystemExit(main())
