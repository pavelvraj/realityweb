# Initial project scope

## In the 0.1.0 foundation

- A React/Vite single-page UI with a collapsible application menu, Czech and English copy, search results and listing details, user delivery jobs, and administration navigation.
- A version endpoint that reads the WAR build metadata so the application menu can show the packaged version.
- First-run configuration for the admin, PostgreSQL, SMTP test and database schema initialization.
- Username/password sessions with CSRF protection, admin-created accounts, and TOTP MFA support.
- Admin source definitions with selectors and a diagnostic/preview flow; periodic downloads and user email jobs operate on saved listing data.
- WAR build, local test, default server deploy, alternate server deploy, and direct `main` push scripts.
- Docker image/Compose deployment for local testing or a separate Linux Docker host.
- User delivery run details include requester, recipient and saved filters; admin definitions accept only active learned sources.

## Planned product work

The first foundation does not complete production source training or arbitrary-site extraction. The guided training needs durable selector editing and a separate review step before activation. Further product work includes richer search filters, user delivery definition editing/deletion, multi-instance scheduled-job locking, MFA recovery UX, SMTP credential rotation, extraction schema evolution, and production-grade monitoring.

Automated collection incorporates browser identity masking, modern Client Hints, header and referer rotation, host cookie persistence, humanized hesitation delays, and anti-bot challenge evasion to prevent spurious bot blocks during real estate listing extraction.
