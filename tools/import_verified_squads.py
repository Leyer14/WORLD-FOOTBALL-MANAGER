#!/usr/bin/env python3
"""Build a compact, source-attributed 2026/27 squad asset from OpenFootballBase."""
import argparse
import datetime as dt
import difflib
import gzip
import hashlib
import json
import re
import sqlite3
import tarfile
import tempfile
import unicodedata
from pathlib import Path

import duckdb

SEASON = "2026/27"
DATA_RELEASE = "OpenFootballBase Data 1.54.0"
CODE_TO_ISO = {
    "EN": "GB", "SC": "GB", "WA": "GB", "NI": "GB",
    "US": "US", "DE": "DE", "ES": "ES", "FR": "FR", "IT": "IT",
    "PT": "PT", "NL": "NL", "BE": "BE", "TR": "TR", "CH": "CH",
    "NO": "NO", "RU": "RU", "SA": "SA", "BR": "BR", "AR": "AR",
    "MX": "MX", "JP": "JP", "AU": "AU", "CN": "CN", "KR": "KR",
    "CO": "CO", "EC": "EC", "CL": "CL", "EG": "EG", "PE": "PE",
    "MA": "MA", "ZA": "ZA", "QA": "QA", "AE": "AE", "PY": "PY",
    "UY": "UY", "BO": "BO", "DZ": "DZ", "VN": "VN", "TN": "TN",
    "AT": "AT", "PL": "PL", "UA": "UA", "CZ": "CZ", "DK": "DK",
    "SE": "SE", "GR": "GR", "IE": "IE", "HR": "HR", "RS": "RS",
}
ALIASES = {
    "bayern munich": ["FC Bayern München", "FC Bayern Munich"],
    "paris saint germain": ["Paris Saint-Germain F.C.", "Paris Saint-Germain"],
    "atletico madrid": ["Atlético de Madrid", "Atlético Madrid"],
    "inter": ["Inter Milan", "FC Internazionale Milano"],
    "ac milan": ["A.C. Milan", "AC Milan"],
    "manchester city": ["Manchester City F.C."],
    "manchester united": ["Manchester United F.C."],
    "arsenal": ["Arsenal F.C."],
    "liverpool": ["Liverpool F.C."],
    "chelsea": ["Chelsea F.C."],
    "tottenham hotspur": ["Tottenham Hotspur F.C."],
    "barcelona": ["FC Barcelona"],
    "real madrid": ["Real Madrid CF"],
    "borussia dortmund": ["Borussia Dortmund"],
}

def norm(value):
    value = unicodedata.normalize("NFKD", str(value or ""))
    value = "".join(ch for ch in value if not unicodedata.combining(ch)).lower()
    value = value.replace("&", " and ")
    value = re.sub(r"\b(football club|futbol club|fussball club|soccer club)\b", " ", value)
    value = re.sub(r"\b(fc|cf|afc|ac|sc|sfc|cfc|f c|f c|s v|vfl|as|ss|ssc)\b", " ", value)
    value = re.sub(r"[^a-z0-9]+", " ", value)
    return " ".join(value.split())

def player_key(qid, name):
    if qid:
        return str(qid)
    return "name:" + norm(name)

def age_from_birth(birth):
    if not birth:
        return 23
    try:
        date = dt.date.fromisoformat(str(birth)[:10])
        today = dt.date(2026, 12, 21)
        return max(16, min(45, today.year - date.year - ((today.month, today.day) < (date.month, date.day))))
    except Exception:
        return 23

def position_for(raw, known):
    if known:
        return known
    value = str(raw or "").upper()
    return {"GK": "ВР", "DF": "ЦЗ", "MF": "ЦП", "FW": "НП"}.get(value, "ЦП")

