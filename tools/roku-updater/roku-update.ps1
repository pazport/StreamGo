<#
Keeps the StreamGo channel on a Roku up to date, from a Windows PC on the same network.

Set it up once (PowerShell, in the folder with this file):
    powershell -ExecutionPolicy Bypass -File .\roku-update.ps1 -Roku 192.168.1.50 -Password yourpassword -Schedule

-Roku is the Roku's address (Settings > Network > About), -Password the developer mode password
you chose. -Schedule adds a Windows scheduled task that runs this every night at 04:00 (or
-At "02:30"), and as soon as the PC is next on if it was off then. It also runs once straight away.

Each run asks the Roku which version it has and GitHub for the latest release. Only if that's
newer does it download StreamGo-Roku.zip and install it, the same way the browser installer
does. A Roku that's off or unreachable is skipped until the next run. Runs are logged to
roku-update.log next to this file. To stop: Task Scheduler > "StreamGo Roku update" > Delete.
#>
param(
    [Parameter(Mandatory = $true)][string]$Roku,
    [Parameter(Mandatory = $true)][string]$Password,
    [string]$Repo = "pazport/StreamGo",
    [switch]$Schedule,
    [string]$At = "04:00"
)
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $PSCommandPath
$logFile = Join-Path $here "roku-update.log"
# curl.exe comes with Windows 10 and 11; elsewhere it's plain curl.
$curl = if (Get-Command curl.exe -ErrorAction SilentlyContinue) { "curl.exe" } else { "curl" }

function Log([string]$message) {
    $line = "{0} {1}" -f (Get-Date -Format "yyyy-MM-dd HH:mm"), $message
    Write-Output $line
    Add-Content -Path $logFile -Value $line
}

# "1.0.00031" and "1.0.31" both become 1000031, for comparing.
function VersionNumber([string]$v) {
    $p = @($v.Split(".")) + @("0", "0", "0")
    return [int]$p[0] * 1000000 + [int]$p[1] * 1000 + [int]$p[2]
}

if ($Schedule) {
    if ($Password.Contains('"')) { throw "Please choose a developer password without double quotes." }
    $arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$PSCommandPath`" -Roku $Roku -Password `"$Password`" -Repo $Repo"
    $action = New-ScheduledTaskAction -Execute "powershell.exe" -Argument $arguments
    $trigger = New-ScheduledTaskTrigger -Daily -At $At
    $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
    Register-ScheduledTask -TaskName "StreamGo Roku update" -Action $action -Trigger $trigger -Settings $settings -Force | Out-Null
    # The same task from before the app was renamed (FlixGoPlxy): replaced by the one above.
    Unregister-ScheduledTask -TaskName "FlixGoPlxy Roku update" -Confirm:$false -ErrorAction SilentlyContinue
    Log "Scheduled: checks every night at $At. Checking now as well."
}

$apps = & $curl -fsS -m 10 "http://${Roku}:8060/query/apps" 2>$null
if ($LASTEXITCODE -ne 0 -or -not $apps) {
    Log "Roku at $Roku isn't answering; trying again next time."
    exit 0
}
$installed = "0.0.0"
$dev = ([xml]($apps -join "")).apps.app | Where-Object { $_.id -eq "dev" } | Select-Object -First 1
if ($dev) { $installed = $dev.version }

$json = & $curl -fsSL -m 30 "https://github.com/$Repo/releases/latest/download/version.json"
if ($LASTEXITCODE -ne 0) { Log "Couldn't read the latest version from GitHub."; exit 1 }
$latest = ($json -join "" | ConvertFrom-Json).versionName

if ((VersionNumber $installed) -ge (VersionNumber $latest)) {
    Log "Up to date ($installed)."
    exit 0
}

Log "Updating $installed -> $latest"
$zip = Join-Path ([IO.Path]::GetTempPath()) "StreamGo-Roku-$latest.zip"
$body = "$zip.html"
& $curl -fsSL -m 300 -o $zip "https://github.com/$Repo/releases/latest/download/StreamGo-Roku.zip"
if ($LASTEXITCODE -ne 0) { Log "Couldn't download the Roku zip."; exit 1 }
$code = & $curl -sS -m 300 -o $body -w '%{http_code}' --digest -u "rokudev:$Password" `
    -F "mysubmit=Install" -F "archive=@$zip;type=application/zip" "http://$Roku/plugin_install"
$result = if (Test-Path $body) { Get-Content $body -Raw } else { "" }
Remove-Item $zip, $body -ErrorAction SilentlyContinue

if ($code -eq "401") {
    Log "The Roku refused the password. Check -Password."
    exit 1
}
if ($result -match "Install Success|Identical to previous") {
    # Installing opens the channel; go back to the Roku home screen.
    & $curl -fsS -m 10 -d '""' "http://${Roku}:8060/keypress/Home" 2>$null | Out-Null
    Log "Installed $latest."
    exit 0
}
Log ("The Roku didn't confirm the install (HTTP $code): " + (($result -replace "<[^>]*>", " ") -replace "\s+", " ").Trim())
exit 1
