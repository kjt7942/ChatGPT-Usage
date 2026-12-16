#!/usr/bin/env python3
"""Asks Claude Code for the current usage, meant to run from cron.

Runs `claude -p /usage`, a local command that makes no model call, and passes
the percentages and reset times to claude_usage_collector (installed next to
this file as collector.py).
"""
import datetime
import json
import os
import re
import subprocess
import sys
import time
import zoneinfo

CLAUDE = os.path.expanduser("~/.local/bin/claude")
LINES = {"five_hour": "Current session", "seven_day": r"Current week \(all models\)"}


def reset_epoch(text, zone, now):
    """Turns "Dec 16, 4:50pm" or "4:50pm" into the next such moment."""
    tz = zoneinfo.ZoneInfo(zone)
    today = datetime.datetime.fromtimestamp(now, tz)
    date, _, clock = text.rpartition(", ")
    clock_format = "%I:%M%p" if ":" in clock else "%I%p"
    parsed = datetime.datetime.strptime(clock.upper(), clock_format)
    moment = today.replace(hour=parsed.hour, minute=parsed.minute, second=0, microsecond=0)
    if date:
        day = datetime.datetime.strptime(f"{date} 2000", "%b %d %Y")
        moment = moment.replace(month=day.month, day=day.day)
        if moment.timestamp() < now - 86400:
            moment = moment.replace(year=moment.year + 1)
    elif moment.timestamp() <= now:
        moment += datetime.timedelta(days=1)
    return int(moment.timestamp())


def parse(report, now):
    limits = {}
    for name, label in LINES.items():
        found = re.search(
            rf"^{label}: ([\d.]+)% used\b.*?\bresets (.+?) \(([^)]+)\)", report, re.MULTILINE
        )
        if found:
            used, moment, zone = found.groups()
            limits[name] = {
                "used_percentage": float(used),
                "resets_at": reset_epoch(moment, zone, now),
            }
    if not limits:
        raise ValueError("no usage line in the /usage report")
    return limits


def main():
    output = subprocess.run(
        [CLAUDE, "-p", "/usage", "--output-format", "json", "--no-session-persistence"],
        stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=90, check=True,
        cwd=os.path.expanduser("~/.config/claude-usage"),
    ).stdout
    limits = parse(json.loads(output)["result"], int(time.time()))
    # The collector reads the same JSON shape the status line provides.
    collector = os.path.join(os.path.dirname(os.path.abspath(__file__)), "collector.py")
    subprocess.run(
        [sys.executable, "-I", collector],
        input=json.dumps({"rate_limits": limits}), text=True, timeout=30, check=True,
    )


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        sys.exit(f"claude usage poll: {error}")
