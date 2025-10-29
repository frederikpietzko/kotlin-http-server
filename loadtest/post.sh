#!/usr/bin/env bash

bombardier \
  --connections=2000 \
  --method=POST \
  --header="Accept: application/json" \
  --header="Content-Type: application/json" \
  --body-file=./body.json \
  --requests=100000 \
  http://localhost:8080/testing

