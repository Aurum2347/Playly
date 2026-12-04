#!/bin/sh
# Точка входа контейнера теста (root): каталог XDG_RUNTIME_DIR для пользователя tester,
# затем runner.py от его имени в собственной сессии D-Bus (single-instance, трей и MPRIS живут на ней)
set -eu
uid=$(id -u tester)
mkdir -p "/run/user/$uid" && chown tester "/run/user/$uid" && chmod 700 "/run/user/$uid"
chmod 777 /results 2>/dev/null || true
exec sudo -u tester -H env \
  PLAYLY_TEST_DISTRO="$PLAYLY_TEST_DISTRO" PLAYLY_TEST_PKG="$PLAYLY_TEST_PKG" PLAYLY_TEST_FILE="$PLAYLY_TEST_FILE" \
  PLAYLY_TEST_ALIVE="${PLAYLY_TEST_ALIVE:-15}" XDG_RUNTIME_DIR="/run/user/$uid" LANG=C.UTF-8 \
  PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
  dbus-run-session -- python3 -u /tmp/harness/runner.py
