#!/usr/bin/env bash
# Самоподписанная подпись сборки под macOS — чтобы связка ключей не спрашивала пароль на каждой.
#
# Откуда берётся вопрос: ключи провайдеров лежат в связке ключей macOS, а доступ к записи связка
# разрешает КОНКРЕТНОМУ приложению — по его подписи. Неподписанная сборка каждый раз выглядит новым
# приложением, поэтому «Разрешать всегда» действует ровно до следующей сборки, и за день владелец
# вводил пароль по три-четыре раза (18.09.2026).
#
# Самоподписанный сертификат делает подпись ПОСТОЯННОЙ: все наши сборки подписаны одним и тем же
# удостоверением, и разрешение, выданное однажды, продолжает действовать. К нотаризации Apple это
# отношения не имеет — она отдельная задача и стоит денег; здесь речь только о своей машине.
#
# Две команды:
#   ./vibe-plugins/tools/macSelfSign.sh identity          — создать удостоверение (один раз, спросит пароль)
#   ./vibe-plugins/tools/macSelfSign.sh sign <файл.dmg>   — подписать приложение внутри образа
set -euo pipefail
cd "$(dirname "$0")/../.."

IDENTITY="VibeIDEA Self-Signed"
KEY_DIR="$HOME/.vibeidea-signing"

say() { printf '%s\n' "$1"; }

have_identity() {
  security find-identity -v -p codesigning 2>/dev/null | grep -q "$IDENTITY"
}

create_identity() {
  if have_identity; then
    say "Удостоверение «${IDENTITY}» уже есть — создавать нечего."
    return 0
  fi
  mkdir -p "$KEY_DIR"
  chmod 700 "$KEY_DIR"
  local key="$KEY_DIR/vibeidea.key.pem"
  local cert="$KEY_DIR/vibeidea.cert.pem"
  local bundle="$KEY_DIR/vibeidea.p12"
  # Назначение сертификата обязано быть именно codeSigning: без этого расширения codesign
  # удостоверение не видит, а `security find-identity` показывает пустой список.
  openssl req -x509 -newkey rsa:2048 -nodes -days 3650 \
    -keyout "$key" -out "$cert" \
    -subj "/CN=$IDENTITY/O=VibeBrains" \
    -addext "basicConstraints=critical,CA:false" \
    -addext "keyUsage=critical,digitalSignature" \
    -addext "extendedKeyUsage=critical,codeSigning" >/dev/null 2>&1
  openssl pkcs12 -export -out "$bundle" -inkey "$key" -in "$cert" -name "$IDENTITY" -passout pass:vibeidea >/dev/null
  chmod 600 "$key" "$cert" "$bundle"
  say "Сертификат создан: $cert"
  say "Дальше macOS спросит пароль от связки ключей — дважды: на импорт и на доверие."
  security import "$bundle" -k "$HOME/Library/Keychains/login.keychain-db" -P vibeidea -T /usr/bin/codesign
  # Доверие ставится в ПОЛЬЗОВАТЕЛЬСКОМ домене (-r trustRoot без -d): админские права не нужны,
  # и сертификат действует только для этого пользователя — ровно то, что нужно своей машине.
  security add-trusted-cert -r trustRoot -k "$HOME/Library/Keychains/login.keychain-db" "$cert"
  if have_identity; then
    say "✓ Удостоверение «${IDENTITY}» готово. Теперь сборки подписываются им."
  else
    say "✖ Удостоверение не появилось в списке codesigning. Проверьте: security find-identity -v -p codesigning"
    exit 1
  fi
}

# Окружение для `.DS_Store`: библиотеки ds_store и mac_alias. Живёт в Caches — это скачанное,
# которое не жалко потерять и можно собрать заново одной командой.
LAYOUT_VENV="/Volumes/Storage/Caches/vibeidea-dmg/venv"

