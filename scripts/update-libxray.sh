#!/usr/bin/env bash
set -euo pipefail

REPO="XTLS/libXray"
TOML_FILE="gradle/libs.versions.toml"

# Получаем последний релиз через GitHub API
LATEST_TAG=$(curl -fsSL "https://api.github.com/repos/${REPO}/releases/latest" \
  | grep -oP '"tag_name":\s*"\K[^"]+')

if [[ -z "${LATEST_TAG:-}" ]]; then
  echo "ERROR: не удалось получить последний тег ${REPO}" >&2
  exit 1
fi

# libXray использует CalVer v26.11.9 -> в TOML пишем 26.11.9
NEW_VERSION="${LATEST_TAG#v}"

CURRENT_VERSION=$(grep -oP 'libxray\s*=\s*"\K[^"]+' "${TOML_FILE}")

echo "Текущая версия libxray: ${CURRENT_VERSION}"
echo "Последняя версия:       ${NEW_VERSION}"

if [[ "${CURRENT_VERSION}" == "${NEW_VERSION}" ]]; then
  echo "Уже актуально."
  exit 0
fi

# Обновляем только строку libxray в [versions]
sed -i "s/libxray = \"${CURRENT_VERSION}\"/libxray = \"${NEW_VERSION}\"/" "${TOML_FILE}"

echo "Обновлено: ${CURRENT_VERSION} -> ${NEW_VERSION}"