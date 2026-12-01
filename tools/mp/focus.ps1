# Brings a test client window to the front and parks the two windows side by side.
# Usage: .\focus.ps1 Alice   |   .\focus.ps1 Bob   |   .\focus.ps1 -Arrange
param([string]$Player, [switch]$Arrange)
Add-Type @"
using System; using System.Runtime.InteropServices;
public static class W {
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);
  [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr a, int x, int y, int cx, int cy, uint f);
  [DllImport("user32.dll")] public static extern void keybd_event(byte k, byte s, uint f, UIntPtr e);
}
"@
function Get-ClientWindow([string]$name) {
    $proc = Get-CimInstance Win32_Process -Filter "name='javaw.exe'" | Where-Object { $_.CommandLine -match "--username $name\b" }
    if (-not $proc) { return $null }
    return (Get-Process -Id $proc.ProcessId)
}
if ($Arrange) {
    $x = 0
    foreach ($n in "Alice", "Bob") {
        $p = Get-ClientWindow $n
        if ($p) { [W]::SetWindowPos($p.MainWindowHandle, [IntPtr]::Zero, $x, 0, 720, 470, 0x0040) | Out-Null }
        $x += 730
    }
}
if ($Player) {
    $p = Get-ClientWindow $Player
    if (-not $p) { throw "No client window for $Player" }
    [W]::ShowWindow($p.MainWindowHandle, 9) | Out-Null
    [W]::keybd_event(0x12, 0, 0, [UIntPtr]::Zero); [W]::keybd_event(0x12, 0, 2, [UIntPtr]::Zero)  # Alt tap lets us take focus
    [W]::SetForegroundWindow($p.MainWindowHandle) | Out-Null
    "$Player focused"
}
