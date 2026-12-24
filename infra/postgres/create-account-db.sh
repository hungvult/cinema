#!/bin/sh
# Runs once, when the data volume is empty. The service gets its own role, so
# that a stolen password or an SQL injection does not give superuser rights.
set -eu

psql -v ON_ERROR_STOP=1 -v password="$ACCOUNT_DB_PASSWORD" \
	--username "$POSTGRES_USER" --dbname postgres <<'SQL'
CREATE ROLE cinema_account LOGIN PASSWORD :'password';
CREATE DATABASE cinema_account OWNER cinema_account;
REVOKE CONNECT ON DATABASE cinema_account FROM PUBLIC;
SQL
