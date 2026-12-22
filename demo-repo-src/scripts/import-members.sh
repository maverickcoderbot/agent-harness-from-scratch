#!/usr/bin/env bash
# Interactive: asks before overwriting the member list.
read -r -p "Overwrite existing members? [y/N] " answer
if [ "$answer" = "y" ]; then echo "members overwritten"; else echo "cancelled"; fi
