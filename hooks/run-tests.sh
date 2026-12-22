#!/usr/bin/env bash
# post_tool hook (after edit_file / write_file): run the tests, and if they fail, tell the model right away.
out=$(timeout 120 mvn -q test 2>&1)
if [ $? -ne 0 ]; then
  echo "The tests fail after this edit (mvn -q test):" >&2
  printf '%s\n' "$out" | grep -E "ERROR|FAIL|expected|cannot find|Tests run" | head -15 >&2
  exit 2
fi
exit 0
