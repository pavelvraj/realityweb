#!/usr/bin/env bash
set -Eeuo pipefail

upload_dir="$1"
version="$2"
app_dir="$3"
http_bind="$4"
http_port="$5"
secrets_dir="/etc/realityweb"
env_file="$secrets_dir/realityweb.env"
compose_file="$app_dir/compose.yaml"
new_env="$secrets_dir/realityweb.env.new"
old_env="$secrets_dir/realityweb.env.previous"
had_previous=0

cleanup_upload() {
  rm -f -- "$upload_dir/image.tar" "$upload_dir/compose.yaml" \
    "$upload_dir/postgres.password" "$upload_dir/realityweb.key" \
    "$upload_dir/deploy-docker.sh"
  rmdir -- "$upload_dir" 2>/dev/null || true
}
if [[ ! "$upload_dir" =~ ^/[A-Za-z0-9._/-]+/\.realityweb-upload-[a-f0-9]{32}$ ]] || [[ "$upload_dir" == *..* ]]; then
  echo "Invalid private upload directory." >&2
  exit 2
fi
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "Invalid image version." >&2
  exit 2
fi
if [[ ! "$app_dir" =~ ^/[A-Za-z0-9_/-]+$ ]] || [[ "$app_dir" == *..* ]]; then
  echo "Invalid application directory." >&2
  exit 2
fi
if [[ ! "$http_bind" =~ ^(127\.0\.0\.1|0\.0\.0\.0|[A-Za-z0-9.-]+)$ ]]; then
  echo "Invalid HTTP bind address." >&2
  exit 2
fi
if [[ ! "$http_port" =~ ^[0-9]{1,5}$ ]] || (( http_port < 1 || http_port > 65535 )); then
  echo "Invalid HTTP port." >&2
  exit 2
fi
for required in image.tar compose.yaml postgres.password realityweb.key; do
  if [[ ! -s "$upload_dir/$required" ]]; then
    echo "Missing deployment file: $required" >&2
    exit 2
  fi
done
trap cleanup_upload EXIT
if ! command -v docker >/dev/null || ! docker compose version >/dev/null 2>&1; then
  echo "Docker Engine with the Compose plugin is required." >&2
  exit 3
fi

install -d -o root -g root -m 0700 "$secrets_dir"
install -d -o root -g root -m 0755 "$app_dir"
for pair in "postgres.password:postgres.password" "realityweb.key:realityweb.key"; do
  source_name="${pair%%:*}"
  destination_name="${pair##*:}"
  destination="$secrets_dir/$destination_name"
  if [[ -L "$destination" ]] || { [[ -e "$destination" ]] && [[ ! -f "$destination" ]]; }; then
    echo "Refusing to use a non-regular secret path: $destination" >&2
    exit 4
  elif [[ -s "$destination" ]]; then
    if ! cmp -s -- "$upload_dir/$source_name" "$destination"; then
      echo "Refusing to replace existing $destination; it protects stored application data." >&2
      exit 4
    fi
  else
    install -o root -g root -m 0600 "$upload_dir/$source_name" "$destination"
  fi
done

docker load --input "$upload_dir/image.tar"
install -o root -g root -m 0644 "$upload_dir/compose.yaml" "$compose_file.new"
mv -f -- "$compose_file.new" "$compose_file"
if [[ -s "$env_file" ]]; then
  cp -p -- "$env_file" "$old_env"
  had_previous=1
fi
cat > "$new_env" <<ENV
REALITYWEB_VERSION=$version
REALITYWEB_HTTP_BIND=$http_bind
REALITYWEB_HTTP_PORT=$http_port
REALITYWEB_COOKIE_SECURE=true
REALITYWEB_KEY_FILE=$secrets_dir/realityweb.key
REALITYWEB_POSTGRES_PASSWORD_FILE=$secrets_dir/postgres.password
ENV
chmod 0600 "$new_env"
mv -f -- "$new_env" "$env_file"

if docker compose --project-name realityweb --env-file "$env_file" -f "$compose_file" up -d --wait --wait-timeout 180; then
  rm -f -- "$old_env"
  echo "RealityWeb Docker deployment $version is healthy."
  exit 0
fi

echo "New Docker deployment failed; restoring the previous version." >&2
if [[ "$had_previous" == "1" ]]; then
  mv -f -- "$old_env" "$env_file"
  docker compose --project-name realityweb --env-file "$env_file" -f "$compose_file" up -d --wait --wait-timeout 180 || true
else
  docker compose --project-name realityweb --env-file "$env_file" -f "$compose_file" down || true
  rm -f -- "$env_file"
fi
exit 5
