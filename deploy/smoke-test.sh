#!/usr/bin/env bash
# Checks a running deployment the way a browser reaches it:
#   ./smoke-test.sh [base URL] [user name of an administrator]
# The defaults are https://localhost and INITIAL_ADMIN_USERNAME. The password comes from
# INITIAL_ADMIN_PASSWORD; without it the script asks.
set -uo pipefail

base=${1:-https://localhost}
base=${base%/}
host=${base#https://}
user=${2:-${INITIAL_ADMIN_USERNAME:?pass the user name as the second argument}}
password=${INITIAL_ADMIN_PASSWORD:-}
if [[ -z $password ]]; then
  read -rsp "Password of $user: " password
  echo
fi

# Trust the certificate Nginx uses, because it may be self-signed
certificate=$(dirname "$0")/certs/server.pem
if [[ -f $certificate ]]; then
  export CURL_CA_BUNDLE=$certificate
fi

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
failed=0

# request <curl arguments>: sends a request with the cookies received so far, prints only what --write-out asks for
request() {
  curl --silent --show-error --max-time 10 --output /dev/null \
    --cookie "$tmp/cookies" --cookie-jar "$tmp/cookies" "$@"
}

# status <curl arguments>: prints the status code
status() {
  request --write-out '%{http_code}' "$@"
}

xsrf_token() {
  awk '$6 == "XSRF-TOKEN" { print $7 }' "$tmp/cookies"
}

# check <description> <actual> <expected>
check() {
  if [[ $2 == "$3" ]]; then
    echo "ok      $1"
  else
    echo "FAILED  $1: expected $3, got $2"
    failed=1
  fi
}

check "HTTP redirects to HTTPS" \
  "$(request --write-out '%{http_code} %{redirect_url}' "http://$host/login")" "301 $base/login"

for path in / /login; do
  check "$path serves the frontend" "$(curl -fsS --max-time 10 "$base$path" | grep -c '<div id="app">')" 1
done
script=$(curl -fsS --max-time 10 "$base/" | sed -n 's|.*src="\(/assets/[^"]*\.js\)".*|\1|p')
check "the script of the frontend" "$(status "$base${script:-/assets/}")" 200

check "the pages have a content security policy" \
  "$(curl -fsS --head --max-time 10 "$base/login" | grep -ic "^Content-Security-Policy: default-src 'self';")" 1

check "/actuator/health is not public" "$(status "$base/actuator/health")" 404
# Tomcat would read "..;" as "..", which Nginx does not
check "/actuator/health is not reachable through /api" \
  "$(status --path-as-is "$base/api/..;/actuator/health")" 400

check "/api/auth/me without login" \
  "$(request --write-out '%{http_code} %{content_type}' "$base/api/auth/me")" "401 application/problem+json"
# The backend sets this flag only if X-Forwarded-Proto tells it about HTTPS
check "XSRF-TOKEN cookie is Secure" "$(awk '$6 == "XSRF-TOKEN" { print $4 }' "$tmp/cookies")" TRUE

check "login" "$(printf '%s' "$password" | status --dump-header "$tmp/headers" \
  --header "X-XSRF-TOKEN: $(xsrf_token)" --data-urlencode "username=$user" --data-urlencode password@- \
  "$base/api/auth/login")" 200
session_attributes=$(grep -i '^Set-Cookie: JSESSIONID=' "$tmp/headers" | tr -d '\r' | cut -d ';' -f 2-)
for attribute in Secure HttpOnly SameSite=Lax; do
  check "session cookie is $attribute" "$(grep -o "$attribute" <<< "$session_attributes")" "$attribute"
done
check "/api/batches after login" "$(status "$base/api/batches")" 200
# Nginx lets larger requests through to the import only; the backend answers with an error that the page can show
head -c 3000000 /dev/zero > "$tmp/large.csv"
check "an import file of 3 MB is refused by the backend" "$(status --header "X-XSRF-TOKEN: $(xsrf_token)" \
  --form "file=@$tmp/large.csv" "$base/api/admin/imports/students")" 400
check "logout" "$(status --request POST --header "X-XSRF-TOKEN: $(xsrf_token)" "$base/api/auth/logout")" 204

# curl exits with 7 if the connection is refused and with 28 if there is no answer
curl --silent --output /dev/null --connect-timeout 5 --max-time 10 "http://$host:3306"
case $? in
  7 | 28) port=closed ;;
  *) port=open ;;
esac
check "MySQL port 3306" "$port" closed

exit "$failed"
