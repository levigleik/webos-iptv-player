// Tizen 7.0 ships Chromium 94. This gate fails the build when CSS uses a
// feature that engine lacks. The target is read from the "browserslist" field
// in package.json, shared with the JS gate (eslint-plugin-compat).
export default {
  plugins: ['stylelint-no-unsupported-browser-features'],
  rules: {
    'plugin/no-unsupported-browser-features': [
      true,
      {
        severity: 'error',
        ignore: [
          // Only hidden/auto/scroll/visible + text-overflow:ellipsis are used;
          // doiuse flags newer values we do not use.
          'css-overflow',
          // Scrolling polish and input styling, not layout or control.
          'css-overflow-anchor',
          'css-placeholder',
          'css-scroll-behavior',
        ],
      },
    ],
  },
};
