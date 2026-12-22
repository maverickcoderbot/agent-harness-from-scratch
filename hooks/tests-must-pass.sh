#!/usr/bin/env bash
# stop hook: the model wants to finish. Run the tests; if they fail, it isn't finished.
out=$(timeout 120 mvn -q test 2>&1)
if [ $? -ne 0 ]; then
  echo "mvn -q test fails right now, so the task is not done. Fix this before you finish:" >&2
  printf '%s\n' "$out" | grep -E "ERROR|FAIL|expected|cannot find|Tests run" | head -15 >&2
  exit 2
fi
exit 0