def extract_archive(archive, target):
    target.mkdir(parents=True, exist_ok=True)
    with tarfile.open(archive, "r:gz") as tf:
        members = [m for m in tf.getmembers()
                   if (m.name.endswith(".parquet") and
                       ("/squad/" in "/" + m.name or "/club/" in "/" + m.name or "/birth/" in "/" + m.name))]
        if not members:
            raise RuntimeError("No squad/club/birth parquet files found in OpenFootballBase archive")
        tf.extractall(target, members=members, filter="data")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", required=True, help="Extracted OpenFootballBase release directory")
    parser.add_argument("--database-gzip", required=True, help="WFM SQLite database gzip asset")
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    source = Path(args.source)
    out_path = Path(args.output)
    squad_files = list(source.glob("**/squad/2026-27*.parquet")) + list(source.glob("**/squad/2026_27*.parquet"))
    club_files = list(source.glob("**/club/club*.parquet"))
    birth_files = list(source.glob("**/birth/birth*.parquet"))
    if not squad_files or not club_files:
        raise RuntimeError(f"Missing season/club parquet files (squad={len(squad_files)}, club={len(club_files)})")

    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        db_path = tmp / "wfm.db"
        with gzip.open(args.database_gzip, "rb") as src, open(db_path, "wb") as dst:
            dst.write(src.read())
        sql = sqlite3.connect(db_path)
        sql.row_factory = sqlite3.Row
        wfm_clubs = sql.execute("SELECT id,name,short_name,country_code FROM clubs").fetchall()
        wfm_players = sql.execute("SELECT name,position,age,rating,nationality,height_cm FROM players").fetchall()

        player_index = {}
        for p in wfm_players:
            k = norm(p["name"])
            if k and k not in player_index:
                player_index[k] = p

        iso_clubs = {}
        for c in wfm_clubs:
            iso = CODE_TO_ISO.get((c["country_code"] or "").upper(), (c["country_code"] or "").upper())
            iso_clubs.setdefault(iso, []).append(c)

        con = duckdb.connect()
        squad_glob = str(squad_files[0].parent / "2026-27*.parquet")
        # Use the actual path glob so the import follows the pinned release's fingerprinted file.
        squad_glob = str(squad_files[0].parent / "*.parquet")
        clubs_glob = str(club_files[0].parent / "*.parquet")
        con.execute(f"CREATE VIEW squads AS SELECT * FROM read_parquet('{squad_glob}', union_by_name=true)")
        con.execute(f"CREATE VIEW source_clubs AS SELECT * FROM read_parquet('{clubs_glob}', union_by_name=true)")
        season_value = con.execute("SELECT DISTINCT season FROM squads LIMIT 1").fetchone()[0]
        if str(season_value).replace("-", "/") not in (SEASON,):
            # Parquet path may contain only one season; validate the actual row values.
            if str(season_value).replace("/", "-") != "2026-27":
                raise RuntimeError(f"Unexpected season in source file: {season_value}")

        source_clubs = con.execute("""
            SELECT wikipedia_title, name_en, name_local, country_iso
            FROM source_clubs
            WHERE COALESCE(wikipedia_title,'') <> ''
        """).fetchall()
        squad_rows = con.execute("""
            SELECT season, competition, club, player, player_qid, shirt_number,
                   position, nationality, stint, confidence, source_title, source_revid
            FROM squads
            WHERE replace(season, '/', '-') = '2026-27'
              AND lower(COALESCE(confidence,'')) = 'attested'
              AND lower(COALESCE(stint,'')) <> 'left_mid'
              AND trim(COALESCE(player,'')) <> ''
        """).fetchall()
        if not squad_rows:
            raise RuntimeError("No attested 2026/27 squad rows found in source release")

        source_by_iso = {}
        for title, en, local, iso in source_clubs:
            if not iso:
                continue
            source_by_iso.setdefault(str(iso).upper(), []).append({
                "title": title, "names": [title, en, local],
                "norms": {norm(title), norm(en), norm(local)} - {""}
            })

        # Map only high-confidence club-name matches within the same country.
        mapping = {}
        used_source = set()
        for w in wfm_clubs:
            iso = CODE_TO_ISO.get((w["country_code"] or "").upper(), (w["country_code"] or "").upper())
            candidates = source_by_iso.get(iso, [])
            if not candidates:
                continue
            w_names = [w["name"], w["short_name"]]
            w_norms = {norm(x) for x in w_names if norm(x)}
            alias_names = ALIASES.get(norm(w["name"]), [])
            w_norms.update(norm(x) for x in alias_names)
            exact = [x for x in candidates if w_norms & x["norms"]]
            chosen = None
            if len(exact) == 1:
                chosen = exact[0]
            elif len(exact) > 1:
                continue
            else:
                scored = []
                for item in candidates:
                    score = max((difflib.SequenceMatcher(None, a, b).ratio()
                                 for a in w_norms for b in item["norms"]), default=0)
                    scored.append((score, item))
                scored.sort(key=lambda x: x[0], reverse=True)
                if scored and scored[0][0] >= 0.94 and (len(scored) == 1 or scored[0][0] - scored[1][0] >= 0.07):
                    chosen = scored[0][1]
            if chosen and chosen["title"] not in used_source:
                mapping[chosen["title"]] = w
                used_source.add(chosen["title"])

        # Optional birth-date lookup by Wikidata QID.
        birth_by_qid = {}
        if birth_files:
            birth_glob = str(birth_files[0].parent / "*.parquet")
            con.execute(f"CREATE VIEW births AS SELECT * FROM read_parquet('{birth_glob}', union_by_name=true)")
            birth_by_qid = {r[0]: r[1] for r in con.execute(
                "SELECT player_qid,birth_date FROM births WHERE precision=11"
            ).fetchall() if r[0] and r[1]}

        grouped = {}
        for row in squad_rows:
            _, competition, title, player, qid, shirt, pos, nationality, stint, confidence, source_title, source_revid = row
            wfm = mapping.get(title)
            if not wfm:
                continue
            club_id = wfm["id"]
            group = grouped.setdefault(club_id, {
                "clubName": wfm["name"], "sourceTitle": source_title or title,
                "sourceRevision": int(source_revid or 0), "sourceClub": title, "players": []
            })
            if source_title and not group["sourceTitle"]:
                group["sourceTitle"] = source_title
            key = player_key(qid, player)
            if any(p["id"] == key for p in group["players"]):
                continue
            known = player_index.get(norm(player))
            age = age_from_birth(birth_by_qid.get(qid)) if qid else (int(known["age"] or 23) if known else 23)
            rating = int(known["rating"] or 65) if known else 65
            position = position_for(pos, known["position"] if known else "")
            group["players"].append({
                "id": key, "name": player, "position": position,
                "age": age, "rating": max(35, min(98, rating)),
                "nationality": nationality or (known["nationality"] if known else ""),
                "shirtNumber": int(shirt or 0)
            })

        # A squad must look like a real first-team list, not a one-off name match.
        valid = {}
        for club_id, group in grouped.items():
            players = group["players"]
            if len(players) < 15:
                continue
            group["players"] = players[:55]
            valid[club_id] = group

        if not valid:
            raise RuntimeError("No WFM clubs matched authoritative squads; refusing to ship an empty/bad roster asset")

        payload = {
            "dataRelease": DATA_RELEASE,
            "season": SEASON,
            "generatedAt": dt.date(2026, 12, 21).isoformat(),
            "attribution": "Squad text: Wikipedia contributors (CC BY-SA 4.0); identities and birth data: Wikidata (CC0). Each club entry retains its source Wikipedia page and revision.",
            "clubs": valid
        }
        out_path.parent.mkdir(parents=True, exist_ok=True)
        with gzip.open(out_path, "wt", encoding="utf-8", compresslevel=9) as f:
            json.dump(payload, f, ensure_ascii=False, separators=(",", ":"))
        print(f"Imported {len(valid)} verified club squads / {sum(len(x['players']) for x in valid.values())} players")
        print(f"Unmatched WFM clubs: {len(wfm_clubs) - len(mapping)}; squads below 15 players omitted")
        print(f"Output: {out_path} ({out_path.stat().st_size} bytes)")
        con.close()
        sql.close()

if __name__ == "__main__":
    main()
