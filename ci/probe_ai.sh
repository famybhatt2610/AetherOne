#!/bin/bash
# Checks the free AI services from GitHub's network.
echo "== POST text.pollinations.ai/openai"
curl -s -m 40 -w "\nHTTP %{http_code}\n" -H 'content-type: application/json' \
  -d '{"model":"openai","referrer":"aether-one","messages":[{"role":"system","content":"Reply in one short sentence."},{"role":"user","content":"Say hello to a TV user."}]}' \
  https://text.pollinations.ai/openai | head -c 1500
echo; echo "== GET text.pollinations.ai"
curl -s -m 40 -w "\nHTTP %{http_code}\n" "https://text.pollinations.ai/Say%20hello%20in%20one%20sentence?model=openai&referrer=aether-one" | head -c 800
echo; echo "== GET image.pollinations.ai"
curl -s -m 90 -o /tmp/img.jpg -w "HTTP %{http_code} type=%{content_type} bytes=%{size_download}\n" \
  "https://image.pollinations.ai/prompt/neon%20tiger?width=512&height=512&nologo=true&model=flux&referrer=aether-one"
echo "== Open-Meteo"
curl -s -m 20 -w "\nHTTP %{http_code}\n" "https://geocoding-api.open-meteo.com/v1/search?count=1&name=Mumbai" | head -c 300
