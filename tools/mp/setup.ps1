# Two-player test: builds a server world with the table, then starts the server and two clients
# (Alice and Bob) on this PC. Needs the NeoForge test environment in C:\Applications\Minecraft\Neoforge 1.21.1.
# Usage:  .\tools\mp\setup.ps1            (build world + start everything)
#         .\tools\mp\setup.ps1 -NoWorld   (keep the existing server world)
param([switch]$NoWorld)
$ROOT = "C:\Applications\Minecraft\Neoforge 1.21.1"
$jar = Resolve-Path "$PSScriptRoot\..\..\build\libs\mancala-1.0.0.jar"
$py = "$ROOT\.venv\Scripts\python.exe"
$world = "Mancala MP"

# Stop only the test clients and the test server (not other Java programs on this PC).
Get-CimInstance Win32_Process -Filter "name='javaw.exe' or name='java.exe'" |
    Where-Object { $_.CommandLine -like "*Neoforge 1.21.1*" } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
Start-Sleep 2
& "$ROOT\launch.ps1" -Mods $jar -NoLaunch

if (-not $NoWorld) {
    $cmds = @"
setblock 0 -60 4 minecraft:oak_planks
setblock 1 -60 4 minecraft:oak_planks
fill 0 -59 4 0 -59 4 mancala:mancala_board[facing=north,part=main]
fill 1 -59 4 1 -59 4 mancala:mancala_board[facing=north,part=side]
setblock 0 -60 5 mancala:spruce_chair[facing=north,shift=right,cushion=blue,linked=true]
setblock 0 -60 3 mancala:spruce_chair[facing=south,shift=left,cushion=red,linked=true]
"@
    $cmdFile = "$ROOT\worlds\mancala-mp.txt"
    Set-Content $cmdFile $cmds -Encoding ascii
    & $py -I "$ROOT\tools\make_world.py" --name $world --time day --commands-file $cmdFile --check "block 0 -59 4 mancala:mancala_board" | Select-Object -Last 1
    Remove-Item -Recurse -Force "$ROOT\server\$world" -ErrorAction SilentlyContinue
    Move-Item "$ROOT\instance\saves\$world" "$ROOT\server\$world"
}

# Server settings: survival so bets really take items, RCON for scripted commands.
$props = "$ROOT\server\server.properties"
$p = (Get-Content $props) | Where-Object { $_ -notmatch '^(level-name|gamemode|enable-rcon|rcon\.|online-mode|server-ip|spawn-protection|force-gamemode)' }
$p += "level-name=$world", "gamemode=survival", "force-gamemode=true", "enable-rcon=true", "rcon.password=mancala", "rcon.port=25575",
      "online-mode=false", "server-ip=127.0.0.1", "spawn-protection=0"
Set-Content $props $p -Encoding ascii

Start-Process java -ArgumentList "-Xmx2G", "@libraries/net/neoforged/neoforge/21.1.265/win_args.txt", "nogui" `
    -WorkingDirectory "$ROOT\server" -WindowStyle Hidden -RedirectStandardOutput "$ROOT\logs\mp-server.log"

# Second game folder for Bob (separate logs/options), sharing the installed game files.
$inst2 = "$ROOT\instance2"
New-Item -ItemType Directory -Force "$inst2\mods" | Out-Null
Get-ChildItem "$inst2\mods\*.jar" -ErrorAction SilentlyContinue | Remove-Item
Copy-Item $jar "$inst2\mods\"
Copy-Item "$ROOT\instance\options.txt" "$inst2\options.txt" -Force

# Wait for the server
for ($i = 0; $i -lt 120; $i++) {
    if ((Get-Content "$ROOT\logs\mp-server.log" -ErrorAction SilentlyContinue) -match 'Done \(') { break }
    Start-Sleep 2
}
Write-Host "Server ready"

# Clients must run from a shell that stays open (a detached launcher exits early):
#   bash tools/mp/client.sh Alice instance
#   bash tools/mp/client.sh Bob instance2
Write-Host "Now start the clients with tools/mp/client.sh (Alice instance, Bob instance2)"
