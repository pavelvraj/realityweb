# Changelog

## 0.1.1 - Foundation hardening

- Fixed the Maven source/resource layout for the backend and made Windows Maven/Node use the system certificate stores during dependency retrieval.
- Added IPv4/IPv6 private and reserved-address rejection, HTTP(S)-only extracted links, saved listing descriptions, and active-source validation for scheduled jobs.
- Added requester, destination and filter context to administrator user-run details; restricted download definitions to trained sources.
- Kept OMD deployment in its own `/realityweb` context and left the existing Tomcat `ROOT` application untouched.
- Updated Vite and Vitest to patched releases and made each isolated build start with a clean Temp workspace.
- Added a Tomcat/PostgreSQL Docker Compose stack, protected runtime-secret initialization, local container startup, and SSH image deployment to another Docker host.

## 0.1.0 - Initial project foundation

- Added the React/Vite Czech and English application shell, responsive sidebar, search and listing details, user delivery jobs, administration panels, and first-run setup screens.
- Added a Spring Boot WAR foundation for PostgreSQL bootstrap, user access, password hashing, session/CSRF checks, TOTP MFA, learned sources, compliant extraction, and scheduled delivery/download jobs.
- Added isolated build/test, local runtime, generic deployment, OMD deployment, and main-only GitHub publishing scripts.
- Added a browser favicon and initial architecture, security, and deployment documentation.
