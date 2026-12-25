#!/bin/sh
# Builds the page into the app. Needs esbuild and three in node_modules (see package.json).
set -e
cd "$(dirname "$0")"
OUT=../app/src/main/assets/www
mkdir -p "$OUT/fonts"
cp index.html app.css "$OUT/"
npx esbuild src/app.js --bundle --minify --target=chrome111 --legal-comments=none --outfile="$OUT/app.js"
F=node_modules/@fontsource
cp "$F-variable/anybody/files/anybody-latin-standard-normal.woff2" "$OUT/fonts/anybody.woff2"
for w in 500 600; do cp "$F/barlow/files/barlow-latin-$w-normal.woff2" "$OUT/fonts/barlow-$w.woff2"; done
