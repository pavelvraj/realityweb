# Deployment

## OMD host

The root-level `Deploy-OMD.ps1` builds the current WAR in `C:\Temp\RealityWeb-Build` and deploys it to `realityweb.ohmydoc.eu` on `5.189.187.252`. Defaults are SSH `root:22` and Let's Encrypt contact `info@ohmydoc.eu`. Run `./Deploy-OMD.ps1` from the project root; pass parameters to override the domain, email, host or SSH settings.

Deployment asks for the SSH password once to upload the WAR and once to run the server-side install. The install script is streamed over that SSH connection, not copied as a separate file. It prepares the webroot ACME challenge and retries Certbot when a renewal task is already holding Certbot's lock. Tomcat auto-deploys the atomically replaced WAR in `/var/lib/tomcat10/webapps`; normal releases do not restart Tomcat, while first-time runtime configuration triggers one restart. The script keeps a prior-WAR backup and restores it if the health check fails. The OMD application remains in its dedicated `/realityweb` context and preserves the existing `ROOT` application.

## Alternate Tomcat host

Use `scripts/deploy-other.ps1` with an SSH-accessible Linux server. It backs up the existing WAR/context (default context: `/realityweb`), installs the artifact, changes ownership and restarts the selected Tomcat service. `-UseSudo` enables sudo for installation. This script does not configure DNS, a TLS certificate, reverse proxy, PostgreSQL, SMTP or application secrets.

## Docker host

`scripts/docker-up.ps1` builds the current WAR into a Tomcat 10.1/Java 21 image and runs it with a PostgreSQL container through `compose.yaml`. The default port is bound to `127.0.0.1:8080`; setup uses database host `db` and the password saved by `docker-init.ps1` in the protected Temp secret folder. Persistent Docker volumes hold the database and encrypted application configuration.

For a remote host, `scripts/deploy-docker.ps1` builds and transfers a versioned image over SSH, then deploys it with Compose. The target needs Docker Engine, the Compose plugin, and sudo access. It preserves existing secret files and rejects an upgrade if their local and remote keys/passwords differ. It leaves TLS and reverse-proxy configuration to the host administrator.

## Runtime setup

Keep `REALITYWEB_DATA_DIR` and `REALITYWEB_ENCRYPTION_KEY_FILE` outside the web root and repository. Grant access only to the Tomcat service identity. Set up PostgreSQL separately; the first-run wizard creates the application schema after testing connectivity. Configure SMTP in the wizard and require its test message to succeed before saving.

Use a TLS reverse proxy for public traffic. For an initial local trial, use `scripts/initialize-runtime.ps1` to create a local data directory and a random 256-bit key with restricted Windows ACLs, then run the WAR with those environment variables.
