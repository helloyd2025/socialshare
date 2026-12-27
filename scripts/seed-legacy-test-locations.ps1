#Requires -Version 7.0
# Explicitly for the disposable local development database. Never a production migration.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$backup = ".local/socialshare-pre-test-location-seed-$stamp.dump"
& docker exec socialshare-local-postgres-1 pg_dump -U socialshare_dev -d socialshare_dev -Fc -f /tmp/socialshare-pre-test-location-seed.dump
if ($LASTEXITCODE -ne 0) { throw 'Backup failed; no data changed.' }
& docker cp socialshare-local-postgres-1:/tmp/socialshare-pre-test-location-seed.dump $backup
if ($LASTEXITCODE -ne 0) { throw 'Backup copy failed; no data changed.' }
$sql = @"
BEGIN;
WITH changed AS (
 UPDATE saved_places SET handoff_visibility='PUBLIC',
 handoff_label=left(handoff_label,103)||' (테스트 지정)',
 handoff_address='서울특별시 중구 세종대로 110 (테스트 지정 위치)',
 handoff_lat=37.5662952,handoff_lon=126.9779451,is_active=true
 WHERE handoff_visibility='AREA'
 RETURNING id
)
SELECT json_build_object('changedIds',coalesce(json_agg(id),'[]'::json),'exactPoint',json_build_object('lat',37.5662952,'lon',126.9779451)) FROM changed;
COMMIT;
"@
$result = & docker exec socialshare-local-postgres-1 psql -qAt -v ON_ERROR_STOP=1 -U socialshare_dev -d socialshare_dev -c $sql
if ($LASTEXITCODE -ne 0) { throw 'Test location update failed.' }
$result | Set-Content -LiteralPath '.local/test-location-seed-result.json' -Encoding utf8
Write-Output "Backup: $backup"
Write-Output $result
