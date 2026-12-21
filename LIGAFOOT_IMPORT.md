# LigaFoot 2027 data import

The Android app can load the read-only SQLite catalogue from:

`app/src/main/assets/ligafoot.db.gz`

The database is generated from the user-supplied, author-authorized LigaFoot Manager 4.0.0 XAPK. It merges the base catalogue with the embedded 2027 data layer (revision 18, updated 2026-12-16).

## Imported catalogue

- 149 countries
- 4,939 clubs
- 137,405 player records
- 288 league/division lists
- 4,925 club-to-competition memberships
- 125,755 club-roster entries
- 1,719 stadium records
- 1,242 manager records
- 2,096 coach reference records
- 4,115 real-loan records
- 5,528 encoded youth-profile records

The database also preserves shirt-number data, foot/position metadata, player-rating source records, and update notes.

## Runtime integration

`LigaFootDatabase.kt` inflates the compressed asset into the app's private database directory and opens it read-only. If the asset is absent, WFM falls back to its original catalogue so debug builds remain launchable.

The player catalogue supplies club squads and the transfer/scouting search. Player values, wages, and contract terms are calculated by WFM because the source catalogue does not provide authoritative contract economics.

For source divisions with more than 40 teams, WFM deterministically divides the list into playable groups; the supplied catalogue does not provide regional group metadata for every such division.

## Required asset

Place the generated `LigaFoot-2027-WFM-Database.db.gz` file at `app/src/main/assets/ligafoot.db.gz`. The app build does not include the database until that binary asset is present.
