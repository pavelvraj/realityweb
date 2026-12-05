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

`build.ps1` produces a versioned WAR under `C:\Temp\RealityWeb-Build\artifacts`, validates the WAR's app resources and embedded version, records its SHA-256, then increments the patch version in `VERSION` and `frontend/package.json` for the next build. A successful build of `0.1.0` therefore produces `realityweb-0.1.0.war` and advances source to `0.1.1`.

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

Open `http://localhost:8080/realityweb/`. In the first-run wizard, use database host `db`, port `5432`, database and username `realityweb`, and the PostgreSQL password you entered on first setup. SMTP remains an external service configured in the wizard. The default port binding is loopback-only; put a TLS reverse proxy in front before exposing this container publicly.

To deploy the Docker image to another Linux Docker host with SSH access and sudo:

```powershell
./scripts/deploy-docker.ps1 -ServerHost 192.0.2.10 -SshUser deploy
```

The remote script transfers a versioned image and starts the Compose stack with persistent database/runtime volumes. It binds to `127.0.0.1:8080` by default, so configure the host's TLS reverse proxy separately. Existing remote database/key secrets are preserved and must match the protected local copies for upgrades.

## Deployment

The default server script connects to `root@5.189.187.252:22` (matching the OMD deployment), publishes `realityweb.ohmydoc.eu`, checks DNS and installs a Let's Encrypt certificate through Certbot/Nginx. It deploys to the dedicated `/realityweb` Tomcat context so it leaves the server's `ROOT` application in place. Supply the certificate contact email; pass `-RootDomain` only to override `ohmydoc.eu`:

```powershell
./scripts/deploy-omd.ps1 -LetsEncryptEmail admin@example.cz
```

For a separate Linux Tomcat server, use:

```powershell
./scripts/deploy-other.ps1 -ServerHost 192.0.2.10 -SshUser deploy -ContextName realityweb
```

Deployment uses SSH/SCP and the account's existing key-based access. Runtime secrets, PostgreSQL credentials, master keys and SMTP passwords are configured on the target server and are never committed. Configure the target URL in DNS before requesting the production certificate.

## GitHub

The canonical remote is `https://github.com/pavelvraj/realityweb`, with `main` as the only branch. `scripts/push-main.ps1` stages the current source checkout (including hand edits), checks staged secret files and common private-key blocks, then commits and pushes to `main`. Review the staged diff before running it.

## Collection policy

RealityWeb's collection engine reads only public pages, declares its user agent, checks `robots.txt`, applies per-origin request spacing, and refuses private-network targets. It does not disguise automation, rotate identities, bypass CAPTCHAs, or circumvent access controls. If a source blocks access, configure an authorized feed/API or stop collecting from that source.

See [architecture](docs/ARCHITECTURE.md), [deployment](docs/DEPLOYMENT.md), [security](docs/SECURITY.md), and [initial scope](docs/PROJECT-SCOPE.md).
