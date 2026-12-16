#!/usr/bin/env python3
"""Antigravity quota collector, meant to run from cron.

Runs `agy usage --json` (no model call), keeps only the quota group names,
percentages and reset times, and uploads them to the gist named in
~/.config/claude-usage/gist_id as antigravity-usage.json.
"""
import datetime
import json
import os
import subprocess
import sys
import time

DIR = os.path.expanduser("~/.config/claude-usage")
FILE_NAME = "antigravity-usage.json"
AGY = os.path.expanduser("~/.local/bin/agy")
WINDOWS = {"weekly": "seven_day", "5h": "five_hour", "five_hour": "five_hour"}


def convert(report, now):
    groups = []
    for group in report["command"]["data"]["groups"]:
        entry = {"name": group["name"]}
        for bucket in group.get("buckets", []):
            window = WINDOWS.get(bucket.get("window"))
            # A missing fraction is unknown, not 100% remaining.
            if not window or "remaining_fraction" not in bucket or "reset_time" not in bucket:
                continue
            reset = datetime.datetime.fromisoformat(bucket["reset_time"].replace("Z", "+00:00"))
            entry[window] = {
                "used_percentage": round((1 - bucket["remaining_fraction"]) * 100, 1),
                "resets_at": int(reset.timestamp()),
            }
        if len(entry) > 1:
            groups.append(entry)
    if not groups:
        raise ValueError("no usable quota bucket in the agy report")
    return {"groups": groups, "updated_at": now}


def main():
    output = subprocess.run(
        [AGY, "usage", "--json"],
        stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=90, check=True,
    ).stdout
    state = convert(json.loads(output), int(time.time()))
    os.makedirs(DIR, mode=0o700, exist_ok=True)
    with open(os.path.join(DIR, "gist_id")) as f:
        gist_id = f.read().strip()
    body = json.dumps({"files": {FILE_NAME: {"content": json.dumps(state)}}})
    subprocess.run(
        ["gh", "api", "-X", "PATCH", f"gists/{gist_id}", "--input", "-"],
        input=body, stdout=subprocess.DEVNULL, text=True, timeout=60, check=True,
    )


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        sys.exit(f"antigravity collector: {error}")
