/* Standalone session-only design study. No production imports or storage. */
const $ = selector => document.querySelector(selector);
const pages = new Map([
  ['journal', [
    { text: 'Leave a little space before the day begins. The useful thought is usually quieter than the plan.', depth: 0 },
    { text: 'A walk before opening the inbox. Light on the pavement, the bakery just opening.\nI want the journal to hold the texture of a day, not only its outcomes.', depth: 0 },
    { text: 'Something to carry into [[Small observations]]: pay attention before trying to organize.', depth: 1 },
    { text: 'یک فکر کوچک: لازم نیست هر یادداشت به یک پروژه تبدیل شود.\nKeep the original words; let the connections arrive later.', depth: 2 },
    { text: 'Send Mina the two paragraphs from yesterday — not the whole plan.', depth: 0, task: true, done: false },
    { text: 'Reading [[The shape of a day]] over coffee. There is a difference between making room and leaving things empty.', depth: 0 },
    { text: 'Evening note / یادداشت عصر\nامروز میان نوشتن و مرتب‌کردن، نوشتن را انتخاب کردم. A longer mixed-script sentence can stay here without becoming a control panel: آرام، روشن، و قابل بازگشت — one thought at a time.', depth: 0 },
    { text: '', depth: 0 },
  ]],
  ['Small observations', [{ text:'Not everything needs a category. A page can begin with one useful sentence.', depth:0 }, {text:'از همین‌جا شروع کن. The draft stays here when you return to the journal.', depth:1}]],
  ['The shape of a day', [{text:'A small collection of moments, not a dashboard of outcomes.',depth:0}, {text:'Morning light · a conversation · a sentence worth keeping.',depth:1}]],
]);
const fa = {
 navigation:'راه‌یابی', notebook:'دفتر روزانه', close:'بستن', oneGraph:'یک گراف ساختگی · بدون دسترسی به فایل',
 navHint:'Escape شما را به محل نوشتن برمی‌گرداند. Ctrl+\\ راه‌یابی را باز می‌کند.',
 preview:'نمونهٔ آزمایشی · فقط این نشست', previewHeading:'کنترل‌های پیش‌نمایش', language:'زبان رابط', calendar:'گاه‌شماری', theme:'ظاهر', simulation:'شبیه‌سازی وضعیت پیش‌نویس',
 disclosure:'نمونهٔ مستقل با داده‌های ساختگی. متن فقط در این زبانه می‌ماند؛ بارگذاری دوباره آن را از بین می‌برد. بدون گراف، IPC، ترجیحات یا ذخیره روی دیسک.',
 nativeLimit:'فقط تایپ، انتخاب متن و ورودی چندخطی بومی. Enter سطر تازه و Tab جابه‌جایی تمرکز است. موتور طرح‌واره، ذخیره و بازیابی واقعی، جست‌وجو یا تأیید IME نداریم.',
 paragraph:'این بند', actionHint:'Ctrl+. ابزار این بند را باز می‌کند. Ctrl+Enter پیوند زیر مکان‌نما را باز می‌کند. Escape به متن برمی‌گردد.',
 outlineLimit:'ساختار بندها نمایشی است؛ شکستن، تورفتگی، جابه‌جایی و حذف بند پیاده نشده‌اند.',
 endnote:'کمی جا برای فکر بعدی.', draftDetails:'جزئیات پیش‌نویس', comparison:'مقایسه کنید؛ بازنویسی نکنید', older:'نسخهٔ ساختگی قدیمی‌تر (فقط خواندنی)', current:'متن فعلی نشست (فقط خواندنی)', keep:'نگه‌داشتن متن فعلی · پایان شبیه‌سازی', resolve:'شبیه‌سازی تأیید · نگه‌داشتن متن',
};
const en = Object.fromEntries([...document.querySelectorAll('[data-copy]')].map(el => [el.dataset.copy, el.textContent]));
let page = 'journal', language = 'en', calendar = 'gregory', theme = 'light', simulation = 'ready';
let activeRow = 0, composition = false, modalReturn = null;
const positions = new Map();
const translate = (english, persian) => language === 'fa' ? persian : english;
function dateLabel() {
  return new Intl.DateTimeFormat(language === 'fa' ? 'fa-IR' : 'en-GB', {calendar, timeZone:'UTC', year:'numeric', month:'long', day:'numeric'}).format(new Date('2026-11-13T12:00:00Z'));
}
function size(input) { input.style.height = '0px'; input.style.height = `${input.scrollHeight}px`; }
function remember(input) { positions.set(input, [input.selectionStart, input.selectionEnd, input.selectionDirection]); }
function editAt(index) { const input = document.querySelectorAll('.writing')[index]; input?.focus(); return input; }
function openDialog(id, origin = document.activeElement) {
  if (document.querySelector('dialog[open]')) return;
  if (origin?.matches('.writing')) remember(origin);
  modalReturn = origin;
  const dialog = $(`#${id}`);
  dialog.showModal();
  if (id === 'navigation') { $('#nav-toggle').setAttribute('aria-expanded', 'true'); dialog.querySelector('[aria-current]')?.focus(); }
  else dialog.querySelector('[data-close]').focus();
}
function closeDialog(dialog, restore = true) {
  dialog.close(); $('#nav-toggle').setAttribute('aria-expanded', 'false');
  const target = modalReturn; modalReturn = null;
  if (restore && target?.isConnected) {
    target.focus({preventScroll:true});
    if (positions.has(target)) target.setSelectionRange(...positions.get(target));
  } else if (restore) editAt(activeRow);
}
function updateHeading() {
  $('#page-kind').textContent = page === 'journal' ? translate('JOURNAL', 'روزانه') : translate('PAGE', 'صفحه');
  $('#page-title').textContent = page === 'journal' ? dateLabel() : page;
  $('#weekday').textContent = page === 'journal' ? translate('Friday · Today', 'جمعه · امروز') : translate('Field notebook / linked page', 'دفتر روزانه / صفحهٔ پیوندشده');
  $('#page-list').replaceChildren();
  for (const key of pages.keys()) {
    const button = document.createElement('button'); button.textContent = key === 'journal' ? translate('Today’s journal', 'روزانهٔ امروز') : key;
    if (key === page) button.setAttribute('aria-current', 'page');
    button.onclick = () => navigate(key); $('#page-list').append(button);
  }
}
function navigate(key) {
  const dialog = document.querySelector('dialog[open]'); if (dialog) closeDialog(dialog, false);
  page = key; activeRow = 0; renderWriting(); updateHeading(); editAt(0);
}
function renderWriting() {
  $('#outline').replaceChildren();
  pages.get(page).forEach((block, index) => {
    const row = document.createElement('div'); row.className = 'row'; row.classList.toggle('done', !!block.done); row.style.setProperty('--depth', block.depth); row.dataset.depth = block.depth;
    const margin = document.createElement('div'); margin.className = 'task-marker';
    if (block.task) {
      const check = document.createElement('input'); check.type = 'checkbox'; check.checked = block.done; check.setAttribute('aria-label', translate('Complete task', 'انجام کار'));
      check.onchange = () => { block.done = check.checked; row.classList.toggle('done', block.done); updateSafety(); }; margin.append(check);
    }
    const button = document.createElement('button'); button.className = 'marker'; button.textContent = '·'; button.setAttribute('aria-label', translate(`Actions for paragraph ${index + 1}`, `ابزار بند ${index + 1}`)); button.title = translate('Paragraph actions · Ctrl+.', 'ابزار بند · Ctrl+.'); button.setAttribute('aria-haspopup','dialog');
    button.onclick = () => { activeRow = index; blockActions(button); }; margin.append(button);
    const input = document.createElement('textarea'); input.className = 'writing'; input.rows = 1; input.dir = 'auto'; input.value = block.text; input.spellcheck = false;
    input.setAttribute('aria-label', translate(`Paragraph ${index + 1}`, `بند ${index + 1}`)); input.placeholder = translate('Write something…', 'چیزی بنویسید…');
    input.onfocus = () => { activeRow = index; };
    input.oninput = () => { block.text = input.value; size(input); updateSafety(); };
    input.onselect = () => remember(input);
    input.addEventListener('compositionstart', () => { composition = true; });
    input.addEventListener('compositionend', () => { composition = false; block.text = input.value; size(input); });
    row.append(margin, input); $('#outline').append(row); size(input);
  });
}
function links(text) { return [...text.matchAll(/\[\[([^\]\n]+)\]\]/g)]; }
function blockActions(origin) {
  const block = pages.get(page)[activeRow]; $('#block-excerpt').textContent = block.text || translate('Empty paragraph', 'بند خالی');
  $('#task-action').textContent = block.task ? translate('Make ordinary text', 'تبدیل به متن معمولی') : translate('Make a task', 'تبدیل به کار');
  $('#link-actions').replaceChildren();
  for (const match of links(block.text)) {
    const button = document.createElement('button'); button.textContent = translate('Open ', 'باز کردن ') + `[[${match[1]}]]`;
    button.disabled = !pages.has(match[1]); if (button.disabled) button.title = 'Only the two seeded pages are available';
    button.onclick = () => navigate(match[1]); $('#link-actions').append(button);
  }
  openDialog('actions', origin);
}
const messages = {
 ready: ['Session draft · not saved to disk', 'پیش‌نویس نشست · روی دیسک ذخیره نشده'],
 pending: ['Pending (simulation). Your text is still in this tab; no save has been acknowledged.', 'در انتظار (شبیه‌سازی). متن در این زبانه است؛ ذخیره تأیید نشده است.'],
 failed: ['Save failed (simulation). Your draft is retained in this tab, not on disk. Review before leaving.', 'ذخیره ناموفق (شبیه‌سازی). پیش‌نویس در این زبانه است، نه دیسک. پیش از خروج بررسی کنید.'],
 uncertain: ['Save uncertain (simulation). Nothing is acknowledged. Keep your draft and review; do not assume a retry is safe.', 'ذخیره نامعلوم (شبیه‌سازی). چیزی تأیید نشده است. پیش‌نویس را نگه دارید و بررسی کنید.'],
 recovery: ['Recovery needs review (simulation). Compare the older sample with your current text. Nothing is restored automatically.', 'بازیابی نیاز به بررسی دارد (شبیه‌سازی). نمونهٔ قدیمی را با متن فعلی مقایسه کنید؛ چیزی خودکار بازیابی نمی‌شود.'],
};
function updateSafety() {
  const problem = simulation !== 'ready';
  $('#save-state').textContent = translate(problem ? 'Draft needs attention' : 'Session draft', problem ? 'پیش‌نویس نیاز به بررسی دارد' : 'پیش‌نویس نشست');
  $('#save-state').classList.toggle('problem', problem);
  $('#safety').hidden = !problem; $('#safety').replaceChildren();
  const p = document.createElement('p'); p.textContent = translate(...messages[simulation]); $('#safety').append(p);
  if (problem) { const button = document.createElement('button'); button.textContent = translate('Review draft', 'بررسی پیش‌نویس'); button.onclick = () => trust(button); $('#safety').append(button); }
  $('#trust-state').textContent = translate(...messages[simulation]);
}
function trust(origin) {
  $('#comparison').hidden = simulation !== 'recovery'; $('#resolve').hidden = simulation === 'recovery' || simulation === 'ready';
  $('#older').value = 'A walk before opening the inbox. [Older synthetic sample — not a disk snapshot]';
  $('#current').value = pages.get(page)[activeRow]?.text || pages.get(page)[0].text;
  openDialog('trust', origin);
}
function presentation() {
  document.documentElement.lang = language; document.documentElement.dir = language === 'fa' ? 'rtl' : 'ltr'; document.documentElement.dataset.theme = theme;
  for (const el of document.querySelectorAll('[data-copy]')) el.textContent = language === 'fa' ? fa[el.dataset.copy] : en[el.dataset.copy];
  document.querySelectorAll('.writing').forEach((input, index) => { input.setAttribute('aria-label',translate(`Paragraph ${index+1}`,`بند ${index+1}`)); input.placeholder=translate('Write something…','چیزی بنویسید…'); size(input); });
  document.querySelectorAll('.marker').forEach((button,index) => button.setAttribute('aria-label',translate(`Actions for paragraph ${index+1}`,`ابزار بند ${index+1}`)));
  document.querySelectorAll('.task-marker input').forEach(input => input.setAttribute('aria-label',translate('Complete task','انجام کار')));
  updateHeading(); updateSafety();
}
$('#nav-toggle').onclick = () => openDialog('navigation');
$('#preview-toggle').onclick = () => openDialog('preview');
$('#save-state').onclick = () => trust($('#save-state'));
for (const dialog of document.querySelectorAll('dialog')) {
  dialog.querySelector('[data-close]').onclick = () => closeDialog(dialog);
  dialog.addEventListener('cancel', event => { event.preventDefault(); closeDialog(dialog); });
  dialog.addEventListener('click', event => { if (event.target === dialog) { const r=dialog.getBoundingClientRect(); if(event.clientX<r.left || event.clientX>r.right || event.clientY<r.top || event.clientY>r.bottom) closeDialog(dialog); } });
}
$('#task-action').onclick = () => {
  const index=activeRow, block=pages.get(page)[index]; block.task=!block.task; block.done=false;
  closeDialog($('#actions'),false); renderWriting(); editAt(index); updateSafety();
};
$('#language').onchange = event => { language=event.target.value; presentation(); };
$('#calendar').onchange = event => { calendar=event.target.value; updateHeading(); };
$('#theme').onchange = event => { theme=event.target.value; presentation(); };
$('#simulation').onchange = event => { simulation=event.target.value; updateSafety(); };
for (const id of ['resolve','keep-current']) $(`#${id}`).onclick = () => { simulation='ready'; $('#simulation').value='ready'; updateSafety(); closeDialog($('#trust')); };
document.addEventListener('keydown', event => {
  if (event.isComposing || composition || event.keyCode === 229) return;
  const open = document.querySelector('dialog[open]');
  if (event.key === 'Escape' && !open && event.target.matches('.writing')) { event.preventDefault(); remember(event.target); event.target.closest('.row').querySelector('.marker').focus(); return; }
  if (!(event.ctrlKey || event.metaKey)) return;
  if (event.key === '\\') { event.preventDefault(); if (open?.id === 'navigation') closeDialog(open); else if (!open) openDialog('navigation'); }
  if (!open && event.target.matches('.writing')) {
    // WebKitGTK's bare WebView does not bind Ctrl+Z. Delegate to the browser's
    // native text undo stack; never replace values or implement block history.
    if (event.key.toLowerCase() === 'z' || event.key.toLowerCase() === 'y') {
      event.preventDefault(); document.execCommand(event.shiftKey || event.key.toLowerCase() === 'y' ? 'redo' : 'undo'); return;
    }
    if (event.key === '.') { event.preventDefault(); blockActions(event.target); }
    if (event.key === 'Enter') { const match=links(event.target.value).find(m => event.target.selectionStart>=m.index && event.target.selectionStart<=m.index+m[0].length); if(match && pages.has(match[1])) { event.preventDefault(); navigate(match[1]); } }
  }
});
addEventListener('resize', () => document.querySelectorAll('.writing').forEach(size));
renderWriting(); presentation();
