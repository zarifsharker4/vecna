#!/data/data/com.termux/files/usr/bin/bash
# ==============================================================================
# VECNA Termux:Boot Setup
# Installs start-vecna into ~/.termux/boot/ to run Qwen automatically on boot.
# ==============================================================================

BOOT_DIR="$HOME/.termux/boot"
mkdir -p "$BOOT_DIR"

cat << 'EOF' > "$BOOT_DIR/start-vecna"
#!/data/data/com.termux/files/usr/bin/bash
termux-wake-lock
sleep 5
bash $HOME/start-vecna.sh
EOF

chmod +x "$BOOT_DIR/start-vecna"
cp start-vecna.sh "$HOME/start-vecna.sh"
chmod +x "$HOME/start-vecna.sh"

echo "[✓] Termux:Boot auto-start configured at $BOOT_DIR/start-vecna"
echo "[✓] To test run now: bash ~/start-vecna.sh"
