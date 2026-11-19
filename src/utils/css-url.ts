// Percent-encodes what could end a CSS url('…') string or its parentheses.
// encodeURIComponent leaves ' ( ) as they are, so they are mapped by hand.
const CSS_URL_ESCAPES: Record<string, string> = {
  '"': '%22', "'": '%27', '(': '%28', ')': '%29', '\\': '%5C',
};

export function cssUrlValue(url: string): string {
  return url.replace(/["'()\\\s]/g, (ch) =>
    CSS_URL_ESCAPES[ch] || encodeURIComponent(ch));
}
