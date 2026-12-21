param([Parameter(Mandatory=$true)][string]$Report)
$ErrorActionPreference = 'Stop'
$packages = @(Get-Content -LiteralPath $Report | ForEach-Object {
    if ($_ -match '\bFAILED\b') { throw "Unresolved release dependency" }
    if ($_ -match '--- ([\w.\-]+:[\w.\-]+):([^ ]+)(?: -> ([^ ]+))?') {
        $version = if ($Matches[3]) { $Matches[3] } else { $Matches[2] }
        "$($Matches[1])=$version"
    }
} | Sort-Object -Unique)
if (!$packages.Count) { throw 'Empty release dependency report' }
$queries = @($packages | ForEach-Object {
    $name,$version = $_.Split('=')
    @{package=@{name=$name;ecosystem='Maven'};version=$version}
})
$body = @{queries=$queries} | ConvertTo-Json -Depth 6 -Compress
$results = (Invoke-RestMethod -Uri 'https://api.osv.dev/v1/querybatch' -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 60).results
if ($results.Count -ne $packages.Count) { throw 'Incomplete OSV response' }
$findings = 0
for ($i=0; $i -lt $results.Count; $i++) {
    if ($results[$i].vulns) {
        Write-Warning "$($packages[$i]) $($results[$i].vulns.id)"
        $findings++
    }
}
if ($findings) { throw "$findings release dependencies need review" }
Write-Output "OSV returned no matches for $($packages.Count) Maven coordinates."
