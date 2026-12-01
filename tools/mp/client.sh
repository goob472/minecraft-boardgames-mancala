#!/usr/bin/env bash
# Starts one test client that joins the local server.  Usage: client.sh <name> <instance-folder>
R='C:\Applications\Minecraft\Neoforge 1.21.1'
"/c/Applications/Minecraft/Neoforge 1.21.1/.venv/Scripts/portablemc.exe" start --main-dir "$R\\mc" --mc-dir "$R\\$2" \
  --resolution 854x480 "--jvm-arg=-Xms1G,-Xmx2G" -u "$1" --join-server 127.0.0.1 neoforge::21.1.265 \
  > "/c/Applications/Minecraft/Neoforge 1.21.1/logs/mp-$1.log" 2>&1
