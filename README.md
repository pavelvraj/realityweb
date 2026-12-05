# RealityWeb

RealityWeb is a Czech-first real-estate listing aggregator delivered as a Tomcat WAR. The first release establishes the React interface and the Java service foundation for authentication, PostgreSQL, source training, compliant collection and scheduled jobs.

## Requirements

- Java 21 and Maven 3.9+
- Node.js 24 LTS and npm 11
- PostgreSQL 14 or newer at runtime
- Tomcat 10.1.25 or newer at runtime
- Docker Engine with Docker Compose v2 for container deployment

The build requires network access to Maven Central and the npm registry unless all dependencies are already cached.

## Build and run

Run all scripts from PowerShell in the source checkout. Compilation, tests, package installation and generated files are restricted to `C:\Temp\RealityWeb-Build`.

```powershell
./scripts/test.ps1
./scripts/build.ps1
```

`build.ps1` produces a versioned WAR under `C:\Temp\RealityWeb-Build\artifacts`, validates the WAR's app resources and embedded version, and records its SHA-256. The WAR filename, embedded metadata, `VERSION`, and `frontend/package.json` always match after a successful build. Before a subsequent build, the script increments the patch version if it is still the version of the most recent WAR. So the first build after `0.1.3` creates WAR `0.1.4` and retains source version `0.1.4`; the next successful build creates `0.1.5`.

For local development, initialize an isolated runtime directory and key, start the Java backend in the Temp checkout, then start Vite in another terminal. Vite proxies `/api` to the backend on port 8080:

```powershell
./scripts/initialize-runtime.ps1
$env:REALITYWEB_DATA_DIR = 'C:\Temp\RealityWeb-Build\runtime\local'
$env:REALITYWEB_ENCRYPTION_KEY_FILE = 'C:\Temp\RealityWeb-Build\secrets\realityweb.key'
$env:REALITYWEB_COOKIE_SECURE = 'false'
cd C:\Temp\RealityWeb-Build\workspace
mvn spring-boot:run
```

In a second PowerShell window:

```powershell
cd C:\Temp\RealityWeb-Build\workspace\frontend
npm run dev
```

To run the WAR locally, build it first and configure `REALITYWEB_DATA_DIR`, `REALITYWEB_ENCRYPTION_KEY_FILE`, and (for plain HTTP) `REALITYWEB_COOKIE_SECURE=false` before starting it with Tomcat or `java -jar`.

## Docker

Run the app and PostgreSQL together in Docker. The scripts keep the database password and encryption key in the protected `C:\Temp\RealityWeb-Build\secrets\docker` directory; they are not stored in the checkout or sent to GitHub.

```powershell
./scripts/docker-up.ps1
```

Open `http://localhost:8080/realityweb/`. In the first-run wizard, use database host `db`, port `5432`, and database `realityweb`. The PostgreSQL administrator login is `realityweb` with the password you entered during Docker setup; the wizard creates the separate application login `realityweb_app` with the application password you choose. SMTP remains an external service configured in the wizard. The default port binding is loopback-only; put a TLS reverse proxy in front before exposing this container publicly.

To deploy the Docker image to another Linux Docker host with SSH access and sudo:

```powershell
./scripts/deploy-docker.ps1 -ServerHost 192.0.2.10 -SshUser deploy
```

The remote script transfers a versioned image and starts the Compose stack with persistent database/runtime volumes. It binds to `127.0.0.1:8080` by default, so configure the host's TLS reverse proxy separately. Existing remote database/key secrets are preserved and must match the protected local copies for upgrades.

## Deployment

Build the WAR with `scripts/build.ps1` first; this compiles in `C:\Temp\RealityWeb-Build` and keeps the WAR and source version aligned. `Deploy-Web.ps1` sends an already-built, matching artifact to a selected Tomcat host and atomically replaces the WAR in `webapps`. Tomcat auto-deploys it without a service restart. For example:

```powershell
./scripts/build.ps1
./Deploy-Web.ps1 -ServerHost 192.0.2.10 -SshUser deploy
```

Use the following form when selecting the context or Tomcat details explicitly:

```powershell
./Deploy-Web.ps1 -ServerHost 192.0.2.10 -SshUser deploy -ContextName realityweb
```

OMD-specific deployment, TLS, and PostgreSQL peer-provisioning helpers are local-only and excluded from Git. On this host the PostgreSQL helper uses SSH root plus the OS `postgres` account; it creates only the restricted app role and stores its generated password in the protected Temp secret directory. The web wizard never receives the SSH root password or a PostgreSQL administrator password. Generic deploys use SSH/SCP. Runtime secrets, PostgreSQL credentials, master keys and SMTP passwords are never committed. Configure public DNS before requesting a production certificate.

## GitHub

The canonical remote is `https://github.com/pavelvraj/realityweb`, with `main` as the only branch. `scripts/push-main.ps1` stages the current source checkout (including hand edits), checks staged secret files and common private-key blocks, then commits and pushes to `main`. Review the staged diff before running it.

## Collection policy

RealityWeb's collection engine reads only public pages, declares its user agent, checks `robots.txt`, applies per-origin request spacing, and refuses private-network targets. It does not disguise automation, rotate identities, bypass CAPTCHAs, or circumvent access controls. If a source blocks access, configure an authorized feed/API or stop collecting from that source.

See [architecture](docs/ARCHITECTURE.md), [deployment](docs/DEPLOYMENT.md), [security](docs/SECURITY.md), and [initial scope](docs/PROJECT-SCOPE.md).
