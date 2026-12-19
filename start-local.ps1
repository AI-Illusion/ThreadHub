$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
docker compose config -q
if ($LASTEXITCODE) { throw 'Check compose.yaml and local secret files.' }
docker compose up -d --wait --wait-timeout 240 mysql redis kafka elasticsearch canal
if ($LASTEXITCODE) { throw 'Check Docker Desktop and docker compose ps -a.' }
docker compose exec -T elasticsearch bash -ec 'curl -fsS localhost:9200/${CONTENT_INDEX} >/dev/null 2>&1 || curl -fsS -X PUT -H "Content-Type: application/json" localhost:9200/${CONTENT_INDEX} --data-binary @/opt/threadhub-mapping.json'
if ($LASTEXITCODE) { throw 'Check Elasticsearch.' }
docker compose up -d --wait --wait-timeout 240 backend frontend
if ($LASTEXITCODE) { throw 'Check docker compose logs backend frontend.' }
$feed = Invoke-RestMethod 'http://127.0.0.1:5178/api/v1/knowposts/feed?page=1&size=20' -TimeoutSec 20
Write-Host "ThreadHub: http://127.0.0.1:5178/ - $($feed.items.Count) articles on page 1"
docker compose ps --format "{{.Service}} {{.Status}}"
