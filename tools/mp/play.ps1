# Plays a whole game through the two real clients: reads the board state over RCON, focuses the
# window of whoever's turn it is and presses a pit key (1-6) there. Checks marble totals each move.
param([int]$MaxMoves = 200, [string]$Board = "0 -59 4")
$py = "C:\Applications\Minecraft\Neoforge 1.21.1\.venv\Scripts\python.exe"
$rcon = "$PSScriptRoot\rcon.py"
Add-Type @"
using System; using System.Runtime.InteropServices;
public static class K { [DllImport("user32.dll")] public static extern void keybd_event(byte k, byte s, uint f, UIntPtr e); }
"@
function Get-State {
    $raw = (& $py -I $rcon "data get block $Board") -join " "
    $pits = [int[]](([regex]'Pits: \[I; ([^\]]+)\]').Match($raw).Groups[1].Value -split ',\s*')
    [pscustomobject]@{
        Pits = $pits
        Turn = [int]([regex]'Turn: (-?\d+)').Match($raw).Groups[1].Value
        Phase = ([regex]'Phase: "(\w+)"').Match($raw).Groups[1].Value
        Cursor = [int]([regex]'Cursor: (-?\d+)').Match($raw).Groups[1].Value
        Winner = [int]([regex]'Winner: (-?\d+)').Match($raw).Groups[1].Value
    }
}
$names = "Alice", "Bob"
$moves = 0
$rand = New-Object System.Random 7
while ($moves -lt $MaxMoves) {
    $s = Get-State
    $total = ($s.Pits | Measure-Object -Sum).Sum
    if ($s.Phase -ne "PLAYING") { break }
    if ($s.Cursor -ge 0) { Start-Sleep -Milliseconds 400; continue }   # still sowing
    $base = if ($s.Turn -eq 0) { 0 } else { 7 }
    $legal = @(0..5 | Where-Object { $s.Pits[$base + $_] -gt 0 })
    $pick = $legal[$rand.Next($legal.Count)]
    $key = $pick + 1                     # pit index as seen from that player's own seat
    & "$PSScriptRoot\focus.ps1" $names[$s.Turn] | Out-Null
    Start-Sleep -Milliseconds 300
    [K]::keybd_event([byte](0x30 + $key), 0, 0, [UIntPtr]::Zero); [K]::keybd_event([byte](0x30 + $key), 0, 2, [UIntPtr]::Zero)
    $moves++
    "move $moves : $($names[$s.Turn]) key $key (pit $($base + $pick), $($s.Pits[$base + $pick]) marbles)  total=$total  pits=$($s.Pits -join ',')"
    # wait until the move registers
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Milliseconds 300
        $n = Get-State
        if ($n.Cursor -ge 0 -or ($n.Pits -join ',') -ne ($s.Pits -join ',') -or $n.Phase -ne "PLAYING") { break }
    }
}
$s = Get-State
"END phase=$($s.Phase) winner=$($s.Winner) pits=$($s.Pits -join ',') total=$(($s.Pits | Measure-Object -Sum).Sum)"
