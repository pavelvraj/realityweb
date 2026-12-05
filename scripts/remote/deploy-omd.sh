#!/usr/bin/env bash
set -Eeuo pipefail

domain="$1"
war_file="$2"
cert_email="$3"
webapps="$4"
tomcat_service="$5"
if [[ -z "$webapps" ]]; then webapps="/var/lib/tomcat10/webapps"; fi
if [[ -z "$tomcat_service" ]]; then tomcat_service="tomcat10"; fi
trap 'rm -f "$war_file" "$0"' EXIT

if [[ ! "$domain" =~ ^[a-z0-9.-]+$ ]]; then
  echo "Invalid DNS name." >&2
  exit 2
fi
if [[ ! "$cert_email" =~ ^[^[:space:]@]+@[^[:space:]@]+\.[^[:space:]@]+$ ]]; then
  echo "Invalid Let's Encrypt contact address." >&2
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

tomcat_version="$(dpkg-query -W -f='%{Version}' tomcat10 2>/dev/null | cut -d- -f1 || true)"
tomcat_version_display="$tomcat_version"
if [[ -z "$tomcat_version_display" ]]; then tomcat_version_display="unknown"; fi
if [[ -z "$tomcat_version" ]] || [[ "$(printf '%s\n' 10.1.25 "$tomcat_version" | sort -V | head -n1)" != "10.1.25" ]]; then
  echo "Tomcat 10.1.25 or later is required; found '$tomcat_version_display'." >&2
  exit 3
fi

if ! command -v nginx >/dev/null || ! command -v certbot >/dev/null; then
  apt-get update
  apt-get install -y nginx certbot python3-certbot-nginx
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

install -d -m 0755 "/etc/systemd/system/$tomcat_service.service.d"
cat > "/etc/systemd/system/$tomcat_service.service.d/realityweb.conf" <<SERVICE
[Service]
Environment=REALITYWEB_DATA_DIR=/var/lib/realityweb
Environment=REALITYWEB_ENCRYPTION_KEY_FILE=/etc/realityweb/realityweb.key
Environment=REALITYWEB_COOKIE_SECURE=true
SERVICE
systemctl daemon-reload

nginx_site="/etc/nginx/sites-available/realityweb-$domain.conf"
nginx_link="/etc/nginx/sites-enabled/realityweb-$domain.conf"
if [[ -e "$nginx_site" ]] && ! grep -q '# realityweb-managed' "$nginx_site"; then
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

cat > "$nginx_site" <<NGINX
# realityweb-managed
server {
    listen 80;
    server_name $domain;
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
ln -sfn "$nginx_site" "$nginx_link"
nginx -t
systemctl reload nginx

certbot --nginx --non-interactive --agree-tos --email "$cert_email" --redirect -d "$domain"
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
systemctl stop "$tomcat_service"
mv -f "$app_war.new" "$app_war"
systemctl start "$tomcat_service"

ready=0
for attempt in $(seq 1 60); do
  if curl --silent --show-error --fail --max-time 5 http://127.0.0.1:8080/realityweb/api/public/bootstrap/status >/dev/null; then
    ready=1
    break
  fi
  sleep 2
done
if [[ "$ready" != "1" ]]; then
  systemctl stop "$tomcat_service" || true
  if [[ "$had_previous" == "1" ]]; then
    cp -p "$backup" "$app_war"
  else
    rm -f "$app_war"
  fi
  systemctl start "$tomcat_service" || true
  echo "RealityWeb health check failed; the previous WAR was restored." >&2
  exit 5
fi

curl --silent --show-error --fail --max-time 15 "https://$domain/api/public/bootstrap/status"
echo
echo "RealityWeb deployed at https://$domain"
