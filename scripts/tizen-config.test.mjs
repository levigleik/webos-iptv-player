import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { readApplicationIds, syncConfigVersion, tizenIndexHtml } from './tizen-config.mjs';

const template = readFileSync('tizen/config.xml', 'utf8');

describe('syncConfigVersion', () => {
  it('writes the version into the widget and nothing else', () => {
    const out = syncConfigVersion(template, '1.2.3');
    expect(out).toContain('version="1.2.3"');
    expect(out.replace('1.2.3', '0.0.0')).toBe(template);
  });

  it('leaves the template untouched', () => {
    syncConfigVersion(template, '1.2.3');
    expect(template).toContain('version="0.0.0"');
  });

  it('rejects a version Tizen cannot take', () => {
    expect(() => syncConfigVersion(template, '1.2.3-beta.1')).toThrow(/x\.y\.z/);
  });

  it('rejects a config without a widget version', () => {
    expect(() => syncConfigVersion('<widget id="x"/>', '1.0.0')).toThrow(/widget/);
  });
});

describe('tizenIndexHtml', () => {
  const html = readFileSync('index.html', 'utf8');
  const marker = '<!-- libs -->';

  it('loads the WebAPIs and MSE engines in place of the marker', () => {
    const out = tizenIndexHtml(html, marker);
    expect(out).not.toContain(marker);
    expect(out).toContain('$WEBAPIS/webapis/webapis.js');
    expect(out.indexOf('js/mse-libs.js')).toBeLessThan(out.indexOf('js/app.js'));
  });

  it('leaves out the WebAPIs script in a desktop preview', () => {
    const out = tizenIndexHtml(html, marker, { preview: true });
    expect(out).not.toContain('webapis.js');
    expect(out).toContain('js/mse-libs.js');
  });

  it('fails when the marker is missing', () => {
    expect(() => tizenIndexHtml('<html></html>', marker)).toThrow(/marker/);
  });
});

describe('readApplicationIds', () => {
  it('reads the ids of the shipped template', () => {
    expect(readApplicationIds(template)).toEqual({
      appId: 'TizenIptv1.Iptv',
      packageId: 'TizenIptv1',
    });
  });

  it('rejects a package ID that is not 10 alphanumeric characters', () => {
    const bad = template.replace(/TizenIptv1/g, 'Tizen-Iptv');
    expect(() => readApplicationIds(bad)).toThrow(/10 alphanumeric/);
  });

  it('rejects an application ID outside its package', () => {
    const bad = template.replace('id="TizenIptv1.Iptv"', 'id="Other00001.Iptv"');
    expect(() => readApplicationIds(bad)).toThrow(/must start with/);
  });
});
