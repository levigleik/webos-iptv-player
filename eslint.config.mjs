import compat from 'eslint-plugin-compat';
import tsParser from '@typescript-eslint/parser';
import { focusRules } from './scripts/eslint-focus-rules.mjs';

// Focus handling lives in src/navigation/. The one inline disable left is a
// pointer listener that is not about focus, and it says why; an unused
// disable is an error, so deleting a site must delete its comment.
export const FOCUS_RULE_FILES = {
  files: ['src/**/*.ts'],
  ignores: ['src/**/*.test.ts', 'src/test/**', 'src/navigation/**'],
};
export const FOCUS_RULES = ['no-ring-writer', 'no-raw-pointer-listener', 'no-scroll-into-view'];

// Tizen 7.0 ships Chromium 94. esbuild down-levels syntax to that target but
// does not polyfill missing *APIs*, so eslint-plugin-compat flags any global or
// static API newer than the "browserslist" field in package.json (shared with
// the CSS gate).
export default [
  {
    files: ['src/**/*.ts'],
    plugins: { compat },
    languageOptions: {
      parser: tsParser,
      ecmaVersion: 'latest',
      sourceType: 'module',
    },
    rules: {
      'compat/compat': 'error',
      'no-restricted-syntax': [
        'error',
        {
          // A raw class write can't see a ring FocusRing parked, so a later
          // return of the keys would show two (see src/navigation/focus-ring.ts).
          selector: "CallExpression[callee.object.property.name='classList'][arguments.0.value='focused']",
          message: "Request the focus ring through a focus scope (navigation/focus-scope).",
        },
      ],
    },
  },
  {
    // Tests run in Node under vitest, never on the TV.
    files: ['src/**/*.test.ts'],
    plugins: { compat },
    rules: {
      'compat/compat': 'off',
      'no-restricted-syntax': 'off',
    },
  },
  {
    ...FOCUS_RULE_FILES,
    plugins: { focus: { rules: focusRules } },
    linterOptions: { reportUnusedDisableDirectives: 'error' },
    rules: Object.fromEntries(FOCUS_RULES.map((rule) => [`focus/${rule}`, 'error'])),
  },
];
