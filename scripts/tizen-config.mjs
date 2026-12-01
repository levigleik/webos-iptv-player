// Tizen's config.xml carries the app version; package.json is the source of
// truth. The build writes it into the copy under dist-tizen/ and never edits
// tizen/config.xml.
const WIDGET_VERSION = /(<widget\b[^>]*?\sversion=")[^"]*(")/;
const SEMVER = /^\d+\.\d+\.\d+$/;
const PACKAGE_ID = /^[A-Za-z0-9]{10}$/;

export function syncConfigVersion(xml, version) {
  if (!SEMVER.test(version)) {
    throw new Error(`Tizen needs a x.y.z version, got "${version}".`);
  }
  if (!WIDGET_VERSION.test(xml)) {
    throw new Error('config.xml has no <widget version="..."> to sync.');
  }
  return xml.replace(WIDGET_VERSION, `$1${version}$2`);
}

// Loads the Samsung WebAPIs (absent in a desktop preview) and the MSE engines
// where the marker sits in index.html.
export function tizenIndexHtml(html, marker, { preview = false } = {}) {
  if (!html.includes(marker)) throw new Error('index.html has no libs marker.');
  const webapis = preview ? '' : '<script src="$WEBAPIS/webapis/webapis.js"></script>\n';
  return html.replace(marker, `${webapis}<script src="js/mse-libs.js"></script>`);
}

export function readApplicationIds(xml) {
  const tag = /<tizen:application\b[^>]*>/.exec(xml);
  const id = tag && /\sid="([^"]*)"/.exec(tag[0]);
  const pkg = tag && /\spackage="([^"]*)"/.exec(tag[0]);
  if (!id || !pkg) throw new Error('config.xml has no <tizen:application id package>.');
  if (!PACKAGE_ID.test(pkg[1])) {
    throw new Error(`Tizen package ID must be 10 alphanumeric characters, got "${pkg[1]}".`);
  }
  if (!id[1].startsWith(`${pkg[1]}.`)) {
    throw new Error(`Application ID "${id[1]}" must start with "${pkg[1]}.".`);
  }
  return { appId: id[1], packageId: pkg[1] };
}
