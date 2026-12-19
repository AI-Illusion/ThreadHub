#!/bin/bash
set -eu
export MYSQL_PWD="$(cat /run/secrets/mysql-root)"
pass="$(cat /run/secrets/canal-db)"
mysql -uroot --protocol=socket "$MYSQL_DATABASE" <<SQL
SET SESSION sql_log_bin=0;
SOURCE /seed/schema.sql;
CREATE USER 'canal'@'%' IDENTIFIED WITH mysql_native_password BY '$pass';
GRANT SELECT ON \`${MYSQL_DATABASE}\`.* TO 'canal'@'%';
GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';
SQL
