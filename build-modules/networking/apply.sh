#!/usr/bin/env bash
set -euo pipefail

ensure_defconfig_value() {
  local cfg="$1"
  local value="$2"
  local line="${cfg}=${value}"

  if grep -qxF "$line" "$DEFCONFIG"; then
    return 0
  fi

  if grep -Eq "^${cfg}=|^# ${cfg} is not set$" "$DEFCONFIG"; then
    sed -i -E "s|^${cfg}=.*|${line}|; s|^# ${cfg} is not set$|${line}|" "$DEFCONFIG"
  else
    echo "$line" >> "$DEFCONFIG"
  fi
}

echo " 添加IP SET & IPv6_NAT 支持"
ensure_defconfig_value CONFIG_IP_SET y
ensure_defconfig_value CONFIG_IP_SET_MAX 65534
ensure_defconfig_value CONFIG_IP_SET_BITMAP_IP y
ensure_defconfig_value CONFIG_IP_SET_BITMAP_IPMAC y
ensure_defconfig_value CONFIG_IP_SET_BITMAP_PORT y
ensure_defconfig_value CONFIG_IP_SET_HASH_IP y
ensure_defconfig_value CONFIG_IP_SET_HASH_IPMARK y
ensure_defconfig_value CONFIG_IP_SET_HASH_IPPORT y
ensure_defconfig_value CONFIG_IP_SET_HASH_IPPORTIP y
ensure_defconfig_value CONFIG_IP_SET_HASH_IPPORTNET y
ensure_defconfig_value CONFIG_IP_SET_HASH_IPMAC y
ensure_defconfig_value CONFIG_IP_SET_HASH_MAC y
ensure_defconfig_value CONFIG_IP_SET_HASH_NETPORTNET y
ensure_defconfig_value CONFIG_IP_SET_HASH_NET y
ensure_defconfig_value CONFIG_IP_SET_HASH_NETNET y
ensure_defconfig_value CONFIG_IP_SET_HASH_NETPORT y
ensure_defconfig_value CONFIG_IP_SET_HASH_NETIFACE y
ensure_defconfig_value CONFIG_IP_SET_LIST_SET y
ensure_defconfig_value CONFIG_NETFILTER_XT_MATCH_ADDRTYPE y
ensure_defconfig_value CONFIG_NETFILTER_XT_SET y
ensure_defconfig_value CONFIG_IP6_NF_NAT y
ensure_defconfig_value CONFIG_IP6_NF_TARGET_MASQUERADE y
if [ "${ABK_KERNEL_VERSION}" = "5.10" ]; then
  echo "应用 5.10 特殊配置 "
  sed -i 's/CONFIG_IP_SET_MAX/65534/g' net/netfilter/ipset/ip_set_core.c
fi

echo " 添加 TCP Congestion Control (BBR) 支持"
ensure_defconfig_value CONFIG_TCP_CONG_ADVANCED y
if [ -f net/ipv4/Kconfig ] && grep -q '^config TCP_CONG_BIC$' net/ipv4/Kconfig; then
  ensure_defconfig_value CONFIG_TCP_CONG_BIC y
fi
ensure_defconfig_value CONFIG_TCP_CONG_BBR y
ensure_defconfig_value CONFIG_TCP_CONG_CUBIC y
ensure_defconfig_value CONFIG_TCP_CONG_WESTWOOD y
ensure_defconfig_value CONFIG_TCP_CONG_HTCP y
ensure_defconfig_value CONFIG_DEFAULT_BBR y
ensure_defconfig_value CONFIG_DEFAULT_TCP_CONG '"bbr"'
ensure_defconfig_value CONFIG_NET_SCH_FQ y
ensure_defconfig_value CONFIG_NET_SCH_FQ_CODEL y

echo "✓ Networking配置完成"
