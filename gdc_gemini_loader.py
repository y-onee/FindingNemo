#!/usr/bin/env python3
"""
Gemini-driven schema + data loader for GDC.

Workflow:
1) Put your schema + GDC command rules into a text file (schema prompt).
2) Script sends that prompt to Gemini asking for a JSON plan:
   {
     "ddl": [{"sql": "..."}],
     "inserts": [{"sql": "..."}]
   }
3) Script executes the plan against GDC via the HTTP API.

Prereqs:
  pip install google-generativeai requests
  export GEMINI_API_KEY=...
"""

import argparse
import json
import os
import re
import sys
import time
from typing import Dict, List

import requests

try:
    from google import genai
except ImportError:
    genai = None


def load_env_from_dotenv(path: str = ".env") -> None:
    """Lightweight .env loader (does not override existing env vars)."""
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
        # Fail open; downstream will surface missing keys.
        pass


# Load .env before reading env-backed defaults
load_env_from_dotenv()

# Config
GDC_API_URL = os.environ.get("GDC_API_URL", "http://localhost:9000/execute")
DEFAULT_MODEL = os.environ.get("GEMINI_MODEL", "gemini-2.5-flash")
DEFAULT_BATCH_DELAY_SEC = float(os.environ.get("GDC_BATCH_DELAY_SEC", "0.05"))


def execute_sql(sql_command: str, username: str = "api_user") -> str:
    payload = {"sql": sql_command, "username": username}
    try:
        response = requests.post(GDC_API_URL, json=payload, timeout=30)
        response.raise_for_status()
        result = response.json()
        if "error" in result:
            return f"ERROR: {result['error']}"
        return result.get("result", "Success")
    except requests.exceptions.ConnectionError:
        return "ERROR: Cannot connect to GDC. Is it running?"
    except requests.exceptions.Timeout:
        return "ERROR: Request timed out."
    except Exception as exc:
        return f"ERROR: {exc}"


def extract_json_block(text: str) -> str:
    """
    Pull a JSON blob out of a Gemini response (prefer fenced code blocks).
    """
    fence = re.search(r"```(?:json)?\s*(.*?)\s*```", text, flags=re.DOTALL | re.IGNORECASE)
    if fence:
        return fence.group(1).strip()
    return text.strip()


