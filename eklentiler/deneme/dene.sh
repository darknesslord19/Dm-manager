#!/bin/sh
# Kullanım: sh dene.sh <org.json.jar | -> [ag]   (- : JSON için boş taslak; yalnız derleme denetimi)
set -e
here=$(cd "$(dirname "$0")" && pwd); w=$(mktemp -d); json=$1; shift
python3 -I "$here/../yap.py" "$w/mtp" >/dev/null
mkdir -p "$w/src" "$w/out"
for f in "$w"/mtp/*.mtp; do unzip -oq "$f" 'src/*' -d "$w"; done
api=$here/../../app/src/main/java/bin/mt/plugin/api
if [ "$json" = - ]; then stub=$here/stubjson; json=; else stub=; fi
javac -encoding UTF-8 -nowarn -d "$w/out" ${json:+-cp "$json"} $(find "$w/src" "$api" "$here/stub" $stub -name '*.java') "$here/Dene.java"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$w/out${json:+:$json}" Dene "$@"
rm -rf "$w"
