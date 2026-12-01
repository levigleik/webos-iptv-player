// Build-time CSS transform consumed by esbuild.config.mjs: wrap pixel font
// sizes in the app-wide --font-scale variable (the text size setting).
import postcss from 'postcss';

export function scaleFontSizes(css) {
  const root = postcss.parse(css);
  root.walkDecls('font-size', (decl) => {
    if (decl.parent.type === 'rule' && decl.parent.selector.includes('::cue')) return;
    decl.value = decl.value.replace(
      /(-?\d*\.?\d+)px\b/g,
      (px) => `calc(${px} * var(--font-scale))`,
    );
  });
  return root.toString();
}
