#!/usr/bin/env bash
cat >> "$DEFCONFIG_PATH" <<'EOF'
CONFIG_BBG=y
CONFIG_LSM="landlock,lockdown,yama,loadpin,safesetid,integrity,selinux,smack,tomoyo,apparmor,bpf,baseband_guard"
EOF
