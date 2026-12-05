#!/usr/bin/env bash
set -Eeuo pipefail

domain="$1"
war_file="$2"
cert_email="$3"
webapps="$4"
tomcat_service="$5"
if [[ -z "$webapps" ]]; then webapps="/var/lib/tomcat10/webapps"; fi
if [[ -z "$tomcat_service" ]]; then tomcat_service="tomcat10"; fi
trap 'rm -f -- "$war_file"' EXIT

if [[ ! "$domain" =~ ^[a-z0-9.-]+$ ]]; then
  echo "Invalid DNS name." >&2
  exit 2
fi
if [[ ! "$cert_email" =~ ^[^[:space:]@]+@[^[:space:]@]+\.[^[:space:]@]+$ ]]; then
  echo "Invalid Let's Encrypt contact address." >&2
  exit 2
fi
if [[ ! "$webapps" =~ ^/[A-Za-z0-9_./-]+$ ]]; then
  echo "Invalid Tomcat webapps path." >&2
  exit 2
fi
if [[ ! "$tomcat_service" =~ ^[A-Za-z0-9_.@-]+$ ]]; then
  echo "Invalid Tomcat service name." >&2
  exit 2
fi
if [[ ! -s "$war_file" ]]; then
  echo "WAR file is missing." >&2
  exit 2
fi
if ! systemctl is-active --quiet "$tomcat_service"; then
  echo "Tomcat service '$tomcat_service' is not active." >&2
  exit 3
fi

tomcat_version="$(dpkg-query -W -f='${Version}' tomcat10 2>/dev/null | cut -d- -f1 || true)"
tomcat_version_display="$tomcat_version"
if [[ -z "$tomcat_version_display" ]]; then tomcat_version_display="unknown"; fi
if [[ -z "$tomcat_version" ]] || [[ "$(printf '%s\n' 10.1.25 "$tomcat_version" | sort -V | head -n1)" != "10.1.25" ]]; then
  echo "Tomcat 10.1.25 or later is required; found '$tomcat_version_display'." >&2
  exit 3
fi

if ! command -v nginx >/dev/null || ! command -v certbot >/dev/null; then
  apt-get update
  apt-get install -y nginx certbot
fi

service_user="$(systemctl show -p User --value "$tomcat_service" 2>/dev/null || true)"
if [[ -z "$service_user" ]]; then service_user="tomcat"; fi
if ! id "$service_user" >/dev/null 2>&1; then
  echo "Could not identify the Tomcat service account." >&2
  exit 3
fi

install -d -o "$service_user" -g "$service_user" -m 0750 /var/lib/realityweb
install -d -o root -g "$service_user" -m 0750 /etc/realityweb
if [[ ! -s /etc/realityweb/realityweb.key ]]; then
  openssl rand -base64 32 > /etc/realityweb/realityweb.key
fi
chown root:"$service_user" /etc/realityweb/realityweb.key
chmod 0640 /etc/realityweb/realityweb.key

dropin_dir="/etc/systemd/system/$tomcat_service.service.d"
dropin="$dropin_dir/realityweb.conf"
install -d -m 0755 "$dropin_dir"
managed_dropin="$(printf '%s\n' '# realityweb-managed' '[Service]' 'Environment=REALITYWEB_DATA_DIR=/var/lib/realityweb' 'Environment=REALITYWEB_ENCRYPTION_KEY_FILE=/etc/realityweb/realityweb.key' 'Environment=REALITYWEB_COOKIE_SECURE=true')"
legacy_dropin="$(printf '%s\n' '[Service]' 'Environment=REALITYWEB_DATA_DIR=/var/lib/realityweb' 'Environment=REALITYWEB_ENCRYPTION_KEY_FILE=/etc/realityweb/realityweb.key' 'Environment=REALITYWEB_COOKIE_SECURE=true')"
if [[ -e "$dropin" ]]; then
  current_dropin="$(cat "$dropin")"
  if [[ "$current_dropin" != "$managed_dropin" && "$current_dropin" != "$legacy_dropin" ]]; then
    echo "Refusing to overwrite an unmanaged Tomcat service override." >&2
    exit 4
  fi
fi
runtime_restart_required=0
if [[ ! -e "$dropin" ]] || [[ "$(cat "$dropin")" != "$managed_dropin" ]]; then
  dropin_tmp="$(mktemp "$dropin_dir/.realityweb.XXXXXX")"
  printf '%s\n' "$managed_dropin" > "$dropin_tmp"
  chmod 0644 "$dropin_tmp"
  mv -f "$dropin_tmp" "$dropin"
  runtime_restart_required=1
fi
systemctl daemon-reload
tomcat_pid="$(systemctl show -p MainPID --value "$tomcat_service" 2>/dev/null || true)"
if [[ -z "$tomcat_pid" || "$tomcat_pid" == "0" || ! -r "/proc/$tomcat_pid/environ" ]] || ! tr '\0' '\n' < "/proc/$tomcat_pid/environ" 2>/dev/null | grep -Fxq 'REALITYWEB_DATA_DIR=/var/lib/realityweb'; then
  runtime_restart_required=1
fi

nginx_site="/etc/nginx/sites-available/realityweb-$domain.conf"
nginx_link="/etc/nginx/sites-enabled/realityweb-$domain.conf"
if [[ -e "$nginx_site" ]] && ! grep -q '^# realityweb-managed$' "$nginx_site"; then
  echo "Refusing to overwrite an unmanaged Nginx site file." >&2
  exit 4
