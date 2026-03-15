#!/usr/bin/env python3
"""
Populate database from propagate_nemodb.txt with proper SQL quoting.

This script:
1. Reads commands from propagate_nemodb.txt
2. Fixes unquoted string values in INSERT statements
3. Sends them to GDC via HTTP API
4. Reports success/failure

Usage:
    python3 populate_db.py
"""

import os
import re
import time
import requests

PROPAGATE_FILE = "propogate_db_two_slaves.txt"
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


def fix_insert_quotes(cmd: str) -> str:
    """
    Fix unquoted string values in INSERT statements.
    
    Converts: INSERT INTO table VALUES (value1, value2, ...)
    To:       INSERT INTO table VALUES ('value1', 'value2', ...)
    
    But preserves already-quoted values and numeric values.
    """
    # Match INSERT INTO pattern
    match = re.match(r"(INSERT INTO\s+\w+\s+VALUES\s*)\((.*)\)", cmd, re.IGNORECASE)
    if not match:
        return cmd
    
    prefix = match.group(1)
    values_str = match.group(2)
    
    # Split by comma and process each value
    values = []
    for val in values_str.split(","):
        val = val.strip()
        
        # Skip if already quoted
        if (val.startswith("'") and val.endswith("'")) or (val.startswith('"') and val.endswith('"')):
            values.append(val)
        # Skip if numeric
        elif val.replace(".", "").replace("-", "").isdigit():
            values.append(val)
        # Skip if NULL
        elif val.upper() == "NULL":
            values.append(val)
        # Add quotes to unquoted strings
        else:
            values.append(f"'{val}'")
    
    return f"{prefix}({', '.join(values)})"


def execute_sql(sql_command: str) -> tuple[bool, str]:
    """
    Execute SQL command via GDC HTTP API.
    
    Returns:
        (success: bool, message: str)
    """
    payload = {"sql": sql_command, "username": USERNAME}
    try:
        resp = requests.post(GDC_API_URL, json=payload, timeout=30)
        resp.raise_for_status()
        data = resp.json()
        if "error" in data:
            return False, f"ERROR: {data['error']}"
        return True, data.get("result", "Success")
    except requests.exceptions.ConnectionError:
        return False, "ERROR: Cannot connect to GDC"
    except requests.exceptions.Timeout:
        return False, "ERROR: Request timed out"
    except Exception as exc:
        return False, f"ERROR: {exc}"


def iter_commands(path: str):
    """Yield commands from propagate file, skipping comments and blank lines."""
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            cmd = line.strip()
            if not cmd or cmd.startswith("#"):
                continue
            yield cmd


def main():
    load_env()
    print(f"Populating database from {PROPAGATE_FILE}")
    print(f"Sending to {GDC_API_URL}\n")
    
    successes = 0
    failures = 0
    failed_cmds = []
    
    for idx, cmd in enumerate(iter_commands(PROPAGATE_FILE), 1):
        # Fix quotes in INSERT statements
        if cmd.upper().startswith("INSERT"):
            fixed_cmd = fix_insert_quotes(cmd)
        else:
            fixed_cmd = cmd
        
        success, message = execute_sql(fixed_cmd)
        
        if success:
            print(f"[{idx:4d}] ✓ OK")
            successes += 1
        else:
            print(f"[{idx:4d}] ✗ FAIL: {message}")
            failures += 1
            failed_cmds.append((idx, fixed_cmd, message))
        
        # Add delay after CREATE TABLE to ensure replication completes before inserts
        if "CREATE TABLE" in cmd.upper():
            time.sleep(1.0)  # Wait 1 second for table creation to replicate to all nodes
        elif DELAY_SEC:
            time.sleep(DELAY_SEC)
    
    print(f"\n{'='*70}")
    print(f"Done. Success: {successes}, Failed: {failures}")
    
    if failed_cmds:
        print(f"\nFirst 5 failed commands:")
        for idx, cmd, msg in failed_cmds[:5]:
            print(f"  [{idx}] {cmd}")
            print(f"       -> {msg}")


if __name__ == "__main__":
    main()
