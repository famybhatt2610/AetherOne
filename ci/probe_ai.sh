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
echo; echo "== Open-Meteo forecast (4 days)"
curl -s -m 20 -w "\nHTTP %{http_code}\n" "https://api.open-meteo.com/v1/forecast?latitude=19.07&longitude=72.88&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=4&timezone=auto" | head -c 600
echo; echo "== Wikipedia summary (en)"
curl -s -m 20 -A "AetherOne/4.0 (Android TV launcher)" -w "\nHTTP %{http_code}\n" "https://en.wikipedia.org/api/rest_v1/page/summary/A._P._J._Abdul_Kalam" | head -c 500
echo; echo "== Wikipedia search (hi)"
curl -s -m 20 -A "AetherOne/4.0 (Android TV launcher)" -w "\nHTTP %{http_code}\n" "https://hi.wikipedia.org/w/api.php?action=query&list=search&srsearch=%E0%A4%A4%E0%A4%BE%E0%A4%9C%20%E0%A4%AE%E0%A4%B9%E0%A4%B2&format=json&srlimit=1" | head -c 400
echo; echo "== DuckDuckGo instant answer"
curl -s -m 20 -w "\nHTTP %{http_code}\n" "https://api.duckduckgo.com/?q=speed+of+light&format=json&no_html=1&skip_disambig=1" | head -c 400
echo; echo "== Frankfurter currency (.dev then .app)"
curl -s -m 20 -w "\nHTTP %{http_code}\n" "https://api.frankfurter.dev/v1/latest?from=USD&to=INR,EUR" | head -c 300
echo; curl -s -m 20 -w "\nHTTP %{http_code}\n" "https://api.frankfurter.app/latest?from=USD&to=INR" | head -c 300
echo; echo "== GitHub latest release (updater)"
curl -s -m 20 -w "\nHTTP %{http_code}\n" "https://api.github.com/repos/famybhatt2610/AetherOne/releases/latest" | grep -E '"name"|HTTP' | head -5
echo; echo "== City from IP (first start)"
curl -s -m 20 -w "\nHTTP %{http_code}\n" "https://ipwho.is/?fields=success,city" | head -c 200
echo; curl -s -m 20 -w "\nHTTP %{http_code}\n" -A "AetherOne" "https://ipapi.co/json/" | head -c 300
