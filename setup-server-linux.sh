#!/usr/bin/env bash
set -euo pipefail

MC_VERSION="1.20.1"
FORGE_VERSION="47.4.10"
PACK_URL="https://raw.githubusercontent.com/Mikhailtops/frontline-modpack/main/pack.toml"
BOOTSTRAP_JAR="packwiz-installer-bootstrap.jar"
BOOTSTRAP_URL="https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar"
FORGE_INSTALLER="forge-${MC_VERSION}-${FORGE_VERSION}-installer.jar"
FORGE_URL="https://maven.minecraftforge.net/net/minecraftforge/forge/${MC_VERSION}-${FORGE_VERSION}/${FORGE_INSTALLER}"

echo "================================================================"
echo "  Frontline — Linux Server Setup (MC ${MC_VERSION} / Forge ${FORGE_VERSION})"
echo "================================================================"

SRV_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SRV_DIR"

# 1. Install Java 17 + tools if missing
if ! command -v java >/dev/null 2>&1 || ! java -version 2>&1 | grep -q 'version "17'; then
  echo "[1/6] Installing OpenJDK 17, curl, unzip, screen..."
  sudo apt-get update -y
  sudo apt-get install -y openjdk-17-jre-headless curl unzip screen
else
  echo "[1/6] Java 17 already installed."
fi

# 2. Packwiz bootstrap
if [[ ! -f "$BOOTSTRAP_JAR" ]]; then
  echo "[2/6] Downloading $BOOTSTRAP_JAR..."
  curl -fsSL "$BOOTSTRAP_URL" -o "$BOOTSTRAP_JAR"
else
  echo "[2/6] $BOOTSTRAP_JAR already exists."
fi

# 3. Forge server
if [[ ! -d "libraries/net/minecraftforge/forge/${MC_VERSION}-${FORGE_VERSION}" ]]; then
  echo "[3/6] Installing Forge ${MC_VERSION}-${FORGE_VERSION} (1-3 min)..."
  curl -fsSL "$FORGE_URL" -o "$FORGE_INSTALLER"
  java -jar "$FORGE_INSTALLER" --installServer
  rm -f "$FORGE_INSTALLER"
else
  echo "[3/6] Forge already installed."
fi

# 4. Sync modpack via Packwiz (-s server)
echo "[4/6] Syncing Frontline modpack (packwiz -s server)..."
java -jar "$BOOTSTRAP_JAR" -g -s server "$PACK_URL"

# 5. JVM args (always overwrite Forge's commented-out template if no -Xmx is set), EULA, server.properties
if [[ ! -f "user_jvm_args.txt" ]] || ! grep -q '^-Xmx' user_jvm_args.txt; then
  cat > user_jvm_args.txt <<'EOF'
-Xms8G
-Xmx12G
-XX:+UseG1GC
-XX:+ParallelRefProcEnabled
-XX:MaxGCPauseMillis=200
-XX:+UnlockExperimentalVMOptions
-XX:+DisableExplicitGC
-XX:+AlwaysPreTouch
-XX:G1NewSizePercent=30
-XX:G1MaxNewSizePercent=40
-XX:G1HeapRegionSize=8M
-XX:G1ReservePercent=20
-XX:G1HeapWastePercent=5
-XX:G1MixedGCCountTarget=4
-XX:InitiatingHeapOccupancyPercent=15
-XX:G1MixedGCLiveThresholdPercent=90
-XX:G1RSetUpdatingPauseTimePercent=5
-XX:SurvivorRatio=32
-XX:+PerfDisableSharedMem
-XX:MaxTenuringThreshold=1
EOF
fi

echo "eula=true" > eula.txt

if [[ ! -f "server.properties" ]]; then
  cat > server.properties <<'EOF'
online-mode=false
server-port=25565
enable-command-block=false
pvp=true
difficulty=normal
view-distance=10
simulation-distance=8
max-players=6
motd=Frontline - 3 Factions
EOF
fi

# 6. Create start-server.sh (with auto-sync + defaultconfigs -> world/serverconfig)
cat > start-server.sh <<EOF
#!/usr/bin/env bash
cd "\$(dirname "\$0")"

echo "[1/3] Syncing modpack from GitHub (packwiz -s server)..."
java -jar "$BOOTSTRAP_JAR" -g -s server "$PACK_URL" || echo "[WARN] Packwiz sync failed, continuing with local files."

echo "[2/3] Syncing missing defaultconfigs -> world/serverconfig..."
if [[ -d "defaultconfigs" && -d "world/serverconfig" ]]; then
  cp -rn defaultconfigs/* world/serverconfig/ || true
fi

echo "[3/3] Starting Forge server..."
exec bash ./run.sh nogui
EOF
chmod +x start-server.sh

echo ""
echo "================================================================"
echo "  DONE! Next steps:"
echo "  1. Upload Mattupolis world files into: ${SRV_DIR}/world/"
echo "  2. Start in background: screen -S frontline ./start-server.sh"
echo "     (Detach without stopping: Ctrl+A, then D)"
echo "     (Reattach later: screen -r frontline)"
echo "  3. Make sure TCP port 25565 is open in Google Cloud Firewall!"
echo "================================================================"
