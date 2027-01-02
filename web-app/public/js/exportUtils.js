import { categoryColor, formatDurationSlots, formatRange, formatReadableDate, formatSlot } from './themes.js';

export function filterDiaryForExport(blocks, opts) {
  const [sKey, eKey] = opts.startDateKey <= opts.endDateKey
    ? [opts.startDateKey, opts.endDateKey]
    : [opts.endDateKey, opts.startDateKey];
  const hasCats = opts.categories && opts.categories.size > 0;
  return blocks
    .filter((b) => b.dateKey >= sKey && b.dateKey <= eKey)
    .filter((b) => !hasCats || opts.categories.has(b.category || 'Work'))
    .sort((a, b) => a.dateKey.localeCompare(b.dateKey) || a.startSlot - b.startSlot);
}

export function summarizeDiary(list) {
  const categorySlots = {};
  const moodCounts = {};
  let totalSlots = 0;
  for (const b of list) {
    const sp = Math.max(1, b.spanSlots || 1);
    totalSlots += sp;
    const cat = b.category || 'Work';
    categorySlots[cat] = (categorySlots[cat] || 0) + sp;
    if (b.mood) moodCounts[b.mood] = (moodCounts[b.mood] || 0) + 1;
  }
  return { entryCount: list.length, totalSlots, hours: totalSlots * 0.25, categorySlots, moodCounts };
}

export function exportDiaryMarkdown(list, opts) {
  const sum = summarizeDiary(list);
  const lines = [`# ${opts.title}`, '', `_Range: ${opts.startDateKey} to ${opts.endDateKey}_`, ''];
  if (opts.includeStats && list.length) {
    lines.push('## Summary');
    lines.push(`- **Entries:** ${sum.entryCount}  |  **Total Time:** ${sum.hours.toFixed(2)} hrs`);
    const cats = Object.entries(sum.categorySlots).map(([k, v]) => `${k} (${(v * 0.25).toFixed(1)}h)`).join(', ');
    if (cats) lines.push(`- **By Category:** ${cats}`);
    const moods = Object.entries(sum.moodCounts).map(([k, v]) => `${k}: ${v}`).join(', ');
    if (moods) lines.push(`- **Moods:** ${moods}`);
    lines.push('', '---');
  }
  if (!list.length) {
    lines.push('', '_No entries logged for this period._');
    return lines.join('\n');
  }
  let lastDate = '';
  for (const b of list) {
    if (b.dateKey !== lastDate) {
      lastDate = b.dateKey;
      lines.push('', `## ${formatReadableDate(b.dateKey)}`, '');
    }
    const meta = [
      `**${formatRange(b.startSlot, b.spanSlots)}** (${formatDurationSlots(b.spanSlots)})`,
      b.category ? `\`${b.category}\`` : '',
      b.mood ? `_${b.mood}_` : '',
    ].filter(Boolean).join(' • ');
    lines.push(`- ${meta}`);
    lines.push(`  ${(b.englishText || '').replace(/\n/g, '\n  ')}`);
    if (opts.includeTelugu && b.originalTeluguText) {
      lines.push(`  > _TE: ${b.originalTeluguText.replace(/\n/g, ' ')}_`);
    }
  }
  return lines.join('\n');
}

const csvEsc = (s) => `"${String(s ?? '').replace(/"/g, '""').replace(/\n/g, ' ')}"`;
const htmlEsc = (s) => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

export function exportDiaryCsv(list, opts) {
  const hdr = opts.includeTelugu
    ? 'date,start,end,duration_min,category,mood,english_note,original_telugu,linked_note_id,linked_task_id'
    : 'date,start,end,duration_min,category,mood,english_note,linked_note_id,linked_task_id';
  const rows = list.map((b) => {
    const base = [
      b.dateKey,
      csvEsc(formatSlot(b.startSlot)),
      csvEsc(formatSlot(Math.min(96, b.startSlot + Math.max(1, b.spanSlots || 1)))),
      Math.max(1, b.spanSlots || 1) * 15,
      csvEsc(b.category),
      csvEsc(b.mood),
      csvEsc(b.englishText),
    ];
    if (opts.includeTelugu) base.push(csvEsc(b.originalTeluguText));
    base.push(csvEsc(b.linkedNoteId), csvEsc(b.linkedTaskId));
    return base.join(',');
  });
  return [hdr, ...rows].join('\n');
}

