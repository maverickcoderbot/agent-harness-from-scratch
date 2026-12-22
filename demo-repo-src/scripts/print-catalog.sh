#!/usr/bin/env bash
# Prints a fake shelf report: 50,000 lines.
for i in $(seq 1 50000); do echo "shelf $((i / 100)) slot $((i % 100)): ok"; done
