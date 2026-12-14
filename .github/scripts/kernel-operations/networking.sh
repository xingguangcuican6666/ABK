#!/usr/bin/env bash
if [ "$KERNEL_VERSION" = 5.10 ]; then
  sed -i 's/CONFIG_IP_SET_MAX/65534/g' net/netfilter/ipset/ip_set_core.c
fi
if grep -q '^config TCP_CONG_BIC$' net/ipv4/Kconfig; then
  echo CONFIG_TCP_CONG_BIC=y >> "$DEFCONFIG"
fi
