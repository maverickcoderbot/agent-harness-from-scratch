#!/usr/bin/env bash
# pre_tool hook: refuse edits to protected files. The event arrives as JSON on stdin.
# Exit 2 = block; what we print on stderr goes back to the model as the reason.
input=$(cat)
if printf '%s' "$input" | grep -q '"path":"[^"]*library\.properties"'; then
  echo "library.properties holds production settings: changing it needs approval from the library board." >&2
  echo "Do not edit it. Make the change in code if you can, and tell the user what should change in the file." >&2
  exit 2
fi
exit 0
