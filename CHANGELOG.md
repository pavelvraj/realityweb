# Changelog

## 0.1.10 - Intelligent web training wizard and server-based listing deduplication
- Added intelligent automated DOM analysis and heuristics in diagnostics to discover cards, title, price, link, locality, area, rooms, image, and description selectors without manual HTML inspection.
- Implemented server-specific unique ID detection (from card attributes `data-id`, `id` and portal URL patterns) to reliably identify identical listings across crawl runs and update existing records instead of duplicating them.
- Added pagination pattern auto-detection (query `?page={page}` or path `/strana-{page}/`) and multi-page traversal during scheduled download jobs.
- Added search filter parameter auto-detection (city, max price, property type, offer type).
- Redesigned the extraction training modal into a wide split-screen view: visual extracted cards preview with server ID, thumbnail, and badges on the left; auto-populated, editable extraction parameters and configuration on the right.

## 0.1.9 - Automation masking and anti-bot evasion
- Added realistic desktop browser emulation profiles (Chrome, Firefox, Edge, Safari) with modern Client Hints (`sec-ch-ua`, `sec-ch-ua-platform`, `sec-ch-ua-mobile`), `Accept-Language`, and navigation headers.
- Implemented organic referer rotation (Seznam.cz, Google.cz, direct origin) and persistent host cookie jar across requests.
- Added humanized hesitation delays with randomized jitter and micro-pauses between requests to eliminate rhythmic bot signatures.
- Implemented automatic retry and backoff on anti-bot challenge responses (HTTP 403, 429, 503, Cloudflare/DDoS-Guard challenge signatures) with profile switching and cookie refresh.
- Added transparent HTTP and meta-refresh redirect following to ensure anti-bot challenge redirect cookies are captured properly.
- Added source-level configuration for automation masking, browser profile selection, and hesitation delay intervals in the admin training wizard, with prefilled selector retention.
- Hardened link and image selector extraction to support `<a>` wrapper cards, `data-src`, `data-original`, and `srcset` attributes.

## 0.1.8 - Reverse-proxy session cookies
- Scope the Tomcat session cookie to the domain root so browser API requests retain the session when Nginx proxies the site root to the `/realityweb` Tomcat context.

## 0.1.7 - First-run diagnostics and version visibility

- Return actionable first-run PostgreSQL, SMTP, administrator-creation, and encrypted-configuration errors while redacting submitted passwords.
- Preserve bootstrap error messages in API responses so the wizard displays the backend diagnostic instead of a generic failure.
- Show the API-reported build version in the first-run wizard.
- Make the isolated WAR build optionally skip test execution while still compiling the frontend and packaging the WAR.

## 0.1.6 - First-run setup without a database admin login

- Let the bootstrap wizard optionally create the restricted PostgreSQL application role and database when administrator credentials are available. When those fields are blank, it connects with a pre-provisioned application login and creates the schema.
- Use a separate `realityweb_app` default login so Docker's `realityweb` PostgreSQL administrator can create the application role.
- Added SMTP None, STARTTLS, and implicit TLS settings to setup and administration; the selected mode is used for test messages and scheduled mail.
- Reworked the setup completion review to use responsive summary cards without overlapping labels or values.
- Made both Tomcat deploy scripts rely on WAR auto-deployment without stopping or restarting Tomcat.
- Added generic root-level `Deploy-Web.ps1` for uploading a previously built, version-matched WAR; it leaves DNS, Nginx, and Certbot settings alone.
- Kept OMD host defaults in ignored local scripts so the shared GitHub source does not contain server-specific deploy helpers.

## 0.1.2 - OMD deployment workflow

- Added root-level `Deploy-OMD.ps1` to build outside OneDrive and deploy the resulting versioned WAR to `realityweb.ohmydoc.eu`.
- Reduced OMD deployment authentication to one WAR upload and one remote install step; the second step streams the installer over SSH instead of uploading another script.
- Let Tomcat auto-deploy regular WAR replacements without restarting the service; restart only when the RealityWeb runtime environment needs its first load.
- Reworked Let's Encrypt setup to use the webroot challenge and retry when another Certbot task holds its lock.
- Added health-checked rollback and updated deployment documentation.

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
