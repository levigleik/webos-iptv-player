#!/usr/bin/env node
/**
 * Syncs the 11 webOS TypeScript locale catalogs in `src/i18n/*.ts` into
 * Android string resources under `android-tv/core/i18n/src/main/res/values-*`.
 *
 * Usage:
 *   node android-tv/scripts/sync-i18n.mjs
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(__dirname, '../..');
const i18nSrcDir = path.join(repoRoot, 'src/i18n');
const resOutDir = path.join(repoRoot, 'android-tv/core/i18n/src/main/res');

const LOCALE_TO_RES_DIR = {
  en: 'values',
  de: 'values-de',
  es: 'values-es',
  fr: 'values-fr',
  it: 'values-it',
  pl: 'values-pl',
  'pt-BR': 'values-pt-rBR',
  ru: 'values-ru',
  tr: 'values-tr',
  uk: 'values-uk',
  'zh-CN': 'values-zh-rCN',
};

function loadTsCatalog(filePath) {
  const source = fs.readFileSync(filePath, 'utf8');
  const transpiled = ts.transpileModule(source, {
    compilerOptions: {
      module: ts.ModuleKind.CommonJS,
      target: ts.ScriptTarget.ES2020,
    },
  });
  const mod = { exports: {} };
  const fn = new Function('exports', 'module', 'require', transpiled.outputText);
  fn(mod.exports, mod, () => ({}));
  const exportKey = Object.keys(mod.exports).find((k) => k.endsWith('_MESSAGES'));
  if (!exportKey) {
    throw new Error(`No *_MESSAGES export found in ${filePath}`);
  }
  return mod.exports[exportKey];
}

function toAndroidKey(key) {
  return key
    .replace(/[^a-zA-Z0-9]+/g, '_')
    .replace(/([a-z0-9])([A-Z])/g, '$1_$2')
    .toLowerCase();
}

function escapeAndroidXml(text) {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/\\/g, '\\\\')
    .replace(/"/g, '\\"')
    .replace(/'/g, "\\'")
    .replace(/\n/g, '\\n');
}

/**
 * Converts `{param}` placeholders to Android positional `%1$s` arguments using
 * the canonical placeholder order established by the English catalog.
 */
function convertPlaceholders(text, canonicalOrder) {
  // First escape literal percent signs so Android Formatter never trips on them.
  let out = text.replace(/%/g, '%%');
  const order = canonicalOrder.slice();
  out = out.replace(/\{([a-zA-Z0-9_]+)\}/g, (_match, name) => {
    let idx = order.indexOf(name);
    if (idx === -1) {
      order.push(name);
      idx = order.length - 1;
    }
    return `%${idx + 1}$s`;
  });
  return escapeAndroidXml(out);
}

function extractPlaceholderOrder(value) {
  const texts = typeof value === 'string' ? [value] : Object.values(value);
  const order = [];
  for (const text of texts) {
    const matches = String(text).matchAll(/\{([a-zA-Z0-9_]+)\}/g);
    for (const m of matches) {
      if (!order.includes(m[1])) order.push(m[1]);
    }
  }
  return order;
}

const enCatalog = loadTsCatalog(path.join(i18nSrcDir, 'en.ts'));
const canonicalPlaceholders = new Map();
for (const [key, value] of Object.entries(enCatalog)) {
  canonicalPlaceholders.set(key, extractPlaceholderOrder(value));
}

let totalFiles = 0;
let totalStrings = 0;
let totalPlurals = 0;

for (const [locale, dirName] of Object.entries(LOCALE_TO_RES_DIR)) {
  const catalog = loadTsCatalog(path.join(i18nSrcDir, `${locale}.ts`));
  const outDir = path.join(resOutDir, dirName);
  fs.mkdirSync(outDir, { recursive: true });

  const lines = [
    '<?xml version="1.0" encoding="utf-8"?>',
    `<!-- AUTO-GENERATED from src/i18n/${locale}.ts by android-tv/scripts/sync-i18n.mjs. Do not hand-edit. -->`,
    '<resources>',
  ];

  let stringsCount = 0;
  let pluralsCount = 0;

  for (const [key, value] of Object.entries(catalog)) {
    const resName = toAndroidKey(key);
    const placeholderOrder = canonicalPlaceholders.get(key) ?? extractPlaceholderOrder(value);

    if (typeof value === 'string') {
      const formatted = convertPlaceholders(value, placeholderOrder);
      const needsFormattedFalse = placeholderOrder.length === 0 && formatted.includes('%%');
      const attr = needsFormattedFalse ? ' formatted="false"' : '';
      lines.push(`    <string name="${resName}"${attr}>${formatted}</string>`);
      stringsCount += 1;
    } else if (value && typeof value === 'object') {
      lines.push(`    <plurals name="${resName}">`);
      for (const [quantity, template] of Object.entries(value)) {
        const formatted = convertPlaceholders(String(template), placeholderOrder);
        lines.push(`        <item quantity="${quantity}">${formatted}</item>`);
      }
      lines.push('    </plurals>');
      pluralsCount += 1;
    }
  }

  lines.push('</resources>', '');
  fs.writeFileSync(path.join(outDir, 'strings.xml'), lines.join('\n'), 'utf8');
  totalFiles += 1;
  totalStrings = stringsCount;
  totalPlurals = pluralsCount;
}

console.log(
  `Synced ${totalFiles} locales (${totalStrings} strings, ${totalPlurals} plurals per locale) into ${path.relative(repoRoot, resOutDir)}`
);
