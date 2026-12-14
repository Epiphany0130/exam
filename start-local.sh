#!/bin/sh
set -eu
cd "$(dirname "$0")"
umask 077
if [ -z "${ADMIN_PASSWORD:-}" ] && [ -f data/admin-password.txt ]; then
  ADMIN_PASSWORD=$(cat data/admin-password.txt)
  export ADMIN_PASSWORD
fi
export SERVER_ADDRESS=127.0.0.1
export SPRING_CONFIG_ADDITIONAL_LOCATION=optional:file:./data/mimo.properties
exec java -jar target/passup-1.0.jar
