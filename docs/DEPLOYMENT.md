# Deployment

## OMD host

Build first with `scripts/build.ps1`. It compiles in `C:\Temp\RealityWeb-Build`, increments the patch version before the next build when needed, and leaves `VERSION`, `frontend/package.json`, the WAR filename, and embedded build metadata on the same version. `Deploy-Web.ps1` never compiles. It verifies the source/WAR version, then deploys to the supplied server over SSH. Use `-WarPath` to select an already-built matching WAR, or configure `-ServerHost`, `-SshUser`, `-TomcatWebapps`, `-ContextName`, `-TomcatService`, and `-TomcatUser` for the target.

The generic installer keeps a prior-WAR backup and atomically replaces the selected context's WAR; Tomcat handles deployment itself. It never restarts Tomcat and does not change Nginx, DNS, or Let's Encrypt configuration. It checks the local application health endpoint and restores the previous WAR if the new deployment does not become healthy.

This checkout also has ignored, local-only OMD helpers for WAR upload and TLS provisioning. They contain this host's defaults and are excluded from Git; use `Deploy-Web.ps1` for generic deployment from a fresh clone. Public DNS must resolve to a host before certificate issuance.

## Alternate Tomcat host

Use `Deploy-Web.ps1` with an SSH-accessible Linux server. It backs up the existing WAR/context (default context: `/realityweb`), installs the artifact, changes ownership, then lets Tomcat auto-deploy without restarting the service. `-UseSudo` enables sudo for installation. This script does not configure DNS, a TLS certificate, reverse proxy, PostgreSQL, SMTP or application secrets.

## Docker host

`scripts/docker-up.ps1` builds the current WAR into a Tomcat 10.1/Java 21 image and runs it with a PostgreSQL container through `compose.yaml`. The default port is bound to `127.0.0.1:8080`; setup uses database host `db` and the password saved by `docker-init.ps1` in the protected Temp secret folder. Persistent Docker volumes hold the database and encrypted application configuration.

For a remote host, `scripts/deploy-docker.ps1` builds and transfers a versioned image over SSH, then deploys it with Compose. The target needs Docker Engine, the Compose plugin, and sudo access. It preserves existing secret files and rejects an upgrade if their local and remote keys/passwords differ. It leaves TLS and reverse-proxy configuration to the host administrator.

## Runtime setup

Keep `REALITYWEB_DATA_DIR` and `REALITYWEB_ENCRYPTION_KEY_FILE` outside the web root and repository. Grant access only to the Tomcat service identity. The first-run wizard accepts a PostgreSQL administrator login, creates a restricted application login and database when absent, and applies the schema as the application login; administrator credentials are not saved. Configure SMTP in the wizard, choose no encryption, STARTTLS, or implicit TLS, and require its test message to succeed before saving.

Use a TLS reverse proxy for public traffic. For an initial local trial, use `scripts/initialize-runtime.ps1` to create a local data directory and a random 256-bit key with restricted Windows ACLs, then run the WAR with those environment variables.