layout() {
  local mount="$1"
  if [ ! -x "$LAYOUT_VENV/bin/python3" ]; then
    say "  готовлю окружение для раскладки окна (один раз)"
    mkdir -p "$(dirname "$LAYOUT_VENV")"
    python3 -m venv "$LAYOUT_VENV" >/dev/null
    "$LAYOUT_VENV/bin/pip3" install --quiet "setuptools<72" >/dev/null
    "$LAYOUT_VENV/bin/pip3" install --quiet --no-build-isolation mac-alias==2.2.0 ds-store==1.3.0 >/dev/null
  fi
  local app
  app="$(find "$mount" -maxdepth 1 -name '*.app' -exec basename {} .app \; | head -1)"
  "$LAYOUT_VENV/bin/python3" vibe-plugins/tools/dmgLayout.py "$mount" "$app"
}

sign_dmg() {
  local dmg="${1:-}"
  [ -f "$dmg" ] || { say "✖ нет такого образа: $dmg"; exit 1; }
  have_identity || { say "✖ нет удостоверения «${IDENTITY}» — сперва: $0 identity"; exit 1; }

  local work mount rw
  work="$(mktemp -d)"
  rw="$work/rw.dmg"
  mount="$work/mnt"
  mkdir -p "$mount"



  # Образ приходит сжатым и только для чтения: подписать приложение внутри можно, только сделав
  # его записываемым. Пересобирать образ с нуля нельзя — вместе с ним пропало бы оформленное окно
  # установки (фон, раскладка иконок), которое строит сборка.
  say "  распаковываю образ"
  hdiutil convert "$dmg" -format UDRW -o "$rw" -quiet
  say "  подключаю"
  hdiutil attach "$rw" -mountpoint "$mount" -nobrowse -quiet
  local app
  app="$(find "$mount" -maxdepth 1 -name '*.app' | head -1)"
  if [ -z "$app" ]; then
    hdiutil detach "$mount" -quiet || true
    rm -rf "$work"
    say "✖ в образе нет приложения"
    exit 1
  fi
  say "  подписываю $(basename "$app") — это займёт минуту"
  # --deep: внутри лежат сотни своих бинарей (JBR, языковые серверы, отладчики), и подпись только
  # внешней обёртки macOS не примет. --force: у части вложенного уже есть чужая подпись.
  codesign --force --deep --timestamp=none --sign "$IDENTITY" "$app"
  codesign --verify --deep --strict "$app" >/dev/null 2>&1 || say "  ⚠ проверка подписи с --strict не прошла (для своей машины не критично)"
  # Раскладка окна пишется ПОСЛЕДНИМ действием — и пишется заново, а не возвращается из образа.
  # Причина: сборка платформы записывает её в середине своей работы, а том всё это время видим
  # Finder, и тот успевает заменить файл умолчаниями. Гонку не выиграть уговорами, поэтому ставим
  # своё после всех, кто мог помешать (владелец, 0.6.8: окно открылось простым списком файлов).
  layout "$mount"
  sync
  hdiutil detach "$mount" -quiet
  # Сжимать обратно ТЕМ ЖЕ способом, которым сжимала сборка: она кладёт `-format ULFO
  # -imagekey lzfse-level=9` (platform/build-scripts/tools/mac/scripts/makedmg.sh), а наш первый
  # вариант с UDZO раздул образ с 831 МБ до 966 — сто тридцать пять мегабайт на ровном месте,
  # и заметить это можно было только по размеру файла.
  say "  сжимаю обратно"
  local signed="$work/signed.dmg"
  hdiutil convert "$rw" -format ULFO -imagekey lzfse-level=9 -o "$signed" -quiet
  mv "$signed" "$dmg"
  rm -rf "$work"
  say "✓ образ подписан удостоверением «${IDENTITY}»: $dmg"
}

case "${1:-}" in
  identity) create_identity ;;
  sign) shift; sign_dmg "${1:-}" ;;
  *) say "использование: $0 identity | $0 sign <файл.dmg>"; exit 1 ;;
esac
