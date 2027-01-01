---
name: do_html_report
description: Write an HTML report from Markdown with optional KPI and chart widgets.
as_tool: true
---
# Write an HTML report

Call `do_html_report` with two strings: `path` (an absolute or workdir-relative `.html` filename) and `content` (the report source).
The first top-level H1 (`# Title`) sets the title; without a nonblank H1 title it is `Report`. Use H2 (`## Section`) for report sections.
Use ordinary Markdown, including ordered and unordered lists and GFM tables (with the usual header separator). Do not use raw HTML or images.

Widgets are paired Markdoc tags, with each opening and closing tag on its own standalone line. Put the tags directly in `content`, not inside code fences.
Widget rows use `|` between cells, with optional outer pipes. Escape a literal pipe as `\|`. Do not add a Markdown header separator inside a widget.

- `kpis`: one `Label | value` row per KPI, no header. For status, append `:success`, `:danger`, `:warning`, or `:info` to the **label only**, not the value.
- `bar`, `line`, `pie`: give each chart a `title="..."` attribute. The first row contains headers; follow it with one or more data rows with a label first and a finite number in every remaining cell. Keep the column count consistent; pie charts have exactly two columns. The title is rendered as a caption; do not repeat it as a Markdown heading.

Example `content` (omit the enclosing code fence):

```markdown
# Deployment

## Test results

{% kpis %}
Passed:success | 42
{% /kpis %}

{% bar title="Checks by environment" %}
Environment | Passed | Failed
Test | 42 | 2
Prod | 44 | 0
{% /bar %}

{% line title="Latency over time" %}
Time | Latency (ms)
09:00 | 12
10:00 | 9
{% /line %}

{% pie title="Traffic share" %}
| Route | Requests |
| API \| v2 | 75 |
| Web | 25 |
{% /pie %}
```
