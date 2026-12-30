#!/bin/sh
# Prints an access token for the app, using the client id and secret in .env.
# Usage: TOKEN=$(./token.sh [app url])
set -eu
cd "$(dirname "$0")"
. ./.env
# The credentials go through stdin so that they do not show up in the process list.
printf 'user = "%s:%s"\n' "$INVOICE_CLIENT_ID" "$INVOICE_CLIENT_SECRET" |
	curl -fsS -K - -d grant_type=client_credentials -d "scope=invoices:read invoices:write" \
		"${1:-http://localhost:8080}/oauth2/token" |
	sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'
