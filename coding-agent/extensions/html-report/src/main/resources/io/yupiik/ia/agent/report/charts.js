(() => {
  'use strict';

  const types = new Set(['bar', 'line', 'pie']);
  const decimal = /^[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:e[+-]?\d+)?$/i;
  const colors = ['#02abea', '#d858ff', '#46f72f', '#fbbf24', '#f87171', '#7ad2f7'];
  const font = 'ui-monospace, SFMono-Regular, Consolas, monospace';
  const text = '#eef0f3';
  const muted = '#9aa4b2';

  function label(cell) {
    // Keep chart text literal: neutralize ECharts rich-text tokens and line breaks.
    return cell.textContent.trim().replace(/\s+/g, ' ')
      .replace(/\{/g, '\uff5b').replace(/\}/g, '\uff5d');
  }

  function read(figure) {
    const type = figure.dataset.chart;
    if (!types.has(type)) {
      return null;
    }
    const table = figure.querySelector(':scope > table');
    const caption = figure.querySelector(':scope > figcaption');
    const headers = Array.from(table?.tHead?.rows[0]?.cells ?? []);
    if (!caption || table?.tHead?.rows.length !== 1 || headers.length < 2 ||
        (type === 'pie' && headers.length !== 2) ||
        headers.some(cell => cell.tagName !== 'TH' || cell.colSpan !== 1 || cell.rowSpan !== 1)) {
      return null;
    }

    const categories = [];
    const columns = headers.slice(1).map(label);
    const values = columns.map(() => []);
    for (const body of table.tBodies) {
      for (const row of body.rows) {
        const cells = Array.from(row.cells);
        if (cells.length !== headers.length ||
            cells.some(cell => cell.tagName !== 'TD' || cell.colSpan !== 1 || cell.rowSpan !== 1)) {
          return null;
        }
        categories.push(label(cells[0]));
        for (let i = 0; i < columns.length; i++) {
          const raw = cells[i + 1].textContent.trim();
          const value = Number(raw);
          if (!decimal.test(raw) || !Number.isFinite(value) || (type === 'pie' && value < 0)) {
            return null;
          }
          values[i].push(value);
        }
      }
    }
    if (!categories.length || (type === 'pie' && !values[0].some(value => value > 0))) {
      return null;
    }
    return { type, figure, table, categories, columns, values };
  }

  function render(echarts, { type, figure, table, categories, columns, values }) {
    const pie = type === 'pie';
    const plot = document.createElement('div');
    plot.className = 'chart-plot';
    // The data table is the keyboard- and screen-reader-accessible chart equivalent.
    plot.setAttribute('aria-hidden', 'true');
    table.before(plot);
    let chart;
    try {
      chart = echarts.init(plot, null, { renderer: 'svg' });
      const series = columns.map((name, i) => ({
        id: `series-${i}`,
        type,
        name,
        itemStyle: { color: colors[i % colors.length] },
        data: values[i],
        ...(type === 'line' ? { lineStyle: { color: colors[i % colors.length] } } : {
          barMaxWidth: 36,
          label: { show: categories.length * columns.length <= 12, position: 'top', color: text }
        })
      }));
      const axes = {
        grid: { top: 24, right: 12, bottom: 36, left: 52 },
        xAxis: {
          type: 'category', data: categories, axisTick: { show: false },
          axisLabel: { color: text, hideOverlap: true, width: 100, overflow: 'truncate' },
          axisLine: { lineStyle: { color: '#353d4c' } }
        },
        yAxis: {
          type: 'value', axisLabel: { color: muted },
          splitLine: { lineStyle: { color: '#2c3340' } }
        }
      };
      chart.setOption({
        animation: false,
        color: colors,
        textStyle: { color: text, fontFamily: font },
        tooltip: {
          trigger: pie ? 'item' : 'axis', renderMode: 'richText', confine: true,
          axisPointer: { type: type === 'bar' ? 'shadow' : 'line' },
          backgroundColor: '#1e2330', borderColor: '#515d71', borderWidth: 1,
          textStyle: { color: text, fontFamily: font, fontSize: 12 }
        },
        ...(pie ? {
          series: [{
            type, name: columns[0], radius: '68%',
            label: { color: text, alignTo: 'edge', edgeDistance: 6, overflow: 'truncate' },
            labelLine: { length: 10, length2: 8 },
            data: categories.map((name, i) => ({ name, value: values[0][i] }))
          }]
        } : { ...axes, series })
      });

      if (!pie && series.length > 1) {
        const legend = document.createElement('div');
        legend.className = 'chart-legend';
        legend.setAttribute('role', 'group');
        legend.setAttribute('aria-label', 'Toggle chart series');
        const visible = series.map(() => true);
        for (const [i, name] of columns.entries()) {
          const button = document.createElement('button');
          button.type = 'button';
          button.textContent = name || `Series ${i + 1}`;
          button.setAttribute('aria-pressed', 'true');
          button.style.setProperty('--series-color', colors[i % colors.length]);
          button.addEventListener('click', () => {
            visible[i] = !visible[i];
            button.setAttribute('aria-pressed', String(visible[i]));
            chart.dispatchAction({ type: 'hideTip' });
            chart.setOption({ series: series.filter((_, j) => visible[j]) }, { replaceMerge: ['series'] });
          });
          legend.append(button);
        }
        plot.before(legend);
      }

      const resize = () => chart.resize();
      if (typeof ResizeObserver === 'function') {
        new ResizeObserver(resize).observe(plot);
      } else {
        window.addEventListener('resize', resize);
      }
      const details = document.createElement('details');
      details.className = 'chart-data';
      const summary = document.createElement('summary');
      summary.textContent = 'Chart data';
      table.before(details);
      details.append(summary, table);
    } catch (error) {
      plot.remove();
      figure.querySelector(':scope > .chart-legend')?.remove();
      chart?.dispose();
      throw error;
    }
  }

  function load() {
    return new Promise((resolve, reject) => {
      const script = document.createElement('script');
      script.integrity = 'sha512-Uyq/AgtqFM4vT+unIGTDr4wMJDTUK9O5w2PXMQeBCSR8koqHpVz+qBmcQ+9Oeo5H+EmvT4pp/5QrsqhIbyjHTQ==';
      script.crossOrigin = 'anonymous';
      script.referrerPolicy = 'no-referrer';
      script.src = 'https://cdnjs.cloudflare.com/ajax/libs/echarts/6.1.0/echarts.min.js';
      const timer = setTimeout(fail, 3000);

      function cleanUp() {
        clearTimeout(timer);
        script.onload = null;
        script.onerror = null;
        script.remove();
      }
      function fail() {
        cleanUp();
        reject(new Error('ECharts unavailable'));
      }
      script.onload = () => {
        const echarts = window.echarts;
        if (echarts?.version !== '6.1.0' || typeof echarts.init !== 'function') {
          fail();
        } else {
          cleanUp();
          resolve(echarts);
        }
      };
      script.onerror = fail;
      document.head.append(script);
    });
  }

  function unavailable({ table }) {
    const status = document.createElement('p');
    status.className = 'chart-status';
    status.textContent = 'Chart unavailable. See the data table below.';
    table.before(status);
  }

  async function start() {
    const charts = Array.from(document.querySelectorAll('main figure[data-chart]'), read).filter(Boolean);
    if (!charts.length) {
      return;
    }
    let echarts;
    try {
      echarts = await load();
    } catch {
      charts.forEach(unavailable);
      return;
    }
    for (const chart of charts) {
      try {
        render(echarts, chart);
      } catch {
        unavailable(chart);
      }
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start, { once: true });
  } else {
    start();
  }
})();
