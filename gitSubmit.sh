#!/usr/bin/env bash

git remote -v
read -rp "Continue? [y/N] " confirm
[[ "$confirm" == [yY] ]] || exit 0

git add .
read -rp "Commit message: " message
[[ -n "$message" ]] || { echo "Commit message cannot be empty."; exit 1; }

git commit -m "$message" || exit 1

read -rp "Push to remote? [y/N] " confirm
[[ "$confirm" == [yY] ]] && git push