export function exportDiaryHtml(list, opts) {
  const sum = summarizeDiary(list);
  let body = `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${htmlEsc(opts.title)}</title>
<style>
body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;max-width:800px;margin:28px auto;padding:0 18px;color:#0f172a;background:#f8fafc;}
h1{font-size:24px;margin-bottom:4px;} .sub{color:#64748b;font-size:13px;margin-bottom:18px;}
.stats{background:#eff6ff;border:1px solid #bfdbfe;border-radius:12px;padding:12px 16px;margin-bottom:22px;font-size:13px;color:#1e3a8a;}
.pill{display:inline-block;background:#fff;border:1px solid #dbeafe;border-radius:999px;padding:3px 10px;margin:4px 4px 0 0;font-size:11.5px;color:#1e40af;}
h2{font-size:16px;margin-top:26px;padding-bottom:6px;border-bottom:2px solid #e2e8f0;color:#1e293b;}
.card{background:#fff;border:1px solid #e2e8f0;border-left:4px solid #38bdf8;border-radius:10px;padding:12px 14px;margin:10px 0;page-break-inside:avoid;}
.meta{font-size:12px;color:#475569;font-weight:600;margin-bottom:4px;}
.en{font-size:14px;line-height:1.45;color:#0f172a;white-space:pre-wrap;}
.te{font-size:12px;color:#64748b;font-style:italic;margin-top:5px;border-top:1px dashed #e2e8f0;padding-top:4px;}
@media print{body{background:#fff;margin:10px;} .card{box-shadow:none;}}
</style></head><body>
<h1>${htmlEsc(opts.title)}</h1>
<div class="sub">${htmlEsc(opts.startDateKey)} to ${htmlEsc(opts.endDateKey)} • HourFlow • Use Print → Save as PDF</div>`;
  if (opts.includeStats && list.length) {
    body += `<div class="stats"><strong>Summary:</strong> ${sum.entryCount} entries &nbsp;•&nbsp; ${sum.hours.toFixed(2)} hrs logged<div>`;
    for (const [k, v] of Object.entries(sum.categorySlots)) {
      body += `<span class="pill">${htmlEsc(k)}: ${(v * 0.25).toFixed(1)}h</span>`;
    }
    body += `</div>`;
    const moods = Object.entries(sum.moodCounts).map(([k, v]) => `${htmlEsc(k)} (${v})`).join(' • ');
    if (moods) body += `<div style="margin-top:6px;font-size:11.5px;color:#334155">Moods: ${moods}</div>`;
    body += `</div>`;
  }
  let lastDate = '';
  for (const b of list) {
    if (b.dateKey !== lastDate) {
      lastDate = b.dateKey;
      body += `<h2>${htmlEsc(formatReadableDate(b.dateKey))}</h2>`;
    }
    const cHex = categoryColor(b.category);
    body += `<div class="card" style="border-left-color:${cHex}"><div class="meta">${htmlEsc(formatRange(b.startSlot, b.spanSlots))} • ${htmlEsc(formatDurationSlots(b.spanSlots))}`;
    if (b.category) body += ` • ${htmlEsc(b.category)}`;
    if (b.mood) body += ` • ${htmlEsc(b.mood)}`;
    body += `</div><div class="en">${htmlEsc(b.englishText)}</div>`;
    if (opts.includeTelugu && b.originalTeluguText) {
      body += `<div class="te">TE: ${htmlEsc(b.originalTeluguText)}</div>`;
    }
    body += `</div>`;
  }
  if (!list.length) body += `<p style="color:#64748b">No entries logged for this period.</p>`;
  body += `</body></html>`;
  return body;
}

export function triggerDownload(fileName, content, mimeType) {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
}
