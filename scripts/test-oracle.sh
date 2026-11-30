#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
# Dedicated schema: never run destructive test cleanup against the application schema.
export DOCKER_HOST="${DOCKER_HOST:-unix://$HOME/.colima/clearledger/docker.sock}"
docker compose exec -T oracle sqlplus -s / as sysdba <<'SQL'
WHENEVER SQLERROR EXIT SQL.SQLCODE
ALTER SESSION SET CONTAINER=FREEPDB1;
DECLARE n NUMBER;
BEGIN
 SELECT COUNT(*) INTO n FROM dba_users WHERE username='CLEARLEDGER_TEST';
 IF n=0 THEN
  EXECUTE IMMEDIATE 'CREATE USER clearledger_test IDENTIFIED BY "LocalTestOnly42" QUOTA UNLIMITED ON USERS';
  EXECUTE IMMEDIATE 'GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE TO clearledger_test';
 END IF;
END;
/
EXIT
SQL
TEST_DB_URL='jdbc:oracle:thin:@localhost:1528/FREEPDB1' TEST_DB_USER=clearledger_test TEST_DB_PASSWORD=LocalTestOnly42 TEST_FLYWAY=true TEST_DDL_MODE=validate mvn -B -f backend/pom.xml test
