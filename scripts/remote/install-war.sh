#!/usr/bin/env bash
set -Eeuo pipefail

war_file="$1"
webapps="$2"
context_name="$3"
service_name="$4"
service_user="$5"
trap 'rm -f "$war_file" "$0"' EXIT

if [[ ! "$context_name" =~ ^[A-Za-z0-9_-]+$ ]]; then
  echo "Invalid Tomcat context name." >&2
  exit 2
fi
if [[ ! "$webapps" =~ ^/[A-Za-z0-9_./-]+$ ]]; then
  echo "Invalid Tomcat webapps path." >&2
  exit 2
fi
if [[ ! -s "$war_file" ]]; then
  echo "WAR file is missing." >&2
  exit 2
fi

install -d -o "$service_user" -g "$service_user" -m 0755 "$webapps"
target="$webapps/$context_name.war"
backup_dir="/var/backups/realityweb"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
install -d -o root -g root -m 0750 "$backup_dir"
had_previous=0
if [[ -s "$target" ]]; then
  cp -p "$target" "$backup_dir/$context_name-$stamp.war"
  had_previous=1
fi

install -o "$service_user" -g "$service_user" -m 0644 "$war_file" "$target.new"
systemctl stop "$service_name"
mv -f "$target.new" "$target"
systemctl start "$service_name"

context=""
if [[ "$context_name" != "ROOT" ]]; then context="/$context_name"; fi
ready=0
for attempt in $(seq 1 45); do
  if curl --silent --show-error --fail --max-time 5 "http://127.0.0.1:8080$context/api/public/bootstrap/status" >/dev/null; then
    ready=1
    break
  fi
  sleep 2
done
if [[ "$ready" != "1" ]]; then
  systemctl stop "$service_name" || true
  if [[ "$had_previous" == "1" ]]; then
    cp -p "$backup_dir/$context_name-$stamp.war" "$target"
  else
    rm -f "$target"
  fi
  systemctl start "$service_name" || true
  echo "Health check failed; the previous WAR was restored." >&2
  exit 5
fi
echo "WAR installed and health check passed for context $context_name."
