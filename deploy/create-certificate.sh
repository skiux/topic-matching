#!/usr/bin/env bash
# Creates a self-signed certificate for Nginx in certs/:
#   ./create-certificate.sh <host name or IPv4 address>
set -euo pipefail

host=${1:?usage: ./create-certificate.sh <host name or IPv4 address>}
case $host in
  *[!0-9.]*) name=DNS:$host ;;
  *) name=IP:$host ;;
esac

cd "$(dirname "$0")"
if [[ -e certs/server.key ]]; then
  echo "certs/server.key exists; to replace the certificate remove it, run this script again" >&2
  echo "and restart Nginx: docker compose restart nginx" >&2
  exit 1
fi

mkdir -p certs
# localhost is included for smoke-test.sh. By default the certificate could sign others, which is dangerous
# once a browser trusts it.
openssl req -x509 -newkey rsa:2048 -nodes -days 730 -subj "/CN=$host" \
  -addext "subjectAltName=DNS:localhost,$name" -addext "basicConstraints=critical,CA:FALSE" \
  -keyout certs/server.key -out certs/server.pem
