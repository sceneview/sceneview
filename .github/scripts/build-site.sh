#!/usr/bin/env bash
# Builds sceneview.dev into site/ and tests it: the static pages, the MkDocs documentation and the
# web demo. docs.yml deploys the folder; the `site` check of ci.yml runs the same script, so a pull
# request sees what the deployment would. Needs the web assets, Node 24, Python 3.13, the full history.
source "$(dirname "$0")/../checks/lib.sh"

# The sources, as people write them: prepare-site.py then replaces their placeholders.
python3 .claude/scripts/generate-credits.py --check
node website-static/tools/check-coherence.mjs
node tools/check-docs-coherence.mjs
node --test tools/test-website-coherence.cjs tools/test-docs-coherence.cjs tools/test-scene-gate.cjs \
  tools/test-sponsors-slot.cjs tools/test-api-archive.cjs tools/test-16kb-analyzer.cjs tools/test-web-demo-loading.cjs

python3 tools/generate-sitemap.py
python3 tools/test-prepare-site.py
python3 tools/prepare-site.py
gradle :sceneview-web:copyToWebsite

rm -rf site
cp -r website-static site
python3 samples/android-starter/print-in-ar/package.py site/claude-3d-builds/print-in-ar.zip
# The Kotlin/JS splat renderer needs its own matching Filament runtime.
mkdir -p site/js/filament-web
cp build/js/node_modules/filament/filament.{js,wasm} site/js/filament-web/
rm -rf site/docs site/llms.txt site/llms-full.txt site/.well-known/README.md site/.well-known/llms.txt
touch site/.nojekyll # without it, Pages drops /.well-known/

SITE_ROOT=site node --test tools/test-website.cjs tools/test-hero-fit.cjs tools/test-home-journey.cjs \
  tools/test-model-input.cjs tools/test-model-tools.cjs tools/test-site-consistency.cjs tools/test-site-viewer-api.cjs
python3 tools/test-docs-changelog.py
python3 -m unittest discover -s tools -p 'test_prune_dokka.py'

pip install --quiet -r .github/workflows/requirements/docs.txt
# Social card previews need Cairo; the site is complete without them.
pip install --quiet -r .github/workflows/requirements/docs-imaging.txt || true
cp CONTRIBUTING.md docs/docs/contributing.md
cp llms.txt docs/docs/llms.txt
(cd docs && mkdocs build --site-dir ../site/docs)
# /llms.txt is the short index, /llms-full.txt the whole API reference.
cp docs/docs/llms-full.txt site/llms.txt
cp llms.txt site/llms-full.txt

mkdir -p site/web-demo
cp -r samples/web-demo/site/. site/web-demo/
rm -rf site/web-demo/kotlin-bundle
cp website-static/js/sceneview.js site/web-demo/js/sceneview.js

for file in index.html docs/index.html web-demo/index.html .nojekyll \
  .well-known/assetlinks.json .well-known/apple-app-site-association; do
  [ -f "site/$file" ] || { echo "::error::site/$file is missing"; exit 1; }
done
[ ! -f site/CNAME ] || { echo "::error::site/CNAME would move the domain"; exit 1; }
if grep -rlE --include='*.html' '\{\{(SCENEVIEW|FILAMENT|GITHUB)_[A-Z_]+\}\}' site; then echo "::error::These pages still show a placeholder."; exit 1; fi
bash tools/fetch-assets.sh --check --scope web
echo "The site has $(find site -type f | wc -l) files."
