#!/usr/bin/env bash
# Сборка OfficeFormatter.oxt под Linux.
# Ищет juh.jar/jurt.jar/ridl.jar/unoil.jar в типичных местах,
# компилирует Java-классы, собирает jar и упаковывает .oxt.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

NEEDED_JARS=(juh.jar jurt.jar ridl.jar unoil.jar)
SEARCH_ROOTS=(
    /usr/lib/libreoffice
    /usr/lib64/libreoffice
    /opt
    /usr/lib/openoffice
)

echo "Ищу jar-файлы UNO SDK..."
CP=""
for jar in "${NEEDED_JARS[@]}"; do
    found=""
    for root in "${SEARCH_ROOTS[@]}"; do
        if [ -d "$root" ]; then
            candidate="$(find "$root" -name "$jar" -print -quit 2>/dev/null || true)"
            if [ -n "$candidate" ]; then
                found="$candidate"
                break
            fi
        fi
    done
    if [ -z "$found" ]; then
        echo "Не найден $jar автоматически."
        read -rp "Укажите полный путь к $jar вручную: " found
        if [ ! -f "$found" ]; then
            echo "Файл не найден: $found" >&2
            exit 1
        fi
    fi
    echo "  $jar -> $found"
    if [ -z "$CP" ]; then
        CP="$found"
    else
        CP="$CP:$found"
    fi
done

echo
echo "Компилирую Java-классы..."
rm -rf build
mkdir -p build
find src -name '*.java' > build/sources.txt
# --release 21: the extension targets the Java 21 runtime configured for LibreOffice.
javac --release 21 -encoding UTF-8 -cp "$CP" -d build @build/sources.txt
python3 tools/generate_addons.py
mkdir -p build/com/example/officeformatter/util
cp translations.properties build/com/example/officeformatter/util/translations.properties

echo "Собираю OfficeFormatter.jar..."
( cd build && jar cfm ../OfficeFormatter.jar ../jar-manifest.mf com )

echo "Упаковываю OfficeFormatter.oxt..."
rm -f OfficeFormatter.oxt
zip -r -q OfficeFormatter.oxt META-INF description.xml Addons.xcu ProtocolHandler.xcu OfficeFormatter.jar

echo
echo "Готово: $SCRIPT_DIR/OfficeFormatter.oxt"
echo "Установка: unopkg add OfficeFormatter.oxt"
