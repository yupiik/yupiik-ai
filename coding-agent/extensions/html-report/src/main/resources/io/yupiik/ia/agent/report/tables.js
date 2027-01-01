(() => {
  'use strict';

  const natural = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });
  const timeScale = new Map([
    ['ns', 0.000001], ['us', 0.001], ['\u00b5s', 0.001], ['\u03bcs', 0.001],
    ['ms', 1], ['s', 1000], ['min', 60000]
  ]);
  let nextId = 0;

  function sortKey(text, heading) {
    if (/\bversion\b/i.test(heading)) {
      return text;
    }
    const fraction = /^(\d+)\s*\/\s*(\d+)$/.exec(text);
    if (fraction && Number(fraction[2]) > 0) {
      const ratio = Number(fraction[1]) / Number(fraction[2]);
      if (Number.isFinite(ratio)) {
        return ratio;
      }
    }
    const quantity = /^([+-]?(?:\d+(?:\.\d+)?|\.\d+)(?:e[+-]?\d+)?)\s*([a-z%\u00b5\u03bc]*)$/i.exec(text);
    if (quantity) {
      const number = Number(quantity[1]) * (timeScale.get(quantity[2].toLowerCase()) ?? 1);
      if (Number.isFinite(number)) {
        return number;
      }
    }
    return text;
  }

  function compare(a, b) {
    if (typeof a === 'number' && typeof b === 'number') {
      return a - b;
    }
    if (typeof a !== typeof b) {
      return typeof a === 'number' ? -1 : 1;
    }
    return natural.compare(a, b);
  }

  function addSorting(table, headers) {
    for (const th of headers) {
      const column = th.cellIndex;
      const heading = th.textContent.trim();
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'table-sort';
      if (th.querySelector('a, button, input, select, textarea, label, details, [tabindex]')) {
        button.classList.add('table-sort-icon');
      } else {
        button.append(...th.childNodes);
      }
      button.setAttribute('aria-label', `Sort by ${heading || `column ${column + 1}`}`);
      th.scope = 'col';
      th.append(button);

      button.addEventListener('click', () => {
        const descending = th.getAttribute('aria-sort') === 'ascending';
        const direction = descending ? -1 : 1;
        for (const body of table.tBodies) {
          const rows = Array.from(body.rows, row => ({
            row,
            key: sortKey(row.cells[column]?.textContent.trim() ?? '', heading)
          }));
          rows.sort((a, b) => direction * compare(a.key, b.key));
          for (const { row } of rows) {
            body.append(row);
          }
        }
        for (const header of headers) {
          header.removeAttribute('aria-sort');
        }
        th.setAttribute('aria-sort', descending ? 'descending' : 'ascending');
      });
    }
  }

  function enhance(table, headers) {
    let region = table.parentElement;
    if (!region.classList.contains('table-wrap')) {
      region = document.createElement('div');
      region.className = 'table-wrap';
      table.before(region);
      region.append(table);
    }
    if (!region.id) {
      let id;
      do {
        id = `report-table-${++nextId}`;
      } while (document.getElementById(id));
      region.id = id;
    }
    const caption = table.caption?.textContent.trim();
    const section = table.closest('section')?.querySelector('h2')?.textContent.trim();
    const context = caption || section;
    region.tabIndex = 0;
    region.setAttribute('role', 'region');
    region.setAttribute('aria-label', context ? `Table: ${context}` : 'Report table');

    const tools = document.createElement('div');
    tools.className = 'table-tools';
    const toggle = document.createElement('button');
    toggle.type = 'button';
    toggle.className = 'table-toggle';
    toggle.setAttribute('aria-controls', region.id);
    const search = document.createElement('input');
    search.type = 'search';
    search.className = 'table-search';
    search.placeholder = 'Search table';
    search.autocomplete = 'off';
    search.setAttribute('aria-label', context ? `Filter table: ${context}` : 'Filter table');
    search.setAttribute('aria-controls', region.id);
    tools.append(toggle, search);

    const status = document.createElement('p');
    status.className = 'table-status';
    status.setAttribute('role', 'status');
    region.before(tools, status);
    const searchable = Array.from(table.tBodies).flatMap(body => Array.from(body.rows, row => ({
      row,
      text: Array.from(row.cells, cell => cell.textContent.trim()).join(' ').toLowerCase()
    })));

    function setExpanded(expanded) {
      const label = expanded ? 'Collapse table' : 'Show table';
      region.hidden = !expanded;
      status.hidden = !expanded;
      toggle.textContent = label;
      toggle.setAttribute('aria-label', context ? `${label}: ${context}` : label);
      toggle.setAttribute('aria-expanded', String(expanded));
    }

    search.addEventListener('input', () => {
      const query = search.value.trim().toLowerCase();
      const terms = query ? query.split(/\s+/) : [];
      if (region.hidden) {
        setExpanded(true);
      }
      let matches = 0;
      for (const { row, text } of searchable) {
        row.hidden = !terms.every(term => text.includes(term));
        matches += Number(!row.hidden);
      }
      status.textContent = !query ? '' :
        matches === 0 ? 'No matching rows.' : `${matches} matching ${matches === 1 ? 'row' : 'rows'}.`;
    });
    toggle.addEventListener('click', () => setExpanded(region.hidden));
    setExpanded(true);
    addSorting(table, headers);
  }

  function start() {
    for (const table of document.querySelectorAll('main table')) {
      if (table.closest('figure[data-chart]') || table.parentElement.closest('table')) {
        continue;
      }
      const headers = Array.from(table.tHead?.rows[0]?.cells ?? []);
      if (table.tHead?.rows.length === 1 && table.tBodies.length && headers.length &&
          headers.every(cell => cell.tagName === 'TH' && cell.colSpan === 1 && cell.rowSpan === 1)) {
        enhance(table, headers);
      }
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start, { once: true });
  } else {
    start();
  }
})();
