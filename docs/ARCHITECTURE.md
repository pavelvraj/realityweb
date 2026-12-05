# Architecture

## Runtime

- `frontend/` contains the React 19 and Vite 8 interface. A production Vite build is copied to Spring's `static/` classpath directory before Maven packages the WAR.
- `backend/` contains the Spring Boot 3.5 service. It runs in Tomcat 10.1 and exposes `/api` endpoints for setup, authentication, listings, administration and jobs.
- PostgreSQL stores users, sources, learned selectors, listing snapshots, job definitions and run history. The bootstrap flow applies `db/schema.sql` after database connectivity is confirmed.
- SMTP settings and the application encryption key stay in target-server runtime storage. SMTP is tested before first-run setup commits.
- Docker runs the same WAR in an isolated Tomcat 10.1/Java 21 image beside PostgreSQL. Named volumes hold database/runtime data; Docker secrets mount the database password and encryption key from protected files.

## Collection

An administrator defines a public source URL and CSS selectors. Diagnostics fetch a page and return a small preview for review. Active source definitions are read by the scheduler; results are upserted into PostgreSQL and user notifications search those saved results only. The crawler honors `robots.txt`, uses an identifiable user agent and applies origin-level delay. It refuses local/private address targets and does not attempt to bypass access controls.

## Versioning

`VERSION` is the release source of truth. The build injects it into Maven's build metadata and the frontend bundle, packages `realityweb-<version>.war`, verifies required assets, hashes the artifact, and advances the patch version for the next build only after all checks succeed.

## Build boundary

Scripts copy source into `C:\Temp\RealityWeb-Build` before dependency installation, compilation, tests or artifact generation. OneDrive contains only source, documentation and scripts. Local application runtime data and keys are also kept out of the repository.
