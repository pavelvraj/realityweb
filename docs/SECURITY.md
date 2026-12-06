# Security and access policy

- Never commit passwords, SMTP credentials, database credentials, encryption keys, private certificates or runtime configuration.
- Use BCrypt for account passwords. Store runtime configuration encrypted with AES-GCM using a 256-bit key held in a permission-restricted file outside the repository.
- Use session cookies marked HttpOnly and SameSite, require CSRF tokens for state-changing requests, and grant administration only to admin accounts.
- Create users through an admin-only endpoint; public registration is disabled.
- Restrict source URLs to public HTTP/HTTPS destinations and reject loopback, link-local, private and multicast addresses. Automated extraction employs realistic browser emulation profiles, client hints, cookie persistence, and humanized jitter delays to navigate public web pages safely without triggering automated bot blocks.
- Review the Git diff before publication. The push script blocks common secret filenames and private-key blocks, but it is a guardrail rather than a secret scanner.
- Restrict the runtime data and key directories to the service account. Back up PostgreSQL and encrypted runtime config together, and rotate the key through a planned migration.
