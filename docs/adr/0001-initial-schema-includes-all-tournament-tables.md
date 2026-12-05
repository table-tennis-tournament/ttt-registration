# Initial schema includes all tournament tables, not only the ones this app uses

The first Flyway migration (`V1__initial_schema.sql`) creates all 32 tables of the existing tournament database, although this application only reads and writes a handful of them (`player`, `club`, `type`, `typeperplayer`, `users`, `authorities`, …). Tables such as `matches`, `groupschedule` or `playgroups` belong to the tournament management software that historically shared this database. We keep the full schema so this database stays compatible with that software and it can be pointed at it later, instead of having to reconstruct the missing tables then.

## Considered Options

- **Only the tables this app uses**: smaller and clearer, but would make the database incompatible with the tournament management software. Adding the tables later means a migration that must match that software's schema exactly.

## Consequences

- Do not delete the unused tables as "dead schema" without first deciding that compatibility with the tournament management software is no longer needed (and superseding this ADR).
- Since V1 is applied in production, it must never be edited; schema changes go into new migrations (`V2__…`).
