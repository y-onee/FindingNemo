#!/usr/bin/env python3
"""
Send all commands from propagate_nemodb.txt to GDC over HTTP.

Assumptions:
- One SQL command per line (already single-row inserts; no semicolons).
- GDC HTTP endpoint available at GDC_API_URL env var or defaults to http://localhost:9000/execute.
- Optional: .env with GDC_API_URL; key GEMINI_API_KEY not needed here.
"""

import os
import time
import re
import requests

PROPAGATE_FILE = "propagate_nemodb.txt"
GDC_API_URL = os.environ.get("GDC_API_URL", "http://localhost:9000/execute")
DELAY_SEC = float(os.environ.get("GDC_BATCH_DELAY_SEC", "0.01"))
USERNAME = os.environ.get("GDC_USERNAME", "api_user")


def load_env(path: str = ".env") -> None:
    """Minimal .env loader (does not override existing env vars)."""
    if not os.path.exists(path):
        return
    try:
        with open(path, "r", encoding="utf-8") as fh:
            for line in fh:
                stripped = line.strip()
                if not stripped or stripped.startswith("#") or "=" not in stripped:
                    continue
                key, val = stripped.split("=", 1)
                key = key.strip()
                val = val.strip().strip('"').strip("'")
                if key and key not in os.environ:
                    os.environ[key] = val
    except Exception:
        pass


SHARD_KEY_POSITIONS = {
    "species": 0,
    "specieslifestage": 1,
    "trophiclevel": 1,
    "habitatpreference": 1,
    "waterbody": 0,
    "marineecoregion": 0,
    "protectedzone": 3,          # region_code
    "sensorstation": 4,          # region_code
    "speciesdetection": 1,       # station_id
    "environmentalcondition": 1, # station_id
    "organization": 0,
    "researcher": 1,             # org_id
    "vessel": 4,                 # org_id
    "vesselposition": 1,         # mmsi
    "alert": 2,                  # zone_id
}


def normalize_shard_value(cmd: str) -> str:
    """Strip quotes around shard key values so they match SHARD mappings."""
    upper = cmd.upper()
    if not upper.startswith("INSERT INTO"):
        return cmd
    m = re.match(r"INSERT INTO\\s+(\\w+)\\s+VALUES\\s*\\((.*)\\)\\s*$", cmd, flags=re.IGNORECASE)
    if not m:
        return cmd
    table = m.group(1).lower()
    if table not in SHARD_KEY_POSITIONS:
        return cmd
    idx = SHARD_KEY_POSITIONS[table]
    values_part = m.group(2)
    parts = [p.strip() for p in values_part.split(",")]
    if idx < len(parts):
        v = parts[idx]
        if v.startswith("'") and v.endswith("'") and len(v) >= 2:
            parts[idx] = v[1:-1]
    rebuilt = ", ".join(parts)
    return f"INSERT INTO {m.group(1)} VALUES ({rebuilt})"


def execute_sql(sql_command: str) -> str:
    payload = {"sql": sql_command, "username": USERNAME}
    try:
        resp = requests.post(GDC_API_URL, json=payload, timeout=30)
        resp.raise_for_status()
        data = resp.json()
        if "error" in data:
            return f"ERROR: {data['error']}"
        return data.get("result", "Success")
    except Exception as exc:
        return f"ERROR: {exc}"


def iter_commands(path: str):
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            cmd = line.strip()
            if not cmd or cmd.startswith("#"):
                continue
            yield normalize_shard_value(cmd)


def main():
    load_env()
    print(f"Sending commands from {PROPAGATE_FILE} to {GDC_API_URL}")
    successes = 0
    failures = 0
    for idx, cmd in enumerate(iter_commands(PROPAGATE_FILE), 1):
        result = execute_sql(cmd)
        status = "OK" if not result.startswith("ERROR") else "FAIL"
        print(f"[{idx}] {status}: {cmd}")
        if status == "OK":
            successes += 1
        else:
            failures += 1
            print(f"    -> {result}")
        if DELAY_SEC:
            time.sleep(DELAY_SEC)
    print(f"Done. Success={successes}, Fail={failures}")


if __name__ == "__main__":
    main()

