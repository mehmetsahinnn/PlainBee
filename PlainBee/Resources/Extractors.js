// Pure functions: parsed Ninova page -> plain JSON. No network, no writes.
// Selectors rely on ids, classes and URL shapes because the site language is a server-side setting.
const Ninova = (() => {
  const BASE = 'https://ninova.itu.edu.tr';
  const MONTHS = {
    ocak: 1, şubat: 2, mart: 3, nisan: 4, mayıs: 5, haziran: 6, temmuz: 7, ağustos: 8, eylül: 9, ekim: 10, kasım: 11, aralık: 12,
    january: 1, february: 2, march: 3, april: 4, may: 5, june: 6, july: 7, august: 8, september: 9, october: 10, november: 11, december: 12,
  };
  const DATE = /(\d{1,2})\s+(\p{L}+)\s+(\d{4})(?:\s+(\d{1,2}):(\d{2}))?/gu;

  const clean = s => (s || '').replace(/\s+/g, ' ').trim();
  const text = el => clean(el && el.textContent);
  const pad = n => String(n).padStart(2, '0');
  const cells = tr => [...tr.children].filter(c => c.tagName === 'TD');

  // Every date in a string, as local (Europe/Istanbul) "yyyy-MM-ddTHH:mm".
  const dates = s => [...clean(s).matchAll(DATE)].flatMap(([, d, name, y, h, m]) => {
    const month = MONTHS[name.toLocaleLowerCase('tr')] || MONTHS[name.toLowerCase()];
    return month ? [`${y}-${pad(month)}-${pad(d)}T${pad(h || 0)}:${m || '00'}`] : [];
  });

  // Site-relative path of a link; anything pointing elsewhere is ignored.
  const path = a => {
    const href = a && a.getAttribute('href');
    return href && href.startsWith('/') && !href.startsWith('//') ? href : null;
  };

  const main = doc => {
    const el = doc.querySelector('.orta .ic');
    if (!el) throw new Error('layout');
    return el;
  };
  const title = root => text(root.querySelector('h1'));

  // List excerpts arrive escaped twice and may be cut inside an entity ("y&uum...").
  const unescapeTwice = s => {
    const t = new DOMParser().parseFromString(s.replace(/</g, '&lt;'), 'text/html').body.textContent;
    return clean(t.replace(/&\w*(?=\.{3}\s*$)/, ''));
  };

  // Rich text -> paragraphs of styled runs, so no HTML reaches the native UI.
  const paragraphs = root => {
    const out = [];
    let runs = [];
    const flush = () => {
      const merged = [];
      for (const r of runs) {
        let t = r.text.replace(/[\s\u00a0]+/g, ' ');
        const last = merged[merged.length - 1];
        if (!last || last.text.endsWith(' ')) t = t.replace(/^ /, '');
        if (!t) continue;
        if (last && last.bold === r.bold && last.italic === r.italic && last.link === r.link) last.text += t;
        else merged.push({ ...r, text: t });
      }
      if (merged.length) merged[merged.length - 1].text = merged[merged.length - 1].text.trimEnd();
      const kept = merged.filter(r => r.text);
      if (kept.some(r => r.text.trim())) out.push(kept);
      runs = [];
    };
    const link = href => {
      try {
        const u = new URL(href, BASE);
        return ['http:', 'https:', 'mailto:'].includes(u.protocol) ? u.href : null;
      } catch { return null; }
    };
    const push = (t, s) => {
      if (s.link) return runs.push({ text: t, ...s });
      for (const part of t.split(/(https?:\/\/[^\s<>"]+)/)) {
        if (part) runs.push({ text: part, ...s, link: /^https?:\/\//.test(part) ? link(part) : null });
      }
    };
    const walk = (node, s) => {
      if (node.nodeType === 3) return push(node.data, s);
      if (node.nodeType !== 1) return;
      const tag = node.tagName;
      if (tag === 'SCRIPT' || tag === 'STYLE') return;
      if (tag === 'BR') return flush();
      if (tag === 'IMG') {
        const src = link(node.getAttribute('src'));
        return src ? push('Görseli aç', { ...s, link: src }) : undefined;
      }
      const block = /^(P|DIV|UL|OL|LI|TABLE|TR|H[1-6]|BLOCKQUOTE|PRE)$/.test(tag);
      if (block) flush();
      if (tag === 'LI') {
        const ordered = node.parentElement && node.parentElement.tagName === 'OL';
        push(ordered ? `${[...node.parentElement.children].indexOf(node) + 1}. ` : '• ', s);
      }
      if ((tag === 'TD' || tag === 'TH') && node.previousElementSibling) push(' · ', s);
      const style = {
        bold: s.bold || /^(STRONG|B|TH|H[1-6])$/.test(tag),
        italic: s.italic || /^(EM|I)$/.test(tag),
        link: tag === 'A' ? link(node.getAttribute('href') || '') : s.link,
      };
      node.childNodes.forEach(c => walk(c, style));
      if (!block) return;
      flush();
      // Word pastes its second-level bullet as a literal "o".
      if (/MsoList/.test(node.className) && out.length) {
        const first = out[out.length - 1][0];
        first.text = first.text.replace(/^o (?=\S)/, '◦ ');
      }
    };
    if (root) root.childNodes.forEach(c => walk(c, { bold: false, italic: false, link: null }));
    flush();
    return out;
  };

  const fileRows = table => [...(table ? table.querySelectorAll('tr') : [])].flatMap(tr => {
    const td = cells(tr);
    const a = td[0] && td[0].querySelector('a[href]');
    const p = path(a);
    if (!p) return [];
    const icon = ((td[0].querySelector('img') || { getAttribute: () => '' }).getAttribute('src') || '').split('/').pop();
    const type = (icon.match(/^ikon-(\w+)\./) || [])[1] || null;
    return [{
      path: p, name: text(a), type,
      kind: icon.startsWith('folder') ? 'folder' : icon.startsWith('link') ? 'link' : 'file',
      size: text(td[1]), date: dates(text(td[2]))[0] || null,
    }];
  });

  return {
    courses(doc) {
      const tree = doc.querySelector('.menuErisimAgaci');
      if (!tree) throw new Error('layout');
      return [...tree.querySelectorAll('a[href*="/Sinif/"]')].flatMap(a => {
        const p = path(a);
        const li = a.closest('li');
        const outer = li && li.parentElement.closest('li');
        return p ? [{ path: p, className: text(a), code: text(outer && outer.querySelector('span[id^="eae"]')) }] : [];
      });
    },

    announcements(doc) {
      return [...main(doc).querySelectorAll('.duyuruGoruntule')].flatMap(el => {
        const a = el.querySelector('h2 a');
        const p = path(a);
        if (!p) return [];
        const body = el.querySelector('.icerik').cloneNode(true);
        const course = body.querySelector('span strong');
        const cls = body.querySelector('a[href^="/Sinif/"]');
        const result = { path: p, title: text(a), course: course ? text(course) : null, className: cls ? text(cls) : null };
        // Everything after the first <br> is the excerpt when the course line is present.
        if (cls) while (body.firstChild && body.firstChild.nodeName !== 'BR') body.firstChild.remove();
        body.querySelectorAll('.tarih').forEach(e => e.remove());
        const stamps = [...el.querySelectorAll('span.tarih')].map(text);
        return [{
          ...result,
          excerpt: unescapeTwice(text(body)),
          date: dates(stamps.join(' '))[0] || null,
          author: stamps.filter(s => s && !dates(s).length).pop() || null,
        }];
      });
    },

    announcement(doc) {
      const root = main(doc);
      const el = root.querySelector('.duyuruGoruntule');
      return {
        title: title(root),
        date: dates(text(el.querySelector('span[id$="lblBaslangic"]')))[0] || null,
        author: text(el.querySelector('span[id$="lbKullanici"]')) || null,
        body: paragraphs(el.querySelector('.icerik')),
      };
    },

    assignments(doc) {
      return [...main(doc).querySelectorAll('table[id$="gvOdevListesi"] td')].flatMap(td => {
        const a = td.querySelector('h2 a');
        const p = path(a);
        if (!p) return [];
        const range = dates(td.textContent);
        const counts = [...td.querySelectorAll('strong.uyari')].map(e => parseInt(text(e), 10)).filter(Number.isFinite);
        const course = [...td.querySelectorAll('a:not([href])')].map(text).find(Boolean);
        const cls = [...td.querySelectorAll('a[href]')].find(e => /^\/Sinif\/[\d.]+$/.test(e.getAttribute('href')));
        return [{
          path: p, title: text(a), course: course || null, className: cls ? text(cls) : null,
          start: range[0] || null, end: range[1] || null,
          requiredFiles: counts[0] ?? null, uploadedFiles: counts[1] ?? null,
          canSubmit: !!td.querySelector('a[href$="/OdevGonder"]'),
        }];
      });
    },

    assignment(doc) {
      const root = main(doc);
      const form = root.querySelector('.form2');
      const range = [...form.querySelectorAll('table .data_field')].map(e => dates(text(e))[0] || null);
      return {
        title: title(root), start: range[0] || null, end: range[1] || null,
        canSubmit: !!form.querySelector('a[href$="/OdevGonder"]'),
        body: paragraphs([...form.children].find(e => e.classList.contains('data_field'))),
        files: fileRows(form.querySelector('table[id$="gvDosyalar"]')),
        requirements: [...form.querySelectorAll('table[id$="gvOdevDosyaTipleri"] tr')].flatMap(tr => {
          const td = cells(tr);
          if (td.length < 2) return [];
          const name = text(td[0].querySelector('strong'));
          return [{ label: name || text(td[0]), value: text(td[1]).replace(/\*/g, '').replace(/;\s*$/, '').replace(/;/g, ', ') }];
        }),
      };
    },

    files(doc) {
      const box = main(doc).querySelector('.dosyaSistemi');
      if (!box) throw new Error('layout');
      return fileRows(box.querySelector('table.data'));
    },

    grades(doc) {
      const scripts = [...doc.scripts].map(s => s.textContent).join('\n').split("getElementById('").slice(1);
      const items = [];
      let average = null;
      for (const tr of main(doc).querySelectorAll('table.data tr')) {
        const td = cells(tr);
        if (td.length < 2) continue;
        const span = td[0].querySelector('span[id^="eas"]');
        if (!span) { average = { label: text(td[0]), value: text(td[1]) }; continue; }
        const script = scripts.find(s => s.startsWith(span.id + "'")) || '';
        const value = text(td[1]);
        items.push({
          id: span.id, name: text(span), value: value && value !== '-' ? value : null, note: text(td[2]) || null,
          stats: [...script.matchAll(/<strong>([^<]*)<\/strong>\s*<span>([^<]*)<\/span>/g)].map(([, l, v]) => ({ label: clean(l), value: clean(v) })),
        });
      }
      return { items, average };
    },

    attendance(doc) {
      return [...main(doc).querySelectorAll('table.data')].flatMap(table => {
        const rows = [...table.querySelectorAll('tr')];
        const heads = rows.length ? [...rows[0].querySelectorAll('th')].map(text) : [];
        const data = rows.map(cells).filter(r => r.length > 1).map(r => r.map(text));
        if (heads.length < 2 || !data.length) return [];
        const items = data.length === 1 && heads.length > 2
          ? data[0].slice(1).map((v, i) => ({ label: heads[i + 1], value: v }))
          : data.map(r => ({ label: r[0], value: r.slice(1).map((v, i) => (r.length > 2 ? `${heads[i + 1]}: ${v}` : v)).join('\n') }));
        const box = table.closest('div');
        return [{ title: text(box && box.querySelector('h4')), items }];
      });
    },

    info(doc) {
      const root = main(doc);
      const sections = [...root.querySelectorAll('table.formAbetGoster')].map(table => {
        let head = table.previousElementSibling;
        while (head && head.tagName !== 'H2') head = head.previousElementSibling;
        const items = [];
        let columns = null;
        for (const tr of table.querySelectorAll('tr')) {
          const td = cells(tr);
          if (td.length === 6) {
            if (td[2].querySelector('strong')) columns = td.map(text);
            else if (columns) td.slice(2).forEach((c, i) => { if (!/^-?$/.test(text(c))) items.push({ label: columns[i + 2], value: text(c) }); });
          } else if (td.length > 1 && !td.every(c => c.querySelector('strong'))) {
            const label = td.length === 3 ? text(td[0]) : text(td[0]) || text(td[1]);
            const lines = paragraphs(td[td.length - 1]).map(p => p.map(r => r.text).join('')).join('\n');
            if (label && lines) items.push({ label, value: lines });
          }
        }
        return { title: text(head), items };
      }).filter(s => s.items.length);
      const first = root.querySelector('table.formAbetGoster');
      const names = first && first.rows[1] ? text(first.rows[1].cells[first.rows[1].cells.length - 1]) : '';
      return { name: names || null, sections };
    },
  };
})();
