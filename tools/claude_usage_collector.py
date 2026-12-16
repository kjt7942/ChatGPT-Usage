#!/usr/bin/env python3
"""Claude Code status line collector.

Reads the status line JSON on stdin, keeps only the rate limit percentages and
reset times, and uploads them to a gist when a gist id is configured. No token
or conversation data is read or uploaded. Prints nothing.

Config and state live in ~/.config/claude-usage/:
  gist_id     optional; id of the gist that holds claude-usage.json
  usage.json  latest merged values
"""
import json
import os
import subprocess
import sys
import time

DIR = os.path.expanduser("~/.config/claude-usage")
STATE = os.path.join(DIR, "usage.json")
UPLOADED = os.path.join(DIR, "uploaded.json")
FILE_NAME = "claude-usage.json"
MIN_UPLOAD_SECONDS = 60
WINDOWS = ("five_hour", "seven_day")
# /usage rounds reset times, so two reports of one window can differ slightly.
SAME_WINDOW_SECONDS = 600


def read_json(path):
    try:
        with open(path) as f:
            return json.load(f)
    except (OSError, ValueError):
        return {}


def write_json(path, value):
    temp = f"{path}.{os.getpid()}"
    with open(temp, "w") as f:
        json.dump(value, f)
    os.replace(temp, path)


def merge(previous, limits, now):
    """Sessions can report older values, so never move a window backwards."""
    merged = {}
    for name in WINDOWS:
        old = previous.get(name)
        if old and old["resets_at"] <= now:
            old = None
        new = limits.get(name) or {}
        try:
            new = {
                "used_percentage": float(new["used_percentage"]),
                "resets_at": int(new["resets_at"]),
            }
        except (KeyError, TypeError, ValueError):
            new = None
        if new and new["resets_at"] > now:
            if not old or new["resets_at"] > old["resets_at"] + SAME_WINDOW_SECONDS:
                old = new
            elif new["resets_at"] >= old["resets_at"] - SAME_WINDOW_SECONDS:
                old = max(old, new, key=lambda w: w["used_percentage"])
        if old:
            merged[name] = old
    return merged


def upload(state, now):
    try:
        with open(os.path.join(DIR, "gist_id")) as f:
            gist_id = f.read().strip()
    except OSError:
        return
    last = read_json(UPLOADED)
    unchanged = all(last.get(n) == state.get(n) for n in WINDOWS)
    age = now - last.get("updated_at", 0)
    # An unchanged value is re-sent now and then so the phone can tell it is current.
    if not gist_id or age < MIN_UPLOAD_SECONDS or (unchanged and age < 240):
        return
    body = os.path.join(DIR, "upload.json")
    write_json(body, {"files": {FILE_NAME: {"content": json.dumps(state)}}})
    write_json(UPLOADED, state)
    # Detached so the status line is never held up by the network.
    subprocess.Popen(
        ["gh", "api", "-X", "PATCH", f"gists/{gist_id}", "--input", body],
        stdin=subprocess.DEVNULL,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        start_new_session=True,
    )


def main():
    limits = json.load(sys.stdin).get("rate_limits")
    if not limits:
        return
    os.makedirs(DIR, mode=0o700, exist_ok=True)
    now = int(time.time())
    state = merge(read_json(STATE), limits, now)
    if not state:
        return
    state["updated_at"] = now
    write_json(STATE, state)
    upload(state, now)


if __name__ == "__main__":
    try:
        main()
    except Exception:  # A status line must never break the session.
        pass