fi
for enabled in /etc/nginx/sites-enabled/*; do
  [[ -e "$enabled" ]] || continue
  if [[ "$enabled" != "$nginx_link" ]] && grep -q "server_name.*$domain" "$enabled"; then
    echo "Another enabled Nginx site already uses $domain." >&2
    exit 4
  fi
done

acme_webroot="/var/www/letsencrypt"
install -d -o www-data -g www-data -m 0755 "$acme_webroot/.well-known/acme-challenge"
nginx_tmp="$(mktemp /etc/nginx/sites-available/.realityweb.XXXXXX)"
cat > "$nginx_tmp" <<NGINX
# realityweb-managed
server {
    listen 80;
    listen [::]:80;
    server_name $domain;
    client_max_body_size 2m;
    location ^~ /.well-known/acme-challenge/ {
        root $acme_webroot;
        default_type text/plain;
        try_files \$uri =404;
    }
    location / {
        proxy_pass http://127.0.0.1:8080/realityweb/;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_read_timeout 60s;
    }
}
NGINX
chmod 0644 "$nginx_tmp"
mv -f "$nginx_tmp" "$nginx_site"
ln -sfn "$nginx_site" "$nginx_link"
nginx -t
systemctl reload nginx

certbot_log="$(mktemp /tmp/realityweb-certbot.XXXXXX)"
certbot_ok=0
for attempt in $(seq 1 36); do
  certbot_status=0
  if certbot certonly --webroot -w "$acme_webroot" --non-interactive --agree-tos --email "$cert_email" --keep-until-expiring -d "$domain" >"$certbot_log" 2>&1; then
    certbot_ok=1
    cat "$certbot_log"
    break
  else
    certbot_status=$?
  fi
  if grep -Fq 'Another instance of Certbot is already running' "$certbot_log"; then
    echo "Certbot is busy with another certificate job (wait $attempt/36); retrying in 10 seconds."
    sleep 10
    continue
  fi
  cat "$certbot_log" >&2
  rm -f -- "$certbot_log"
  exit "$certbot_status"
done
if [[ "$certbot_ok" != "1" ]]; then
  cat "$certbot_log" >&2
  rm -f -- "$certbot_log"
  echo "Timed out waiting for the active Certbot job to finish." >&2
  exit 4
fi
rm -f -- "$certbot_log"

certificate_directory=""
for candidate in /etc/letsencrypt/live/*; do
  [[ -s "$candidate/fullchain.pem" && -s "$candidate/privkey.pem" ]] || continue
  if openssl x509 -in "$candidate/fullchain.pem" -noout -checkhost "$domain" >/dev/null 2>&1 &&
     openssl x509 -in "$candidate/fullchain.pem" -noout -checkend 3600 >/dev/null 2>&1; then
    certificate_directory="$candidate"
    break
  fi
done
if [[ -z "$certificate_directory" ]]; then
  echo "Certbot succeeded but no valid certificate for $domain was found." >&2
  exit 4
fi

nginx_tmp="$(mktemp /etc/nginx/sites-available/.realityweb.XXXXXX)"
cat > "$nginx_tmp" <<NGINX
# realityweb-managed
server {
    listen 80;
    listen [::]:80;
    server_name $domain;
    location ^~ /.well-known/acme-challenge/ {
        root $acme_webroot;
        default_type text/plain;
        try_files \$uri =404;
    }
    location / { return 301 https://\$host\$request_uri; }
}
server {
    listen 443 ssl;
    listen [::]:443 ssl;
    server_name $domain;
    ssl_certificate $certificate_directory/fullchain.pem;
    ssl_certificate_key $certificate_directory/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;
    client_max_body_size 2m;
    location / {
        proxy_pass http://127.0.0.1:8080/realityweb/;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_read_timeout 60s;
    }
}
NGINX
chmod 0644 "$nginx_tmp"
mv -f "$nginx_tmp" "$nginx_site"
nginx -t
systemctl reload nginx

install -d -o root -g root -m 0750 /var/backups/realityweb
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
app_war="$webapps/realityweb.war"
backup="/var/backups/realityweb/realityweb-$stamp.war"
had_previous=0
if [[ -s "$app_war" ]]; then
  cp -p "$app_war" "$backup"
  had_previous=1
fi
install -d -o "$service_user" -g "$service_user" -m 0755 "$webapps"
install -o "$service_user" -g "$service_user" -m 0644 "$war_file" "$app_war.new"
mv -f "$app_war.new" "$app_war"
if [[ "$runtime_restart_required" == "1" ]]; then
  echo "Restarting Tomcat once to load RealityWeb runtime settings."
  systemctl restart "$tomcat_service" || true
else
  echo "Tomcat will deploy the replaced WAR from its webapps directory."
fi

ready=0
for attempt in $(seq 1 60); do
  if curl --silent --show-error --fail --max-time 5 http://127.0.0.1:8080/realityweb/api/public/bootstrap/status >/dev/null; then
    ready=1
    break
  fi
  sleep 2
done
if [[ "$ready" != "1" ]]; then
  if [[ "$had_previous" == "1" ]]; then
    cp -p "$backup" "$app_war.rollback"
    chown "$service_user:$service_user" "$app_war.rollback"
    mv -f "$app_war.rollback" "$app_war"
  else
    rm -f -- "$app_war"
  fi
  if [[ "$runtime_restart_required" == "1" ]]; then systemctl restart "$tomcat_service" || true; fi
  echo "RealityWeb health check failed; the prior WAR was restored." >&2
  journalctl -u "$tomcat_service" -n 60 --no-pager >&2 || true
  exit 5
fi

curl --silent --show-error --fail --max-time 15 "https://$domain/api/public/bootstrap/status"
echo
echo "RealityWeb deployed at https://$domain"