def request_plan(prompt: str, model: str) -> Dict[str, List[Dict[str, str]]]:
    if genai is None:
        raise RuntimeError("google-genai not installed. pip install google-genai")

    api_key = os.environ.get("GEMINI_API_KEY")
    if not api_key:
        raise RuntimeError("Set GEMINI_API_KEY environment variable.")

    client = genai.Client(api_key=api_key)
    sys.stderr.write(f"Calling Gemini model={model}...\\n")
    base_system = (
        "You generate executable GDC SQL only, returned as JSON with keys ddl and inserts; "
        "each array entry is an object {{\"sql\": \"...\"}}. "
        "No prose, no code fences, no keys other than ddl and inserts. "
        "GDC syntax rules (brief spec): "
        "- Show: SHOW DATABASES; SHOW TABLES. "
        "- Database: CREATE DATABASE <db>; switch: USE DATABASE <db>. "
        "- Table: CREATE TABLE <name> (<col1>, <col2>, ...) [SHARD HORIZONTAL (<col>-<value>:<node>,...)] "
        "or [SHARD VERTICAL (<col>:<node>,...)]. "
        "- Inserts: INSERT INTO <table> [(col list)] VALUES (v1, v2, ...)[, (v1b, v2b, ...)]. "
        "- Updates (horizontal): must include WHERE <shardcol>=<value>; (vertical): WHERE id=<value>. "
        "- Deletes (horizontal): require WHERE <shardcol>=<value>; (vertical): WHERE id=<value>. "
        "- No semicolons at end. "
        "- No types/constraints: do NOT emit SERIAL, INTEGER, VARCHAR, DATE, NUMERIC, PRIMARY KEY, FOREIGN KEY, UNIQUE, NOT NULL, "
        "DEFAULT, CHECK, REFERENCES, IF NOT EXISTS. Columns are bare identifiers only. "
        "- Sharding: use node ids s1,s2,s3. For region-based tables, shard on region_code with exact values north/central/south only: "
        "SHARD HORIZONTAL (region_code-north:s1, region_code-central:s2, region_code-south:s3). "
        "Tables to shard on region_code: ProtectedZone, SensorStation. Others stay unsharded. "
        "- When inserting into sharded tables, always include the shard column with one of the mapped values "
        "(north|central|south); do NOT use unmapped values. "
        "- Keep insert batches reasonable (<= 200 rows). "
        "Target schema to materialize (columns only, no types/constraints): "
        "CREATE TABLE Species (species_id, common_name, conservation_status, alert_priority) "
        "CREATE TABLE SpeciesLifeStage (lifestage_id, species_id, stage_name) "
        "CREATE TABLE TrophicLevel (trophic_id, species_id, trophic_level) "
        "CREATE TABLE HabitatPreference (habitat_pref_id, species_id, preferred_temp_range) "
        "CREATE TABLE WaterBody (waterbody_id, waterbody_name, waterbody_type) "
        "CREATE TABLE MarineEcoregion (ecoregion_id, ecoregion_name, ecosystem_type) "
        "CREATE TABLE ProtectedZone (zone_id, zone_name, geometry, region_code, buffer_distance_km, ecoregion_id) "
        "CREATE TABLE SensorStation (station_id, station_name, latitude, longitude, region_code, waterbody_id) "
        "CREATE TABLE SpeciesDetection (detection_id, station_id, species_id, detection_timestamp, estimated_count, confidence_score) "
        "CREATE TABLE EnvironmentalCondition (condition_id, station_id, water_temp_celsius, ph, salinity_ppt) "
        "CREATE TABLE Organization (org_id, org_name, org_type) "
        "CREATE TABLE Researcher (researcher_id, org_id, first_name, last_name) "
        "CREATE TABLE Vessel (vessel_id, mmsi, vessel_name, vessel_type, org_id) "
        "CREATE TABLE VesselPosition (position_id, mmsi, latitude, longitude, position_timestamp) "
        "CREATE TABLE Alert (alert_id, vessel_id, zone_id, alert_timestamp, alert_severity) "
        "CREATE TABLE FishingLicense (license_id, vessel_id, target_species, quota_kg) "
        "CREATE TABLE ComplianceLog (compliance_id, alert_id, vessel_id, action_taken) "
        "CREATE TABLE Survey (survey_id, survey_name, survey_type) "
        "CREATE TABLE MonitoringEvent (event_id, waterbody_id, event_date, sampling_method, survey_id) "
        "CREATE TABLE HistoricalObservation (observation_id, event_id, species_id, count, biomass_kg) "
        "CREATE TABLE TaggingRecord (tag_id, observation_id, tag_number, tagging_date) "
        "CREATE TABLE GeneticSample (sample_id, species_id, detection_id, collection_date) "
        "CREATE TABLE DataQuality (quality_id, validated_by, validation_status). "
        "Return only the JSON described above—no explanations."
    )
    full_prompt = base_system + "\\n\\nUser schema + rules:\\n" + prompt
    response = client.models.generate_content(model=model, contents=full_prompt)
    raw = response.text or ""
    plan_text = extract_json_block(raw)
    try:
        return json.loads(plan_text)
    except json.JSONDecodeError as exc:
        raise RuntimeError(f"Could not parse JSON plan: {exc}\\nResponse was:\\n{raw}")


def apply_commands(commands: List[Dict[str, str]], label: str, delay: float) -> None:
    if not commands:
        return
    print(f"Applying {label} commands: {len(commands)}")
    for idx, cmd in enumerate(commands, 1):
        sql = cmd.get("sql", "").strip().rstrip(";")
        if not sql:
            print(f"[{label} {idx}] skipped (empty sql)")
            continue
        result = execute_sql(sql)
        status = "OK" if not result.startswith("ERROR") else "FAIL"
        print(f"[{label} {idx}/{len(commands)}] {status}: {sql}")
        if status == "FAIL":
            print(f"  -> {result}")
        time.sleep(delay)


def main() -> None:
    parser = argparse.ArgumentParser(description="Create schema + rows in GDC using Gemini.")
    parser.add_argument("--schema-file", required=False, help="Optional path to prompt/schema text for Gemini.")
    parser.add_argument("--model", default=DEFAULT_MODEL, help="Gemini model name.")
    parser.add_argument("--username", default="api_user", help="GDC username.")
    parser.add_argument("--delay", type=float, default=DEFAULT_BATCH_DELAY_SEC, help="Delay between commands.")
    parser.add_argument("--plan-only", action="store_true", help="Only fetch plan, do not execute.")
    args = parser.parse_args()

    if args.schema_file:
        with open(args.schema_file, "r", encoding="utf-8") as fh:
            user_prompt = fh.read()
    else:
        user_prompt = ""

    plan = request_plan(user_prompt, args.model)
    ddl_cmds = plan.get("ddl", [])
    insert_cmds = plan.get("inserts", [])

    print(f"Plan received. DDL: {len(ddl_cmds)} commands, Inserts: {len(insert_cmds)} commands.")
    if args.plan_only:
        print(json.dumps(plan, indent=2))
        return

    apply_commands(ddl_cmds, "DDL", args.delay)
    apply_commands(insert_cmds, "INSERT", args.delay)
    print("Done.")


if __name__ == "__main__":
    main()

