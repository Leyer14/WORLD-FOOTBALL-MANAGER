#!/usr/bin/env python3
"""Import the current Premier League squad from the public official FPL endpoint."""
import argparse
import datetime as dt
import gzip
import json
import re
import sqlite3
import unicodedata
import urllib.request
from pathlib import Path

FPL_URL = "https://fantasy.premierleague.com/api/bootstrap-static/"
SEASON = "2026/27"

ALIASES = {
    "man city": "manchester city",
    "man utd": "manchester united",
    "spurs": "tottenham hotspur",
    "wolves": "wolverhampton wanderers",
    "brighton": "brighton and hove albion",
    "west ham united": "west ham",
    "wolverhampton wanderers": "wolverhampton",
    "newcastle united": "newcastle",
    "tottenham hotspur": "tottenham",
    "nottm forest": "nottingham forest",
    "nott m forest": "nottingham forest",
    "leeds": "leeds united",
    "bournemouth": "afc bournemouth",
}

def norm(value):
    value = unicodedata.normalize("NFKD", str(value or ""))
    value = "".join(ch for ch in value if not unicodedata.combining(ch)).lower()
    value = value.replace("&", " and ")
    value = re.sub(r"\b(football club|futbol club|f c|fc|afc|cf)\b", " ", value)
    value = re.sub(r"[^a-z0-9]+", " ", value)
    return " ".join(value.split())

def age_from_birth(value):
    if not value:
        return 23
    try:
        birth = dt.date.fromisoformat(value[:10])
        today = dt.date(2026, 12, 21)
        return max(16, min(45, today.year - birth.year - ((today.month, today.day) < (birth.month, birth.day))))
    except Exception:
        return 23

def position_for(element_type):
    return {1: "ВР", 2: "ЦЗ", 3: "ЦП", 4: "НП"}.get(int(element_type or 3), "ЦП")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--database-gzip", required=True)
    parser.add_argument("--output", required=True)
    args = parser.parse_args()

    request = urllib.request.Request(
        FPL_URL,
        headers={"User-Agent": "WORLD-FOOTBALL-MANAGER/1.0 (squad data import)", "Accept": "application/json"}
    )
    with urllib.request.urlopen(request, timeout=90) as response:
        data = json.load(response)

    teams_by_id = {int(t["id"]): t for t in data.get("teams", [])}
    with gzip.open(args.database_gzip, "rb") as source:
        import tempfile
        with tempfile.NamedTemporaryFile(suffix=".db") as tmp:
            tmp.write(source.read())
            tmp.flush()
            db = sqlite3.connect(tmp.name)
            db.row_factory = sqlite3.Row
            clubs = db.execute(
                "SELECT id,name,short_name,country_code FROM clubs WHERE country_code='EN'"
            ).fetchall()
            existing_players = db.execute(
                "SELECT name,position,age,rating,nationality FROM players"
            ).fetchall()
            db.close()

    existing_by_name = {}
    for player in existing_players:
        key = norm(player["name"])
        if key and key not in existing_by_name:
            existing_by_name[key] = player

    club_by_name = {}
    for club in clubs:
        for name in (club["name"], club["short_name"]):
            key = norm(name)
            if key:
                club_by_name[key] = club
    # Short names used by FPL are resolved to the full club name before matching.
    for short, full in ALIASES.items():
        key = norm(full)
        if key in club_by_name:
            club_by_name[norm(short)] = club_by_name[key]

    positions = {int(p["id"]): p["singular_name_short"] for p in data.get("element_types", [])}
    grouped = {}
    for item in data.get("elements", []):
        team = teams_by_id.get(int(item.get("team") or 0))
        if not team:
            continue
        team_name = team.get("name", "")
        key = norm(team_name)
        club = club_by_name.get(key)
        if not club:
            short_key = norm(team.get("short_name", ""))
            club = club_by_name.get(short_key)
        if not club:
            continue
        status = str(item.get("status", "a")).lower()
        if status == "n":
            continue
        name = " ".join(x for x in (item.get("first_name", ""), item.get("second_name", "")) if x).strip()
        if not name:
            name = item.get("web_name", "").strip()
        if not name:
            continue
        age = age_from_birth(item.get("birth_date"))
        cost = int(item.get("now_cost") or 50) / 10.0
        points = int(item.get("total_points") or 0)
        minutes = int(item.get("minutes") or 0)
        # A stable game rating derived from public season performance and market price.
        rating = max(48, min(94, round(54 + cost * 1.15 + min(points, 220) * 0.075 + min(minutes, 2500) / 700)))
        position = position_for(item.get("element_type"))
        group = grouped.setdefault(club["id"], {
            "clubName": club["name"],
            "sourceTitle": "Official Fantasy Premier League 2026/27 bootstrap-static",
            "sourceRevision": 0,
            "sourceClub": team_name,
            "players": []
        })
        player_id = f"fpl_{int(item['id'])}"
        if any(p["id"] == player_id for p in group["players"]):
            continue
        group["players"].append({
            "id": player_id,
            "name": name,
            "position": position,
            "age": age,
            "rating": rating,
            "nationality": str(item.get("nationality") or ""),
            "shirtNumber": int(item.get("squad_number") or 0)
        })

    valid = {club_id: group for club_id, group in grouped.items() if len(group["players"]) >= 18}
    matched_names = {group["sourceClub"] for group in valid.values()}
    all_team_names = {str(t.get("name", "")) for t in teams_by_id.values()}
    print("Matched FPL teams:", ", ".join(sorted(matched_names)))
    print("Unmatched FPL teams:", ", ".join(sorted(all_team_names - matched_names)))
    if len(valid) < len(teams_by_id):
        raise RuntimeError(
            f"Only {len(valid)} of {len(teams_by_id)} Premier League club squads matched; refusing incomplete import. "
            f"Check WFM club aliases and country membership."
        )

    payload = {
        "dataRelease": "Official Fantasy Premier League API",
        "season": SEASON,
        "generatedAt": dt.date(2026, 12, 21).isoformat(),
        "attribution": "Premier League player and club data from the public Fantasy Premier League bootstrap-static endpoint.",
        "clubs": valid
    }
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with gzip.open(output, "wt", encoding="utf-8", compresslevel=9) as target:
        json.dump(payload, target, ensure_ascii=False, separators=(",", ":"))
    print(f"Imported {len(valid)} Premier League clubs / {sum(len(x['players']) for x in valid.values())} players")
    print(f"Output: {output} ({output.stat().st_size} bytes)")

if __name__ == "__main__":
    main()
