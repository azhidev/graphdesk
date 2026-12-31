// Synthetic visual study only. No imports, requests, storage, IPC or real mutations.
const params = new URLSearchParams(location.search);
let lang = params.get('lang') === 'fa' ? 'fa' : 'en';
let theme = params.get('theme') === 'dark' ? 'dark' : 'light';
let view = ['habits', 'states'].includes(params.get('view')) ? params.get('view') : 'journal';
let listState = 'ready', activeFilter = 'all', navOpen = false, panel = null, floating = null;
let dirty = false, outcome = 'idle', pendingDeparture = null, returnTarget = null, modalReturn = null;
const app = document.querySelector('#app'), float = document.querySelector('#floating'), modal = document.querySelector('#discard');
const t = (en, fa) => lang === 'fa' ? fa : en;
const esc = value => String(value).replace(/[&<>"']/g, c => ({ '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;' })[c]);
const icons = { panel:'M3 3h14v14H3z M8 3v14', journal:'M4 3h12v14H4z M4 7h12 M7 2v3 M13 2v3', plus:'M10 4v12 M4 10h12', tasks:'M3 3h14v14H3z M6 10l3 3 5-6', search:'M14 14l4 4 M15 9a6 6 0 1 1-12 0 6 6 0 0 1 12 0', habit:'M4 10a6 6 0 1 0 6-6 M10 2v4 M8 4h4 M7 10l2 2 4-4', page:'M5 2h7l3 3v13H5z M8 9h4 M8 12h4', left:'M15 10H4 M9 5l-5 5 5 5', right:'M5 10h11 M11 5l5 5-5 5', more:'M4 10h.1 M10 10h.1 M16 10h.1', close:'M5 5l10 10 M15 5L5 15', settings:'M3 6h14 M3 14h14 M7 3v6 M13 11v6' };
const icon = name => `<svg class="icon ${['left','right'].includes(name) ? 'direction' : ''}" viewBox="0 0 20 20" aria-hidden="true"><path d="${icons[name]}"/></svg>`;
const more = (id, kind='habit') => `<button id="${id}" class="icon-button quiet" data-menu="${kind}" aria-haspopup="menu" aria-expanded="false" aria-controls="floating" aria-label="${t('Actions for this '+kind,'کنش‌های '+(kind === 'habit' ? 'عادت' : 'بلوک'))}">${icon('more')}</button>`;
const habitNames = () => [t('Read a few pages','چند صفحه مطالعه'), t('Weekly review · مرور هفتگی','مرور هفتگی · Weekly review'), t('Less late-night scrolling','کاهش مرور شبانه')];
function header() {
  return `<div class="review" aria-label="Preview controls"><strong class="review-title">SYNTHETIC PREVIEW</strong><span class="scope">${t('Demo values · no graph access or persistence','دادهٔ نمایشی · بدون دسترسی به گراف یا ذخیره‌سازی')}</span><label>${t('View','نما')}<select id="view"><option value="journal">${t('Journal','روزانه')}</option><option value="habits">${t('Habits','عادت‌ها')}</option><option value="states">${t('State sheet','حالت‌ها')}</option></select></label><label>${t('Language','زبان')}<select id="language"><option value="en">English</option><option value="fa">فارسی</option></select></label><label>${t('Theme','پوسته')}<select id="theme"><option value="light">${t('Light','روشن')}</option><option value="dark">${t('Dark','تیره')}</option></select></label></div>
  <header class="header"><div class="header-group"><button id="nav-toggle" class="icon-button quiet" data-action="nav" aria-label="${t('Workspace navigation','پیمایش فضای کار')}" aria-controls="sidebar" aria-expanded="${navOpen}">${icon('panel')}</button><span class="brand-mark" aria-hidden="true">▦</span><span class="brand">GraphDesk</span><span class="divider"></span><span class="graph"><span class="avatar">S</span><bdi>Studio demo</bdi></span></div><div class="header-group"><span class="save">${t('Editor: saved · demo','ویرایشگر: ذخیره‌شده · نمونه')}</span><div class="actions history-nav"><button class="icon-button quiet" disabled aria-label="Back">${icon('left')}</button><button class="icon-button quiet" disabled aria-label="Forward">${icon('right')}</button></div><button class="jump quiet" disabled>${t('Go to page','رفتن به صفحه')}<kbd>Ctrl P</kbd></button></div></header>`;
}
function sidebar() {
  const link = (name, fa, glyph, dest, extra='') => `<a href="?view=${dest}&lang=${lang}&theme=${theme}" data-view="${dest}" ${view === dest ? 'aria-current="page"' : ''}>${icon(glyph)}<span>${t(name,fa)}</span>${extra}</a>`;
  return `<button class="nav-scrim" data-action="nav" tabindex="-1" aria-label="${t('Close navigation','بستن پیمایش')}"></button><aside class="sidebar" id="sidebar"><div><p class="eyebrow">${t('WORKSPACE','فضای کار')}</p><nav class="nav" aria-label="${t('Workspace','فضای کار')}">${link('Journal','روزانه','journal','journal',`<span class="tag">${t('Today','امروز')}</span>`)}<button disabled>${icon('plus')}${t('Capture today','یادداشت امروز')}</button><button disabled>${icon('tasks')}${t('Tasks','کارها')}</button><button disabled>${icon('search')}${t('Search','جست‌وجو')}</button>${link('Habits','عادت‌ها','habit','habits')}</nav></div><hr><div><p class="eyebrow">${t('JOURNAL DATE','تاریخ روزانه')}</p><div class="nav"><button disabled>${icon('journal')}<bdi>${t('November 11, 2026','۲۰ آبان ۱۴۰۵')}</bdi></button></div></div><div><p class="eyebrow">${t('PAGES','صفحه‌ها')}</p><div class="nav"><button disabled>${icon('page')}<bdi>Project Atlas</bdi></button><button disabled>${icon('page')}${t('Reading notes','یادداشت‌های مطالعه')}</button><button disabled>${icon('page')}${t('Weekly review','مرور هفتگی')}</button></div></div><div class="bottom nav"><button disabled>${icon('settings')}${t('Settings','تنظیمات')}</button></div></aside>`;
}
function journal() {
  return `<article class="page"><div class="page-heading"><h1>${t('November 11, 2026','۲۰ آبان ۱۴۰۵')}</h1></div><nav class="date-nav actions" aria-label="${t('Journal date','تاریخ روزانه')}"><button class="quiet" disabled>${t('Previous day','روز قبل')}</button><button class="quiet" disabled>${t('Today','امروز')}</button><button class="quiet" disabled>${t('Next day','روز بعد')}</button></nav><div class="editor-tools"><div class="actions"><button class="quiet" disabled>${t('Undo','واگرد')}</button><button class="quiet" disabled>${t('Redo','از نو')}</button></div><div class="actions"><button class="quiet" disabled>${t('Rename','تغییر نام')}</button>${more('block-menu','block')}</div></div><div class="outline" aria-label="${t('Demo journal blocks','بلوک‌های نمایشی')}">
  <div class="block"><span class="marker">•</span><p dir="auto">${t('A quieter start. Make space for the work that matters.','شروعی آرام‌تر؛ برای کارهای مهم جا باز کنیم.')}</p></div>
  <div class="block"><span class="marker">▾</span><p dir="auto">${t('Project Atlas — a small, deliberate next step.','پروژه Atlas — یک قدم کوچک و سنجیده.')}</p></div>
  <div class="block level1"><span class="marker">•</span><span class="task">TODO</span><p dir="auto">${t('Review the navigation hierarchy before adding detail.','پیش از افزودن جزئیات، سلسله‌مراتب پیمایش را مرور کنیم.')}</p></div>
  <div class="block level1"><span class="marker">▾</span><p dir="auto">${t('یادداشت فارسی: تمرکز بر خوانایی، نه تزئین.','English notes: keep the content, not the chrome, in focus.')}</p></div>
  <div class="block level2"><span class="marker">•</span><p dir="auto">${t('English inside فارسی — preserve the shared outline edge.','متن فارسی با English و عدد ۱۲۳؛ حفظ ساختار مشترک.')}</p></div>
  <div class="block selected level1"><span class="marker">•</span><textarea id="demo-editor" rows="3" aria-label="${t('Synthetic block text, not saved','متن نمایشی، ذخیره نمی‌شود')}" dir="auto">${t('Leave room to think.\nمرور امروز: خواندن، نوشتن، و یک قدم بعدی.','یادداشت امروز با واژهٔ GraphDesk و عدد ۱۲۳.\nA little more room to think.')}</textarea></div>
  <div class="block"><span class="marker">•</span><p dir="auto">${t('Read a few pages, then capture one useful idea.','چند صفحه بخوانیم؛ سپس یک ایدهٔ مفید یادداشت کنیم.')}</p></div>
  </div><details class="backlinks"><summary>${t('Backlinks · 1','پیوندهای ورودی · ۱')}</summary><p>Weekly review → ${t('A little progress, every day.','هر روز، کمی پیشرفت.')}</p></details></article>`;
}
function feedback(state, sheet=false) {
  const btn = (action, en, fa) => `<button data-action="${action}" ${sheet ? 'disabled' : ''}>${t(en,fa)}</button>`;
  if (state === 'searching') return `<div class="feedback" role="status"><span>${t('Searching for matching habits…','در حال جست‌وجوی عادت‌های مطابق…')}<br><small>${t('No final result yet.','هنوز نتیجه نهایی نیست.')}</small></span>${btn('stop','Stop search','توقف جست‌وجو')}</div>`;
  if (state === 'paused') return `<div class="feedback" role="status"><span>${t('Search incomplete. More habits remain to be checked.','جستجو هنوز کامل نشده. عادت‌های بیشتری برای بررسی باقی مانده‌اند.')}</span>${btn('continue','Continue search','ادامهٔ جستجو')}</div>`;
  if (state === 'stopped') return `<div class="feedback" role="status"><span>${t('Search stopped. Continue from where you left off.','جستجو متوقف شد. می‌توانید از همان‌جا ادامه دهید.')}</span>${btn('continue','Continue search','ادامهٔ جستجو')}</div>`;
  if (state === 'error') return `<div class="feedback error" role="alert"><span>${t('Could not refresh. These results may be out of date.','تازه‌سازی انجام نشد. ممکن است این نتایج به‌روز نباشند.')}</span>${btn('refresh','Try again','تلاش دوباره')}</div>`;
  return `<div class="feedback"><span>${t('As of Nov 11, 09:30 · Asia/Tehran · demo','وضعیت در ۲۰ آبان، ۰۹:۳۰ · Asia/Tehran · نمونه')}</span></div>`;
}
function habits() {
  const names = habitNames();
  const rows=names.map((name,i)=> {
    if(activeFilter === 'archived' || (activeFilter === 'due' && i === 1)) return '';
    const status = i === 0
      ? `<span class="status">${t('Due','سررسید')}</span><span>· <bdi>${t('Today, 09:00','امروز، ۰۹:۰۰')}</bdi> · ${t('Every day · Fixed','هر روز · ثابت')}</span>`
      : i === 1 ? `<span>${t('Next occurrence','نوبت بعد')}</span><span>· <bdi>${t('Fri, Nov 13, 10:00','جمعه، ۲۲ آبان، ۱۰:۰۰')}</bdi></span>`
      : `<span>${t('Negative · no schedule','منفی · بدون برنامه')}</span>`;
    return `<li class="habit"><div class="habit-main"><button id="habit-${i}" class="habit-title" data-history="${i}"><bdi dir="auto">${name}</bdi></button><div class="habit-meta">${status}</div>${i === 2 ? `<p class="hint">${t('Unreported periods are unknown, not success.','بازه‌های گزارش‌نشده نامشخص‌اند، نه موفقیت.')}</p>` : ''}</div><div class="habit-actions"><button id="event-${i}" ${i === 0 ? 'class="primary"' : ''} data-${i === 2 ? 'event' : 'complete'}="${i}">${i === 2 ? t('Record lapse','ثبت لغزش') : t('Complete','تکمیل')}</button>${more('menu-'+i)}</div></li>`;
  }).join('');
  const stateNames={ready:t('Ready','آماده'),searching:t('Searching','در حال جستجو'),paused:t('Search incomplete','جستجو هنوز کامل نشده'),empty:t('Search complete, no matches','جستجو کامل شد، بدون نتیجه'),error:t('Could not refresh','تازه‌سازی انجام نشد')};
  return `<article class="page">
    <div class="page-heading"><h1>${t('Habits','عادت‌ها')}</h1><button id="new-habit" class="primary" data-action="new">${t('New habit','عادت جدید')}</button></div>
    <p class="subtitle">${t('A small practice, one occurrence at a time.','یک تمرین کوچک، هر بار یک نوبت.')}</p>
    <nav class="filters" aria-label="${t('Habit filters','فیلتر عادت‌ها')}">${[['due',t('Due and negative','سررسید و منفی')],['all',t('Active habits','عادت‌های فعال')],['archived',t('Archived','بایگانی‌شده')]].map(([key,label])=>`<button aria-pressed="${activeFilter===key}" data-filter="${key}">${label}</button>`).join('')}</nav>
    <div id="list-feedback">${feedback(listState)}</div>
    <div id="list-body">${listState === 'empty' || (activeFilter === 'archived' && listState === 'ready') ? empty() : `<ul class="list">${rows}</ul>`}</div>
    <div class="list-footer"><span class="hint">${t('Filters include habits across this graph.','فیلترها عادت‌های سراسر این گراف را در بر می‌گیرند.')}</span><button class="quiet" data-action="refresh">${t('Refresh from the beginning','تازه‌سازی از ابتدا')}</button></div>
    <div id="toast" role="status"></div>
    <details class="review-states"><summary>${t('Preview only: simulate list feedback','فقط پیش‌نمایش: نمایش حالت‌های فهرست')}</summary><label>${t('Synthetic state','حالت نمایشی')}<select id="list-state">${Object.entries(stateNames).map(([key,label])=>`<option value="${key}" ${key===listState?'selected':''}>${label}</option>`).join('')}</select></label></details>
  </article>`;
}
function empty() { return `<div class="empty"><h3>${t('No matching habits','عادتی مطابق نیست')}</h3><p>${t('Search complete for this filter. Try another filter or create a habit.','بررسی این فیلتر کامل است. فیلتر دیگری را انتخاب کنید یا عادتی بسازید.')}</p><button class="primary" data-action="new">${t('New habit','عادت جدید')}</button></div>`; }
function stateSheet() { return `<article class="page"><h1>${t('Honest feedback, one place','بازخورد روشن، در یک جای ثابت')}</h1><p class="subtitle">${t('Synthetic state examples, not a running search.','نمونهٔ حالت‌ها؛ جست‌وجویی در حال اجرا نیست.')}</p><div class="state-sheet">${[['searching','Searching','در حال جستجو'],['paused','Search incomplete','جستجو هنوز کامل نشده'],['empty','Search complete','جستجو کامل شد'],['error','Could not refresh','تازه‌سازی انجام نشد']].map(([s,en,fa]) => `<section class="state-example"><h2>${t(en,fa)}</h2>${s === 'empty' ? empty() : feedback(s,true)}${s === 'error' ? `<p class="hint">${t('Your previous results are still shown. Refresh to check for changes.','نتایج قبلی همچنان نمایش داده می‌شوند. برای بررسی تغییرات، تازه‌سازی کنید.')}</p>` : ''}</section>`).join('')}</div></article>`; }
function render() {
  document.documentElement.lang = lang; document.documentElement.dir = lang === 'fa' ? 'rtl' : 'ltr'; document.documentElement.dataset.theme = theme;
  app.innerHTML = header()+`<div class="layout ${navOpen ? 'nav-open' : ''}" id="layout">${sidebar()}<main class="main">${view === 'journal' ? journal() : view === 'habits' ? habits() : stateSheet()}</main></div>`;
  document.querySelector('#view').value=view; document.querySelector('#language').value=lang; document.querySelector('#theme').value=theme;
  measureChrome();
}
function timestamp(label, {event=false, boundary=false}={}) {
  return `<fieldset class="timestamp"><legend>${label}</legend>
    ${event ? `<div class="timestamp-tools"><button type="button" class="quiet" data-action="now">${t('Now','اکنون')}</button></div>` : ''}
    <label>${t('Calendar','تقویم')}<select class="calendar-choice"><option value="jalali" ${lang === 'fa' ? 'selected' : ''}>${t('Jalali','جلالی')}</option><option value="gregorian" ${lang === 'en' ? 'selected' : ''}>${t('Gregorian','میلادی')}</option></select></label>
    <div class="date-fields" dir="ltr">${[t('Year','سال'),t('Month','ماه'),t('Day','روز')].map((name,i) => `<label>${name}<input inputmode="numeric" data-time-field value="${(lang === 'fa' ? ['۱۴۰۵','۰۸','۲۰'] : ['2026','11','11'])[i]}" required></label>`).join('')}</div>
    <label>${t('Time','زمان')}<input dir="ltr" data-time-field inputmode="numeric" value="${boundary ? '08:00:00' : '09:30:00'}" required></label>
    <div class="resolved"><strong>${t('Resolved time · demo','زمان نهایی · نمونه')}</strong><bdi class="resolved-local">${lang === 'fa' ? '۲۰ آبان ۱۴۰۵' : 'Nov 11, 2026'} · ${boundary ? '08:00:00' : '09:30:00'}</bdi><br><bdi>Asia/Tehran · UTC+03:30</bdi><br><small dir="ltr">${boundary ? '2026-11-11T04:30:00Z' : '2026-11-11T06:00:00Z'}</small></div>
    <div class="timestamp-help"><p>${t('24-hour time: HH:mm or HH:mm:ss. Seconds are preserved.','زمان ۲۴ ساعته: HH:mm یا HH:mm:ss. ثانیه‌ها حفظ می‌شوند.')}</p><p>${t('Choose the calendar independently of the interface language.','تقویم را مستقل از زبان رابط انتخاب کنید.')}</p></div>
    <details><summary>${t('Advanced · explicit offset','پیشرفته · اختلاف زمانی صریح')}</summary><label>${t('Gregorian ISO timestamp with explicit offset','زمان ISO میلادی با اختلاف زمانی صریح')}<input data-time-field dir="ltr" value="2026-11-11T09:30:00+03:30"></label><p class="hint">${t('Preserves the exact instant, including either occurrence of a repeated local time. Review the resolved time.','لحظهٔ دقیق را حفظ می‌کند، حتی هر یک از دو بار وقوع زمان محلی تکراری. زمان نهایی را بررسی کنید.')}</p></details>
  </fieldset>`;
}
function outcomeControls() { return `<details><summary>${t('Preview only: pending / uncertain outcomes','فقط پیش‌نمایش: نتیجهٔ در انتظار / نامطمئن')}</summary><label>${t('Simulated mutation state','حالت نمایشی تغییر')}<select id="outcome"><option value="idle">${t('Idle','آماده')}</option><option value="pending">${t('Pending','در انتظار')}</option><option value="uncertain">${t('Uncertain acknowledgement','تأیید نامطمئن')}</option></select></label><p class="hint">${t('Manual simulation; no operation is sent.','شبیه‌سازی دستی؛ عملیاتی ارسال نمی‌شود.')}</p></details><div class="mutation-feedback" role="status"></div>`; }
function formContents(kind='habit') {
  const isHabit = kind === 'habit';
  return `<form id="demo-form"><p class="hint">${t('Synthetic form · nothing is persisted','فرم نمایشی · چیزی ذخیره نمی‌شود')}</p>${isHabit ? `<label>${t('Name','نام')}<input dir="auto" value="${t('Read a few pages','چند صفحه مطالعه')}" required></label><label>${t('Kind','نوع')}<select id="kind"><option value="positive">${t('Positive','مثبت')}</option><option value="negative">${t('Negative','منفی')}</option></select></label><div id="positive-fields">` : `<h3>${habitNames()[2]}</h3><label>${t('Event kind','نوع رویداد')}<select id="event-kind"><option value="lapse">${t('Lapse','لغزش')}</option><option value="confirmation">${t('Confirmation of a completed period','تأیید یک بازهٔ کامل‌شده')}</option></select></label>`}
  <label>${t(isHabit ? 'Schedule timezone' : 'Interpretation timezone',isHabit ? 'منطقهٔ زمانی برنامه' : 'منطقهٔ زمانی تفسیر')}<input dir="ltr" class="zone-input" value="Asia/Tehran" required></label>${!isHabit ? `<p class="hint">${t('Entry only; stored events remain UTC instants. History for negative habits uses UTC.','فقط برای ورود؛ رویدادها لحظه‌های UTC می‌مانند. تاریخچهٔ عادت منفی با UTC نمایش داده می‌شود.')}</p>` : ''}
  ${timestamp(t(isHabit ? 'First occurrence' : 'Event time',isHabit ? 'نخستین نوبت' : 'زمان رویداد'),{event:!isHabit})}
  ${isHabit ? `<div class="pair"><label>${t('Interval','فاصله')}<input type="number" min="1" max="10000" value="1"></label><label>${t('Unit','واحد')}<select id="unit"><option value="days">${t('Days','روز')}</option><option value="months">${t('Months','ماه')}</option><option value="years">${t('Years','سال')}</option></select></label></div><label>${t('Mode','شیوه')}<select><option>${t('Fixed','ثابت')}</option><option>${t('After Completion','پس از تکمیل')}</option></select></label><p class="hint">${t('Fixed: only the current occurrence is due; missed occurrences do not accumulate. After Completion: the next deadline follows the latest completion.','ثابت: فقط نوبت جاری سررسید دارد؛ نوبت‌های ازدست‌رفته جمع نمی‌شوند. پس از تکمیل: مهلت بعدی از آخرین تکمیل پیروی می‌کند.')}</p><p class="hint">${t('Monthly/yearly recurrence uses Gregorian boundaries, independent of the entry calendar. Zone-only edits preserve the anchor instant.','تکرار ماهانه/سالانه از مرزهای میلادی پیروی می‌کند، مستقل از تقویم ورود. تغییر منطقه به‌تنهایی لحظهٔ مبنا را حفظ می‌کند.')}</p></div><p id="negative-explainer" class="hint" hidden>${t('No schedule or reminders. Missing reports mean unknown, not success.','بدون برنامه یا یادآوری؛ گزارش‌نشده یعنی نامشخص، نه موفقیت.')}</p>` : `<div id="period-fields" hidden>${timestamp(t('Period start (inclusive)','آغاز بازه (شامل)'),{boundary:true})}${timestamp(t('Period end (exclusive)','پایان بازه (غیرشامل)'))}<p class="hint">${t('Confirmation covers a completed half-open period. Missing reports remain unknown.','تأیید مربوط به بازهٔ نیمه‌باز کامل‌شده است. گزارش‌های غایب نامشخص می‌مانند.')}</p></div>`}
  <details><summary>${t('Timestamp safeguards · design notes','محافظت‌های زمان · یادداشت طراحی')}</summary><p class="hint">${t('Production retains Rust-authoritative resolution: folds choose the earlier instant; gaps shift by their exact size with a visible warning and actual resolved time. Invalid/unavailable zones fail visibly, never fall back. Unsupported Jalali dates offer Gregorian or Advanced without rewriting the instant. Invalid, composing, pending or stale conversions block Save. This preview does not resolve edited timestamps.','در تولید: زمان تکراری به لحظهٔ زودتر و شکاف به‌اندازهٔ دقیقش جابه‌جا می‌شود؛ هشدار و زمان واقعی نمایش داده می‌شود. منطقهٔ نامعتبر خطا می‌دهد، بدون جایگزینی. تاریخ جلالی پشتیبانی‌نشده با میلادی یا پیشرفته قابل دسترس است. تبدیل نامعتبر، در حال ترکیب، در انتظار یا قدیمی مانع ذخیره است. این نمونه زمان ویرایش‌شده را تبدیل نمی‌کند.')}</p><div class="warning">${t('Warning specimen: this local time did not exist. Shifted forward by the timezone gap; show the actual resolved time above. Not applicable to this Tehran fixture.','نمونهٔ هشدار: این زمان محلی وجود نداشت و به‌اندازهٔ شکاف جابه‌جا شد؛ زمان واقعی باید در بالا نمایش یابد. برای نمونهٔ تهران صدق نمی‌کند.')}</div></details>
  ${outcomeControls()}<div class="form-footer"><button type="button" data-action="close-surface">${t('Cancel','انصراف')}</button><button type="submit" class="primary">${t(isHabit ? 'Simulate save habit' : 'Simulate record event',isHabit ? 'شبیه‌سازی ذخیرهٔ عادت' : 'شبیه‌سازی ثبت رویداد')}</button></div></form>`;
}
function historyContents(index) {
  return `<div class="history-summary"><h3><bdi>${habitNames()[index]}</bdi></h3><p>${t('Positive · every day · Fixed','مثبت · هر روز · ثابت')}</p><p>${t('History timezone','منطقهٔ تاریخچه')}: <bdi>Asia/Tehran</bdi></p></div><p class="hint">${t('To correct time or kind, void the original, then record a replacement. The original event is kept.','برای اصلاح زمان یا نوع، رویداد اصلی را باطل و جایگزین را ثبت کنید. رویداد اصلی حفظ می‌شود.')}</p><ul class="events"><li class="event"><div><h3>${t('Completion','تکمیل')}</h3><p><bdi>Nov 10, 2026 · 09:12:17</bdi></p><p>${t('Acknowledged · demo','تأییدشده · نمونه')}</p></div><button data-action="correction">${t('Void','باطل کردن')}</button></li><li class="event voided"><div><span class="void-label">${t('Voided · not counted','باطل‌شده · محاسبه نمی‌شود')}</span><h3>${t('Completion','تکمیل')}</h3><p><bdi>Nov 9, 2026 · 09:05:30</bdi></p><p>${t('The original event is kept. Only its correction status has changed.','رویداد اصلی حفظ شده؛ فقط وضعیت اصلاح آن تغییر کرده است.')}</p></div><button data-action="correction">${t('Restore','بازگردانی')}</button></li><li class="event"><div><h3>${t('Completion','تکمیل')}</h3><p><bdi>Nov 8, 2026 · 10:08:00</bdi></p></div><button data-action="correction">${t('Void','باطل کردن')}</button></li></ul><div class="actions"><button disabled>${t('Latest events','جدیدترین رویدادها')}</button><button disabled>${t('Older events','رویدادهای قدیمی‌تر')}</button></div><p class="hint">${t('Demo history · 3 events shown. Nothing is saved.','تاریخچهٔ نمونه · ۳ رویداد نمایش داده شده است. چیزی ذخیره نمی‌شود.')}</p><div id="history-feedback" role="status"></div>`;
}
function openPanel(kind, trigger, index=0) {
  if(panel) { requestDeparture(()=>{closeSurface(true);openPanel(kind,trigger,index);}); return; }
  if (!dismissFloat()) return;
  returnTarget=trigger; panel=kind; dirty=false; outcome='idle';
  const title = kind === 'history' ? t('Event history','تاریخچهٔ رویدادها') : kind === 'event' ? t('Record event','ثبت رویداد') : kind === 'edit' ? t('Edit habit','ویرایش عادت') : t('New habit','عادت جدید');
  const el=document.createElement('aside'); el.className='panel'; el.id='side-panel'; el.setAttribute('aria-labelledby','panel-title');
  el.innerHTML=`<div class="panel-head"><div><h2 id="panel-title" tabindex="-1">${title}</h2><p class="hint">${t('Synthetic preview · not connected','پیش‌نمایش ساختگی · بدون اتصال')}</p></div><button class="icon-button quiet" data-action="close-surface" aria-label="${t('Close panel','بستن پنل')}">${icon('close')}</button></div>${kind === 'history' ? `<div class="panel-body">${historyContents(index)}</div>` : formContents(kind === 'edit' ? 'habit' : kind)}`;
  document.querySelector('#layout').append(el); document.querySelector('#layout').classList.add('panel-open');
  if(kind !== 'history') {
    const form=el.querySelector('form'), footer=form.querySelector('.form-footer'), body=document.createElement('div');
    body.className='form-body';
    while(form.firstChild && form.firstChild !== footer) body.append(form.firstChild);
    form.prepend(body);
    if(kind === 'habit' || kind === 'edit') {
      const unit=el.querySelector('#unit');
      unit.add(new Option(t('Hours','ساعت'),'hours'),0);
      unit.add(new Option(t('Weeks','هفته'),'weeks'),2);
      unit.value='days';
      if(kind === 'edit') {
        el.querySelector('#demo-form input').value=habitNames()[index];
        el.querySelector('#kind').disabled=true;
        el.querySelector('#kind').dataset.immutable='true';
        if(index===2) {el.querySelector('#kind').value='negative';el.querySelector('#positive-fields').hidden=true;el.querySelector('#negative-explainer').hidden=false;}
        if(index===1) unit.value='weeks';
      }
    }
  } else if(index === 2) {
    el.querySelector('.history-summary p').textContent=t('Negative · no schedule or reminders','منفی · بدون برنامه یا یادآوری');
    el.querySelector('.history-summary p bdi').textContent='UTC';
    el.querySelectorAll('.event h3').forEach(h=>h.textContent=t('Lapse','لغزش'));
    el.querySelectorAll('.event p bdi').forEach(b=>b.textContent+=' UTC');
  } else if(index === 1) {
    el.querySelector('.history-summary p').textContent=t('Positive · every week · Fixed','مثبت · هر هفته · ثابت');
  }
  if(kind === 'event' && index !== 2) {
    el.querySelector('form h3').textContent=habitNames()[index];
    const eventKind=el.querySelector('#event-kind');
    eventKind.closest('label').hidden=true;
    eventKind.innerHTML=`<option value="completion">${t('Completion','تکمیل')}</option>`;
  }
  if (matchMedia('(max-width:760px)').matches) document.querySelector('.main').inert=true;
  document.querySelector('#panel-title').focus({preventScroll:true});
}
function closeSurface(force=false) {
  if (!force && outcome !== 'idle') { announceOutcome(); return false; }
  if (!force && dirty) { requestDeparture(() => closeSurface(true)); return false; }
  if (panel) { document.querySelector('#side-panel').remove(); document.querySelector('#layout').classList.remove('panel-open'); document.querySelector('.main').inert=false; panel=null; }
  if (floating) dismissFloat(true);
  dirty=false; outcome='idle'; if(returnTarget?.isConnected) returnTarget.focus({preventScroll:true}); return true;
}
function requestDeparture(callback, {allowUncertain=false}={}) {
  if (outcome !== 'idle' && !allowUncertain) { announceOutcome(); return false; }
  if (!dirty) { callback(); return true; }
  pendingDeparture=callback; modalReturn=document.activeElement;
  document.querySelector('#discard-title').textContent=t('Discard demo changes?','تغییرات نمایشی کنار گذاشته شوند؟');
  document.querySelector('#discard-copy').textContent=t('Entered values will be lost. Nothing has been saved.','مقادیر واردشده از دست می‌روند. چیزی ذخیره نشده است.');
  document.querySelector('#keep').textContent=t('Keep editing','ادامهٔ ویرایش'); document.querySelector('#discard-confirm').textContent=t('Discard changes','کنار گذاشتن تغییرات');
  modal.showModal(); document.querySelector('#keep').focus(); return false;
}
function announceOutcome() {
  const target=document.querySelector('.mutation-feedback');
  if(target) target.innerHTML=`<div class="warning">${outcome === 'pending' ? t('Simulated pending: stay here until the outcome is resolved.','در انتظار نمایشی: تا روشن شدن نتیجه اینجا بمانید.') : t('Simulated uncertain: may already be saved. Retry the same request or explicitly reload; never silently discard.','نامطمئن نمایشی: شاید ذخیره شده باشد. همان درخواست را دوباره بفرستید یا صریحاً بازخوانی کنید؛ بدون کنار گذاشتن خاموش.')}</div>${outcome === 'uncertain' ? `<div class="actions"><button type="button" data-action="retry-mutation">${t('Simulate retry same mutation','شبیه‌سازی تلاش همان تغییر')}</button><button type="button" data-action="reload-mutation">${t('Simulate stop retrying and reload (discard form)','شبیه‌سازی توقف تلاش و بازخوانی (حذف فرم)')}</button></div>` : ''}`;
  document.querySelectorAll('#demo-form input,#demo-form select:not(#outcome),#demo-form button[type=submit]').forEach(el=>el.disabled=outcome !== 'idle' || el.dataset.immutable==='true');
}
function positionFloat() {
  if(!floating) return;
  const trigger=floating.trigger;
  if(!trigger.isConnected) { dismissFloat(true); return; }
  const r=trigger.getBoundingClientRect(), vp=window.visualViewport;
  const left=vp?.offsetLeft ?? 0, top=vp?.offsetTop ?? 0, width=vp?.width ?? innerWidth, height=vp?.height ?? innerHeight;
  float.style.maxHeight=`${height-24}px`;
  const w=float.offsetWidth, h=float.offsetHeight;
  const x=lang === 'fa' ? r.right-w : r.left;
  const y=r.bottom+6+h <= top+height-12 ? r.bottom+6 : r.top-h-6;
  const clampedX=Math.max(left+12,Math.min(x,left+width-w-12));
  float.style.left=`${clampedX}px`;
  float.style.setProperty('--anchor-x',`${Math.max(8,Math.min((r.left+r.right)/2-clampedX-12,w-33))}px`);
  float.style.top=`${Math.max(top+12,Math.min(y,top+height-h-12))}px`;
  float.dataset.placement=y < r.top ? 'above' : 'below';
}
function dismissFloat(force=false) {
  if(!floating) return true;
  if(!force && floating.kind === 'event' && (dirty || outcome !== 'idle')) { closeSurface(); return false; }
  const trigger=floating.trigger; trigger.setAttribute('aria-expanded','false'); float.hidden=true; float.innerHTML=''; float.removeAttribute('role'); float.removeAttribute('aria-labelledby'); floating=null;
  if(trigger.isConnected) trigger.focus({preventScroll:true}); return true;
}
function openMenu(trigger, kind) {
  if(!dismissFloat()) return;
  floating={trigger,kind:'menu'}; trigger.setAttribute('aria-expanded','true'); float.className=''; float.hidden=false; float.setAttribute('role','menu'); float.setAttribute('aria-labelledby',trigger.id);
  const index=Number(trigger.id.split('-').pop()) || 0;
  float.innerHTML=`<div class="menu-caption" role="presentation">${kind === 'block' ? t('Current block','بلوک جاری') : esc(habitNames()[index])}</div>${(kind === 'block' ? [[t('Indent','تورفتگی'),'illustrate'],[t('Outdent','کاهش تورفتگی'),'illustrate'],[t('Move up','انتقال به بالا'),'illustrate'],[t('Delete…','حذف…'),'illustrate']] : [[t('Event history','تاریخچهٔ رویدادها'),'history'],[t('Edit habit','ویرایش عادت'),'edit'],[t('Record at another time…','ثبت در زمان دیگر…'),'event'],[t('Archive','بایگانی'),'illustrate']]).map(([name,action])=>`<button role="menuitem" tabindex="-1" data-menu-action="${action}" data-index="${index}">${name}</button>`).join('')}`;
  positionFloat(); float.querySelector('[role=menuitem]').focus({preventScroll:true});
}
function openEvent(trigger) {
  if(panel) {requestDeparture(()=>{closeSurface(true);openEvent(trigger);});return;}
  if(matchMedia('(max-width:760px)').matches) { openPanel('event',trigger,2); return; }
  if(!dismissFloat()) return;
  returnTarget=trigger; dirty=false; outcome='idle'; floating={trigger,kind:'event'}; float.hidden=false; float.className='form-popover'; float.setAttribute('role','region'); float.setAttribute('aria-labelledby','event-title');
  float.innerHTML=`<div class="panel-head"><h2 id="event-title" tabindex="-1">${t('Record lapse','ثبت لغزش')}</h2><button class="icon-button quiet" data-action="close-surface" aria-label="${t('Close event entry','بستن ورود رویداد')}">${icon('close')}</button></div><form id="demo-form"><p class="hint">${habitNames()[2]} · ${t('synthetic entry','ورود نمایشی')}</p><label>${t('Interpretation timezone','منطقهٔ زمانی تفسیر')}<input dir="ltr" value="Asia/Tehran" class="zone-input"></label><label>${t('Event time · Gregorian · 24-hour','زمان رویداد · میلادی · ۲۴ ساعته')}<input dir="ltr" value="2026-11-11 09:30:00" data-time-field></label><div class="resolved"><strong>${t('Resolved preview · synthetic','زمان تبدیل‌شده · نمونه')}</strong><bdi>09:30:00 · Asia/Tehran</bdi><br><small dir="ltr">2026-11-11T06:00:00Z</small></div><p class="hint">${t('Missing reports mean unknown, not success. Future entries fail.','گزارش غایب نامشخص است، نه موفقیت. ورود آینده پذیرفته نیست.')}</p><button type="button" class="quiet" data-action="expand-event">${t('Full entry · calendar, period & Advanced','ورود کامل · تقویم، بازه و پیشرفته')}</button>${outcomeControls()}<div class="form-footer"><button type="button" data-action="close-surface">${t('Cancel','انصراف')}</button><button class="primary" type="submit">${t('Simulate record','شبیه‌سازی ثبت')}</button></div></form>`;
  positionFloat(); document.querySelector('#event-title').focus({preventScroll:true});
}
function toast(message) { const el=document.querySelector('#toast') ?? document.querySelector('#history-feedback'); if(el){el.className='toast'; el.textContent=message;} }
function refreshContent(state) { listState=state; document.querySelector('.main').innerHTML=habits(); }
document.addEventListener('click', e=>{
  const target=e.target.closest('button,a'); if(!target) return;
  if(modal.open && !modal.contains(target)) {e.preventDefault();e.stopPropagation();return;}
  if(target.dataset.menu) { openMenu(target,target.dataset.menu); return; }
  if(target.dataset.view) { e.preventDefault(); depart(()=>{view=target.dataset.view;navOpen=false;render();}); return; }
  if(target.dataset.history !== undefined) { openPanel('history',target,Number(target.dataset.history)); return; }
  if(target.dataset.event !== undefined) { openEvent(target); return; }
  if(target.dataset.complete !== undefined) { toast(t('Simulated completion acknowledged. Fixture unchanged; no event saved.','تکمیل نمایشی تأیید شد. نمونه تغییر نکرد؛ رویدادی ذخیره نشد.')); return; }
  if(target.dataset.filter) { depart(()=>{activeFilter=target.dataset.filter;refreshContent(activeFilter === 'archived' ? 'empty' : 'ready');}); return; }
  if(target.dataset.menuAction) {
    const trigger=floating.trigger, action=target.dataset.menuAction, index=Number(target.dataset.index); dismissFloat(true);
    if(action==='history') openPanel('history',trigger,index);
    else if(action==='edit') openPanel('edit',trigger,index);
    else if(action==='event') openPanel('event',trigger,index);
    else toast(t('Illustrative action only. No data changed.','کنش صرفاً نمایشی است. داده‌ای تغییر نکرد.'));
    return;
  }
  switch(target.dataset.action) {
    case 'nav': if(!panel && !floating) {navOpen=!navOpen; document.querySelector('#layout').classList.toggle(matchMedia('(max-width:760px)').matches ? 'nav-open' : 'nav-hidden'); target.setAttribute('aria-expanded',String(navOpen)); if(navOpen) document.querySelector('.sidebar a').focus();} break;
    case 'new': depart(()=>openPanel('habit',target)); break;
    case 'close-surface': closeSurface(); break;
    case 'refresh': depart(()=>refreshContent('ready')); break;
    case 'stop': refreshContent('stopped'); break;
    case 'continue': refreshContent('searching'); break;
    case 'expand-event': { const trigger=returnTarget; requestDeparture(()=>{closeSurface(true);openPanel('event',trigger,2);}); break; }
    case 'now': invalidateTime(target.closest('form')); break;
    case 'correction': {const el=document.querySelector('#history-feedback');el.className='toast';el.textContent=t('Simulated correction only. Original event and fixture unchanged.','اصلاح نمایشی؛ رویداد اصلی و نمونه بدون تغییرند.');break;}
    case 'retry-mutation': outcome='pending'; document.querySelector('#outcome').value=outcome; announceOutcome(); break;
    case 'reload-mutation': dirty=true; requestDeparture(()=>closeSurface(true),{allowUncertain:true}); break;
  }
});
function depart(callback) { requestDeparture(()=>{closeSurface(true);callback();}); }
function invalidateTime(form) {
  dirty=true; form.dataset.timeInvalid='true';
  form.querySelectorAll('.resolved').forEach(el=>el.textContent=t('Demo time changed. This preview cannot calculate the new time. Save is disabled; nothing was saved.','زمان نمونه تغییر کرده است. این پیش‌نمایش زمان جدید را محاسبه نمی‌کند. ذخیره غیرفعال است؛ چیزی ذخیره نشده.'));
  form.querySelector('[type=submit]').disabled=true;
}
document.addEventListener('input',e=>{
  if(e.target.id==='demo-editor') {dirty=true;document.querySelector('.save').textContent=t('Editor: unsaved demo','ویرایشگر: نمونهٔ ذخیره‌نشده');}
  if(e.target.closest('#demo-form')) {dirty=true;if(e.target.matches('[data-time-field],.zone-input')) invalidateTime(e.target.form);}
});
document.addEventListener('change',e=>{
  const el=e.target;
  if(el.id==='theme') {theme=el.value;document.documentElement.dataset.theme=theme;positionFloat();}
  if(el.id==='language' || el.id==='view') {const value=el.value;const ok=requestDeparture(()=>{closeSurface(true);if(el.id==='language') lang=value;else view=value;render();}); if(!ok) el.value=el.id==='language' ? lang : view;}
  if(el.id==='list-state') refreshContent(el.value);
  if(el.closest('#demo-form') && el.id!=='outcome') dirty=true;
  if(el.classList.contains('calendar-choice')) invalidateTime(el.form);
  if(el.id==='kind') {document.querySelector('#positive-fields').hidden=el.value==='negative';document.querySelector('#negative-explainer').hidden=el.value!=='negative';}
  if(el.id==='event-kind') document.querySelector('#period-fields').hidden=el.value!=='confirmation';
  if(el.id==='outcome') {outcome=el.value;announceOutcome();if(outcome==='idle') {document.querySelector('.mutation-feedback').textContent=t('Simulation resolved manually. No persistence occurred.','شبیه‌سازی دستی پایان یافت؛ ذخیره‌سازی انجام نشد.');if(el.form.dataset.timeInvalid) el.form.querySelector('[type=submit]').disabled=true;}}
});
document.addEventListener('submit',e=>{e.preventDefault();if(e.target.id==='demo-form' && outcome==='idle' && !e.target.dataset.timeInvalid) {document.querySelector('.mutation-feedback').textContent=t('Simulated acknowledgement only. No habit or event was saved. Demo values remain here.','فقط تأیید نمایشی؛ عادت یا رویدادی ذخیره نشد. مقادیر نمونه اینجا می‌مانند.');}});
document.addEventListener('pointerdown',e=>{if(!modal.open && floating && !float.contains(e.target) && !floating.trigger.contains(e.target)){ if(floating.kind==='event' && (dirty||outcome!=='idle')) {e.preventDefault();closeSurface();} else dismissFloat(); }},true);
document.addEventListener('keydown',e=>{
  if(modal.open) return;
  if(e.key==='ArrowDown' && e.target.dataset?.menu) {e.preventDefault();openMenu(e.target,e.target.dataset.menu);return;}
  if(e.key==='Escape') {if(panel||floating){e.preventDefault();closeSurface();}else if(navOpen){navOpen=false;document.querySelector('#layout').classList.remove('nav-open');document.querySelector('#nav-toggle').setAttribute('aria-expanded','false');document.querySelector('#nav-toggle').focus();}return;}
  if(floating?.kind==='menu' && ['ArrowDown','ArrowUp','Home','End'].includes(e.key)) {e.preventDefault();const items=[...float.querySelectorAll('[role=menuitem]')],i=items.indexOf(document.activeElement);items[e.key==='Home'?0:e.key==='End'?items.length-1:(i+(e.key==='ArrowDown'?1:-1)+items.length)%items.length].focus();}
  if(floating?.kind==='menu' && e.key==='Tab') { const trigger=floating.trigger; dismissFloat(true); trigger.focus(); }
});
document.querySelector('#keep').onclick=()=>{modal.close();pendingDeparture=null;modalReturn?.focus();};
document.querySelector('#discard-confirm').onclick=()=>{modal.close();dirty=false;const callback=pendingDeparture;pendingDeparture=null;callback?.();};
modal.addEventListener('cancel',e=>{e.preventDefault();document.querySelector('#keep').click();});
let positioning=false;
function measureChrome(){const height=document.querySelector('.review').offsetHeight+document.querySelector('.header').offsetHeight;document.documentElement.style.setProperty('--chrome',height+'px');document.querySelector('.nav-scrim').style.top=height+'px';document.querySelector('.sidebar').style.top=height+'px';document.querySelector('.main').inert=!!panel&&matchMedia('(max-width:760px)').matches;}
function schedulePosition(){if(!positioning){positioning=true;requestAnimationFrame(()=>{positioning=false;measureChrome();positionFloat();});}}
addEventListener('resize',schedulePosition); document.addEventListener('scroll',schedulePosition,true); window.visualViewport?.addEventListener('resize',schedulePosition);window.visualViewport?.addEventListener('scroll',schedulePosition);
render();
if(params.get('panel')==='habit') openPanel('habit',document.querySelector('#new-habit'));
if(params.get('panel')==='history') openPanel('history',document.querySelector('#habit-0'));
if(params.get('popover')==='actions') openMenu(document.querySelector('#menu-2'),'habit');
if(params.get('focus')==='editor') document.querySelector('#demo-editor')?.focus();
// Read-only diagnostics for the local capture/check harness. Not an application API.
window.previewDiagnostics=()=>({width:innerWidth,height:innerHeight,overflow:document.documentElement.scrollWidth>innerWidth,lang,theme,view,dirty,outcome,panel,floating:floating?.kind??null});
