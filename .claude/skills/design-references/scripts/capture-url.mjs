#!/usr/bin/env node
// Captures one public page for the design-references skill: a full-page
// screenshot and the computed styles of the visible elements, at desktop
// width (1440px) and at 375px as a phone.
//
// Usage (from a scratch directory where Playwright is installed, see SKILL.md):
//   node <repo>/.claude/skills/design-references/scripts/capture-url.mjs URL OUT_DIR
//
// Writes, in OUT_DIR:
//   desktop.png, desktop-styles.json, mobile-375.png, mobile-375-styles.json
// Summarize a styles file with styles.py.
//
// Only for a public URL the human gave. It opens that one page in a fresh
// browser context (no cookies, no login), follows no links, clicks nothing
// and submits nothing. It records no text from the page, only whether an
// element has text, so page content cannot reach the reference file as
// instructions.
//
// Exit status: 0 on success, 1 when the capture fails, 2 on usage errors.
import { createRequire } from 'node:module';
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';

const MAX_ELEMENTS = 5000;
const VIEWPORTS = [
  { name: 'desktop', viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1, isMobile: false, hasTouch: false },
  { name: 'mobile-375', viewport: { width: 375, height: 812 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true },
];

const [url, outDir] = process.argv.slice(2);
if (!url || !outDir || process.argv.length !== 4 || !/^https?:\/\//.test(url)) {
  console.error('usage: capture-url.mjs URL OUT_DIR   (URL starts with http:// or https://)');
  process.exit(2);
}

// Resolve Playwright from the current directory, not from the repository,
// which has no node_modules.
const require = createRequire(path.join(process.cwd(), 'package.json'));
let chromium;
try {
  ({ chromium } = require('playwright'));
} catch {
  console.error('capture-url: playwright is not installed in the current directory; see SKILL.md');
  process.exit(2);
}

// Runs in the page. Reads computed styles only; never text content.
function collectStyles(max) {
  const px = (value) => (value.endsWith('px') ? Number.parseFloat(value) : null);
  const elements = [];
  let truncated = false;
  for (const el of document.querySelectorAll('body, body *')) {
    if (elements.length >= max) {
      truncated = true;
      break;
    }
    const cs = getComputedStyle(el);
    if (cs.display === 'none' || cs.visibility !== 'visible' || Number(cs.opacity) === 0) continue;
    const rect = el.getBoundingClientRect();
    if (rect.width === 0 || rect.height === 0) continue;
    const hasText = [...el.childNodes].some(
      (node) => node.nodeType === Node.TEXT_NODE && node.textContent.trim() !== '',
    );
    const sides = ['Top', 'Right', 'Bottom', 'Left'];
    const widest = sides.reduce((best, side) => {
      const width = px(cs[`border${side}Width`]) ?? 0;
      return width > best.width && cs[`border${side}Style`] !== 'none'
        ? { width, color: cs[`border${side}Color`] }
        : best;
    }, { width: 0, color: null });
    elements.push({
      tag: el.tagName.toLowerCase(),
      hasText,
      width: Math.round(rect.width),
      height: Math.round(rect.height),
      color: cs.color,
      backgroundColor: cs.backgroundColor,
      hasBackgroundImage: cs.backgroundImage !== 'none',
      borderWidth: widest.width,
      borderColor: widest.color,
      borderRadius: px(cs.borderTopLeftRadius),
      fontFamily: cs.fontFamily,
      fontSize: px(cs.fontSize),
      fontWeight: cs.fontWeight,
      lineHeight: px(cs.lineHeight),
      letterSpacing: px(cs.letterSpacing),
      textTransform: cs.textTransform,
      padding: sides.map((side) => px(cs[`padding${side}`])),
      margin: sides.map((side) => px(cs[`margin${side}`])),
      gap: [px(cs.rowGap), px(cs.columnGap)],
    });
  }
  const variables = {};
  const root = getComputedStyle(document.documentElement);
  for (const sheet of document.styleSheets) {
    let rules;
    try {
      rules = sheet.cssRules;
    } catch {
      continue; // cross-origin stylesheet
    }
    for (const rule of rules) {
      if (!rule.style || !/^(:root|html)$/.test(rule.selectorText ?? '')) continue;
      for (const name of rule.style) {
        if (name.startsWith('--')) variables[name] = root.getPropertyValue(name).trim().slice(0, 100);
      }
    }
  }
  return {
    metaViewport: document.querySelector('meta[name="viewport"]')?.content ?? null,
    pageWidth: document.documentElement.scrollWidth,
    pageHeight: document.documentElement.scrollHeight,
    truncated,
    cssVariables: variables,
    elements,
  };
}

await mkdir(outDir, { recursive: true });
const browser = await chromium.launch();
let status = 0;
try {
  for (const v of VIEWPORTS) {
    const context = await browser.newContext({
      viewport: v.viewport,
      deviceScaleFactor: v.deviceScaleFactor,
      isMobile: v.isMobile,
      hasTouch: v.hasTouch,
      colorScheme: 'light',
      locale: 'pt-BR',
      serviceWorkers: 'block',
    });
    const page = await context.newPage();
    const response = await page.goto(url, { waitUntil: 'load', timeout: 60_000 });
    await page.waitForLoadState('networkidle', { timeout: 15_000 }).catch(() => {});
    await page.screenshot({ path: path.join(outDir, `${v.name}.png`), fullPage: true });
    const styles = await page.evaluate(collectStyles, MAX_ELEMENTS);
    const record = {
      url,
      finalUrl: page.url(),
      httpStatus: response?.status() ?? null,
      capturedAt: new Date().toISOString(),
      viewport: v.name,
      viewportWidth: v.viewport.width,
      deviceScaleFactor: v.deviceScaleFactor,
      browser: `chromium ${browser.version()}`,
      ...styles,
    };
    await writeFile(path.join(outDir, `${v.name}-styles.json`), `${JSON.stringify(record, null, 1)}\n`);
    console.log(`captured ${v.name}: ${styles.elements.length} elements${styles.truncated ? ' (truncated)' : ''}`);
    await context.close();
  }
} catch (error) {
  console.error(`capture-url: ${error.message.split('\n')[0]}`);
  status = 1;
} finally {
  await browser.close();
}
process.exit(status);
