# Resizes the single-player test client (player Tester) and brings it to the front.
# Usage: .\window.ps1 [-Width 1600] [-Height 940]
param([int]$Width = 1600, [int]$Height = 940)
Add-Type @"
using System; using System.Runtime.InteropServices;
public static class WinPos { [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr a, int x, int y, int cx, int cy, uint f); }
"@
$p = Get-CimInstance Win32_Process -Filter "name='javaw.exe'" | Where-Object { $_.CommandLine -like "*Neoforge 1.21.1*" } | Select-Object -First 1
if (-not $p) { throw "No test client running" }
$h = (Get-Process -Id $p.ProcessId).MainWindowHandle
[WinPos]::SetWindowPos($h, [IntPtr]::Zero, 0, 0, $Width, $Height, 0x0040) | Out-Null
& "$PSScriptRoot\focus.ps1" Tester
