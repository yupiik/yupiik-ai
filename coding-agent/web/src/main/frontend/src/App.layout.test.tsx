// @vitest-environment happy-dom
import React, { act } from 'react';
import { existsSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { chromium, type Browser } from 'playwright-core';
import postcss from 'postcss';
import tailwindcss from '@tailwindcss/postcss';
import { createRoot, type Root } from 'react-dom/client';
import { MemoryRouter } from 'react-router';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { call } from './api/rpc';

const sessions = Array.from({ length: 24 }, (_, index) => ({ id: `s${index}`, title: `Session ${index} ${'long-title-'.repeat(12)}` }));
vi.mock('./api/rpc', () => ({ call: vi.fn(async (method: string) => {
  if (method === 'sessions.restore') { return sessions.map(session => session.id); }
  if (method === 'sessions.list') { return sessions; }
  if (method === 'sessions.create') { return { id: 'created' }; }
  return {};
}) }));
vi.mock('./pages/ChatPage', () => ({ ChatPage: () => <div className="flex h-full flex-col">
  <div className="flex flex-1 overflow-hidden">
    <div data-test-pane className="relative flex-1 overflow-y-auto p-4">
      <div style={{ height: 3000, width: 2000 }}>
        <div className="yca-turn yca-turn-user"><span className="yca-speaker-label">Mixed User</span></div>
        <div className="yca-turn yca-turn-assistant"><div className="yca-speaker-label">Mixed Agent</div></div>
        <div><div className="yca-speaker-label">Mixed Thought</div></div>
        Oversized transcript
      </div>
    </div>
    <aside data-test-sidebar className="relative w-48 overflow-y-auto"><div style={{ height: 3000 }}>
      Sidebar
      <div style={{ marginTop: 2500 }}><span className="sr-only">Accessible todo status</span>Last todo</div>
    </div></aside>
  </div>
  <footer>Composer stays inside the viewport</footer>
</div> }));
vi.mock('./pages/SessionsPage', () => ({ SessionsPage: () => null }));
vi.mock('./pages/MemoryPage', () => ({ MemoryPage: () => null }));
vi.mock('./pages/CodeGraphPage', () => ({ CodeGraphPage: () => null }));
vi.mock('./pages/McpPage', () => ({ McpPage: () => null }));
vi.mock('./pages/ToolsPage', () => ({ ToolsPage: () => null }));

let host: HTMLDivElement;
let root: Root;
beforeEach(async () => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true);
  host = document.createElement('div');
  document.body.append(host);
  root = createRoot(host);
  await act(async () => root.render(<MemoryRouter initialEntries={['/session/s0']}><App /></MemoryRouter>));
});
afterEach(() => {
  act(() => root.unmount());
  host.remove();
  vi.unstubAllGlobals();
});

const chrome = process.env.CHROME_BIN ?? '/usr/bin/google-chrome';
describe('viewport shell', () => {
  it('isolates restored tabs from the menu, creation action and routed pane', () => {
    const tabs = host.querySelector('[aria-label="Open sessions"]')!;
    expect(tabs.children).toHaveLength(24);
    expect(tabs.contains(host.querySelector('[title="Sessions"]'))).toBe(false);
    expect(tabs.contains(host.querySelector('[title="Open a new session"]'))).toBe(false);
    expect(host.querySelector('.yca-app-content [data-test-pane]')).not.toBeNull();
  });

  it('creates a new tab using the selected session as its source', async () => {
    const tabs = host.querySelector('[aria-label="Open sessions"]')!;
    await act(async () => tabs.querySelector<HTMLButtonElement>('[title="' + sessions[1].title + '"]')!.click());
    await act(async () => host.querySelector<HTMLButtonElement>('[title="Open a new session"]')!.click());
    expect(call).toHaveBeenCalledWith('sessions.create', { sourceSessionId: 's1' });
    expect(tabs.querySelector('[title="new session"]')).not.toBeNull();
  });

  // Chrome is optional for local unit tests, but required in CI or when explicitly configured.
  describe.skipIf(!process.env.CI && !process.env.CHROME_BIN && !existsSync(chrome))('in Chrome', () => {
    let browser: Browser | undefined;
    let css: string;

    beforeAll(async () => {
      css = (await postcss([tailwindcss()]).process(readFileSync('src/index.css', 'utf8'), { from: resolve('src/index.css') })).css;
      browser = await chromium.launch({ executablePath: chrome, timeout: 30000 });
    }, 40000);

    afterAll(async () => {
      await browser?.close();
    });

    it.each([{ width: 1280, height: 800 }, { width: 640, height: 480 }])('keeps oversized content internally scrollable at $width x $height', async (viewport) => {
      const page = await browser!.newPage({ viewport });
      try {
        // Measure the self-contained fixture directly, without waiting for a CLI DOM dump or browser exit.
        await page.setContent(`<!doctype html><html><head><style>${css}</style></head><body><div id="root">${host.innerHTML}</div></body></html>`,
          { waitUntil: 'domcontentloaded', timeout: 20000 });
        const result = await page.evaluate(() => {
          const pane = document.querySelector('[data-test-pane]')!;
          const sidebar = document.querySelector('[data-test-sidebar]')!;
          const tabs = document.querySelector('.yca-session-tabs')!;
          pane.scrollTop = 100; pane.scrollLeft = 100; sidebar.scrollTop = 100; tabs.scrollLeft = 100;
          const labels = [...document.querySelectorAll('.yca-speaker-label')];
          const typography = (label: Element) => {
            const style = getComputedStyle(label);
            return [style.fontSize, style.fontWeight, style.lineHeight, style.letterSpacing, style.marginBottom, style.textTransform, style.opacity].join('|');
          };
          const labelTypographyMatches = labels.every(label => typography(label) === typography(labels[0])) && getComputedStyle(labels[0]).textTransform === 'none';
          const labelColorsMatch = ['dark', 'light'].every(theme => {
            document.documentElement.dataset.theme = theme;
            const probe = document.createElement('span'); document.body.append(probe);
            probe.style.color = 'var(--yca-primary)'; const primary = getComputedStyle(probe).color;
            probe.style.color = 'var(--yca-accent)'; const accent = getComputedStyle(probe).color;
            probe.remove();
            return primary !== accent && getComputedStyle(labels[0]).color === primary && labels.slice(1).every(label => getComputedStyle(label).color === accent);
          });
          return {
            labelTypographyMatches,
            labelColorsMatch,
            documentFits: document.documentElement.scrollWidth <= innerWidth && document.documentElement.scrollHeight <= innerHeight,
            shellFits: document.querySelector('.yca-app-shell')!.getBoundingClientRect().height === innerHeight,
            paneScrolls: pane.scrollTop === 100 && pane.scrollLeft === 100,
            sidebarScrolls: sidebar.scrollTop === 100,
            tabsScroll: tabs.scrollLeft === 100,
            composerVisible: document.querySelector('footer')!.getBoundingClientRect().bottom <= innerHeight,
            menuNotClipped: getComputedStyle(tabs.parentElement!).overflow === 'visible'
          };
        });
        expect(result).toEqual({ labelTypographyMatches: true, labelColorsMatch: true, documentFits: true, shellFits: true, paneScrolls: true, sidebarScrolls: true, tabsScroll: true, composerVisible: true, menuNotClipped: true });
      } finally {
        await page.close();
      }
    }, 30000);
  });
});
