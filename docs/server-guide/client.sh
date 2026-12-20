#!/usr/bin/env bash
# Bash + curl + jq. Usage: bash client.sh list|model|chat|stream
set -euo pipefail
: "${TINYMODELS_BASE_URL:?Copy the base URL ending in /v1}"
: "${TINYMODELS_API_KEY:?Set the API key privately}"
base=${TINYMODELS_BASE_URL%/}
args=(curl --silent --show-error --fail --connect-timeout 8 --max-time 300
      --header "Authorization: Bearer $TINYMODELS_API_KEY")
# Do not follow redirects or decode a non-success response as model JSON/SSE.
request() {
  "${args[@]}" --include --suppress-connect-headers "$@" | {
    local protocol status rest line
    read -r protocol status rest || return 1
    if [[ ! "$status" =~ ^2[0-9][0-9]$ ]]; then echo "HTTP $status" >&2; return 1; fi
    while IFS= read -r line && [[ "$line" != $'\r' && -n "$line" ]]; do :; done
    cat
  }
}
action=${1:-list}
case "$action" in
  list) request "$base/models" | jq -r '.data[].id'; exit ;;
  model) request "$base/models/${TINYMODELS_MODEL:?Set the exact ID}" | jq .; exit ;;
  chat|stream) ;;
  *) echo 'Use list, model, chat or stream' >&2; exit 2 ;;
esac
stream=false; if [ "$action" = stream ]; then stream=true; fi
body=$(jq -nc --arg model "${TINYMODELS_MODEL:?Set the exact ID}" --argjson stream "$stream" \
  '{model:$model,stream:$stream,messages:[
    {role:"user",content:"Name a planet."},{role:"assistant",content:"Mars."},
    {role:"user",content:"Give one fact about it."}]}')
post=(request -N -H 'Content-Type: application/json' --data-binary "$body"
      "$base/chat/completions")
if [ "$action" = chat ]; then
  "${post[@]}" | jq -r '.choices[0].message.content'; exit
fi
# curl --fail returns nonzero for HTTP errors; Bash read joins split transport writes.
read_events() {
  local line part data='' done=false
  while IFS= read -r line; do
    line=${line%$'\r'}
    if [ -z "$line" ]; then
      [ -n "$data" ] || continue
      if [ "$data" = '[DONE]' ]; then done=true; break; fi
      jq -jr 'if .error then error(.error.message) else .choices[0].delta.content // "" end' <<< "$data" || return 1
      data=''
    elif [[ "$line" == data:* ]]; then
      part=${line#data:}; data+="${data:+$'\n'}${part# }"
    fi
  done
  if [ "$done" != true ]; then echo 'Stream closed before [DONE]' >&2; return 1; fi
  printf '\n'
}
"${post[@]}" | read_events
