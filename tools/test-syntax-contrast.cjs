// Run with node --test tools/test-syntax-contrast.cjs; no browser or network needed.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const read = file => readFileSync(file, 'utf8');
const declarations = body => Object.fromEntries([...body.matchAll(/([\w-]+)\s*:\s*([^;{}]+)/g)].map(([, name, value]) => [name, value.trim()]));
const rules = css => [...css.replace(/\/\*[\s\S]*?\*\//g, '').matchAll(/([^{}]+)\{([^{}]*)\}/g)].map(([, selector, body]) => [selector.trim(), declarations(body)]);
const css = read('website-static/assets/v2.css');
const docs = read('docs/docs/stylesheets/extra.css');
const upstream = read('tools/fixtures/material-syntax.css');
const generated = read('website-static/assets/design-tokens.css');
const useCases = read('website-static/assets/pages/use-cases.css');
const resolve = (value, vars) => {
  const match = /^var\((--[\w-]+)\)$/.exec(value);
  if (!match) return value;
  assert.ok(vars[match[1]], `missing ${match[1]}`);
  return resolve(vars[match[1]], vars);
};
const rgb = value => {
  assert.match(value, /^#[\da-f]{6}$/i, `unsupported color ${value}`);
  return value.slice(1).match(/../g).map(c => parseInt(c, 16));
};
const luminance = channels => channels.map(c => c / 255).map(c => c <= .04045 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4).reduce((sum, c, i) => sum + c * [.2126, .7152, .0722][i], 0);
const contrast = (fg, bg) => (Math.max(luminance(fg), luminance(bg)) + .05) / (Math.min(luminance(fg), luminance(bg)) + .05);
function check(label, color, background, opacity = 1) {
  const bg = rgb(background);
  const fg = rgb(color).map((c, i) => c * opacity + bg[i] * (1 - opacity));
  const ratio = contrast(fg, bg);
  assert.ok(ratio >= 4.5, `${label}: ${color} / ${background}, opacity ${opacity}: ${ratio.toFixed(4)}:1`);
}

test('Material syntax snapshot matches the pinned docs dependency', () => {
  const version = read('.github/workflows/requirements/docs.txt').match(/mkdocs-material==([\d.]+)/)[1];
  assert.ok(upstream.includes(`mkdocs-material ${version} `), 'refresh the upstream CSS snapshot after a Material upgrade');
});

for (const theme of ['light', 'dark']) test(`${theme}: every syntax foreground meets 4.5:1 on its CSS background`, () => {
  const roleRules = rules(generated);
  const palette = roleRules.find(([selector]) => selector === (theme === 'light' ? ':root[data-theme="light"]' : ':root'))[1];
  if (theme === 'light') {
    assert.deepEqual(roleRules.find(([s]) => s === ':root:not([data-theme="dark"])')[1], palette, 'system light and explicit light must agree');
  }
  const vars = {...palette, ...rules(css).find(([s]) => s === ':root')[1]};
  const backgroundRule = rules(css).find(([s]) => s === ':is(.code-block,.code-card) pre')[1];
  assert.ok(backgroundRule.background.endsWith('var(--surface)'), 'code scroll shadows must retain the surface background');
  const background = resolve(vars['--code-bg'], vars);
  assert.equal(background, palette['--surface']);
  let count = 0;
  // Read every shared syntax declaration, including aliases and literal colors.
  const tokens = new Map();
  for (const [selector, body] of rules(css)) {
    if (!body.color) continue;
    for (const part of selector.split(',')) {
      if (/^\.(?:syn-|tok-|code-(?:keyword|function|string|number|comment))/.test(part)) tokens.set(part, body.color);
      if (theme === 'light' && /^:root\[data-theme="light"\] \.tok-/.test(part)) tokens.set(part.replace(':root[data-theme="light"] ', ''), body.color);
    }
  }
  if (theme === 'light') {
    for (const [selector, color] of tokens) {
      if (!selector.startsWith('.tok-') || !/^#/.test(color)) continue;
      assert.equal(rules(css).find(([s]) => s === `:root:not([data-theme="dark"]) ${selector}`)[1].color, color, 'system light token must match explicit light');
    }
  }
  for (const [selector, color] of tokens) { check(`${theme} ${selector}`, resolve(color, vars), background); count++; }
  assert.ok(count >= 29, `only ${count} shared tokens checked`);
  // Web hero overrides and the always-dark home relighting snippet have their own rules.
  const webRules = rules(read('website-static/assets/pages/web.css'));
  const webBackground = resolve(webRules.find(([s]) => s === '.web-hero__code')[1].background, vars);
  for (const [selector, body] of webRules) {
    if (/\.syn-/.test(selector) && body.color) check(`${theme} ${selector}`, resolve(body.color, vars), webBackground);
  }
  const heroBackground = rules(css).find(([s]) => s === '.hero-relight-code')[1].background;
  for (const [selector, body] of rules(css)) {
    if (selector.startsWith('.hero-relight-code .') && body.color) check(`${theme} ${selector}`, body.color, heroBackground);
  }
  const commentRules = rules(useCases).filter(([s]) => s.endsWith('.uc-syn-comment'));
  const opacity = Number(commentRules.find(([s]) => s === (theme === 'light' ? ':root[data-theme="light"] .uc-syn-comment' : '.uc-syn-comment'))[1].opacity);
  if (theme === 'light') assert.equal(Number(commentRules.find(([s]) => s === ':root:not([data-theme="dark"]) .uc-syn-comment')[1].opacity), opacity);
  const codeForeground = resolve(rules(css).find(([s]) => s === 'code')[1].color, vars);
  check(`${theme} use-case comments`, codeForeground, background, opacity);

  const scheme = theme === 'light' ? 'default' : 'slate';
  const docsVars = {...palette, ...rules(upstream).find(([s]) => s === `[data-md-color-scheme=${scheme}]`)[1]};
  for (const [selector, body] of rules(docs)) {
    if (selector === '[data-md-color-scheme]' || selector === `[data-md-color-scheme=${scheme}]`) Object.assign(docsVars, body);
  }
  const docsBackground = resolve(docsVars['--md-code-bg-color'], docsVars);
  const docsTokens = Object.keys(docsVars).filter(name => /^--md-code-hl-[\w-]+-color$/.test(name));
  assert.equal(docsTokens.length, 12);
  for (const token of docsTokens) check(`${theme} ${token}`, resolve(docsVars[token], docsVars), docsBackground);
});
