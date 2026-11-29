#!/usr/bin/env bash
set -euo pipefail

fail() {
  printf 'Smoke test failed: %s\n' "$*" >&2
  exit 1
}

is_healthy() {
  local response
  response=$(curl --fail --silent --connect-timeout 2 --max-time 5 "$1") &&
    jq -e '.status == "UP"' <<<"$response" >/dev/null
}

# jq validates the JSON responses and extracts the asynchronous import job ID.
for dependency in curl jq; do
  command -v "$dependency" >/dev/null || fail "Install $dependency before running this script."
done

repo_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
csv_file="$repo_root/data/inventory_frame.csv"
frontend_url='http://localhost:3000'
readiness_url='http://localhost:8080/actuator/health/readiness'
frame_id=1234604983
[[ -r "$csv_file" ]] || fail "Cannot read $csv_file"

printf 'Waiting for backend readiness at %s\n' "$readiness_url"
deadline=$((SECONDS + 120))
until is_healthy "$readiness_url" && is_healthy "$frontend_url/api/health"; do
  (( SECONDS < deadline )) || fail 'Backend and nginx did not become ready within 120 seconds.'
  sleep 2
done
printf 'Backend and nginx are ready\n'

response_file=$(mktemp)
trap 'rm -f -- "$response_file"' EXIT
http_status=$(curl --silent --show-error --connect-timeout 3 --max-time 30 \
  --header 'X-User: Compose smoke test' \
  --form "file=@$csv_file;type=text/csv" \
  --output "$response_file" --write-out '%{http_code}' \
  "$frontend_url/api/imports") || fail 'CSV upload request failed.'
[[ "$http_status" == 202 ]] || fail "CSV upload returned HTTP $http_status (expected 202)."
job_id=$(jq -er '.id | select(type == "number" and . > 0)' "$response_file") ||
  fail 'CSV upload did not return an import job ID.'
printf 'Uploaded inventory_frame.csv through nginx (HTTP %s, job %s)\n' "$http_status" "$job_id"

deadline=$((SECONDS + 120))
while true; do
  report=$(curl --fail --silent --show-error --connect-timeout 3 --max-time 10 \
    "$frontend_url/api/imports/$job_id") || fail "Could not fetch import job $job_id."
  status=$(jq -er '.status' <<<"$report") || fail "Import job $job_id did not return a status."
  case "$status" in
    SUCCEEDED) break ;;
    PENDING|RUNNING) ;;
    *) fail "Import job $job_id ended with status $status." ;;
  esac
  (( SECONDS < deadline )) || fail "Import job $job_id did not finish within 120 seconds."
  sleep 1
done

jq -e '.totalRows > 0 and .invalidRows == 0' <<<"$report" >/dev/null ||
  fail "Import job $job_id did not report a successful set of rows."
jq -c '{id, status, totalRows, createdRows, updatedRows, unchangedRows, invalidRows, warningCount}' <<<"$report"

frame=$(curl --fail --silent --show-error --connect-timeout 3 --max-time 10 \
  "$frontend_url/api/frames/$frame_id") || fail "Could not fetch frame $frame_id."
jq -e --argjson frame_id "$frame_id" '.frameId == $frame_id' <<<"$frame" >/dev/null ||
  fail "Response did not contain frame $frame_id."
printf 'Fetched frame %s through nginx\n' "$frame_id"
jq -c '{frameId, status, version}' <<<"$frame"
printf 'Smoke test passed\n'
