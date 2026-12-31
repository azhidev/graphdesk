(() => {
'use strict';

// The same single-stroke marks as Desktop Olive, plus mobile tools.
const paths = {
logo:'M5 5h14M5 12h9M5 19h14M5 5v14M14 12l5 7',
journal:'M5 3h15v18H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2ZM7 3v18M11 8h5M11 12h4',
pages:'M6 3h9l5 5v13H6zM15 3v6h5M3 6v14M10 13h6M10 17h4',
tasks:'M20 12v8H4V4h12M9 10l3 3 9-9',
habits:'M3 13h5l3-9 4 16 3-7h3',
settings:'M4 6h16M4 12h16M4 18h16M8 4v4M16 10v4M10 16v4',
search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0ZM15 15l6 6',
side:'M3 4h18v16H3zM9 4v16',ctx:'M3 4h18v16H3zM15 4v16',
cal:'M3 5h18v16H3zM7 3v4M17 3v4M3 10h18M8 14h2M14 14h2M8 17h2',
plus:'M12 5v14M5 12h14',check:'M4 12l5 5L20 6',
pin:'M9 3h6l-1 6 4 4v2H6v-2l4-4zM12 15v6',
page:'M5 3h10l4 4v14H5zM14 3v5h5M9 12h6M9 16h4',
clock:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 7v5l3 2',
close:'M6 6l12 12M18 6 6 18',left:'M15 6l-6 6 6 6',right:'M9 6l6 6-6 6',
template:'M4 4h16v16H4zM4 10h16M10 10v10',
  down:'M6 9l6 6 6-6', up:'M6 15l6-6 6 6',
  undo:'M9 5l-6 6 6 6M3 11h11a6 6 0 0 1 6 6v2',
  redo:'M15 5l6 6-6 6m6-6H10a6 6 0 0 0-6 6v2',
  filter:'M3 5h18M6 12h12m-9 7h6', more:'M5 12h.2M12 12h.2M19 12h.2',
  edit:'M15 5l4 4M4 20l5-1L21 7a2.8 2.8 0 0 0-4-4L5 15z',
  pen:'M13 5H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8M17 3l4 4M10 14l4-1 8-8-4-4-8 8z',
  link:'M9 15l6-6m-4-2 3-3a4.3 4.3 0 0 1 6 6l-3 3m-4 4-3 3a4.3 4.3 0 0 1-6-6l3-3',
  indent:'M3 5h18M3 19h18M12 10h9M12 14h9M4 9l3 3-3 3',
  outdent:'M3 5h18M3 19h18M12 10h9M12 14h9M7 9l-3 3 3 3',
  play:'M7 4v16l13-8Z', stop:'M6 6h12v12H6z',
  bin:'M4 6h16M9 6V3h6v3m3 0-1 15H7L6 6m4 5v5m4-5v5',
  keyboard:'M2 5h20v14H2zM5 9h.4m3 0h.4m3 0h.4m3 0h.4m3 0h.3M7 14h10',
  history:'M3 5v6h6M3 11a9 9 0 1 1 2 7M12 7v5l4 2',
  sun:'M17 12a5 5 0 1 1-10 0 5 5 0 0 1 10 0M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1 1m12 12 1 1M5 19l1-1M18 6l1-1',
  graph:'M9 4H4v6h5zM20 14h-5v6h5zM9 7h8v7M7 10v7h8',
  flag:'M5 21V4c6-4 9 4 15 0v10c-6 4-9-4-15 0'
};
const $ = id => document.getElementById(id);
const view = $('view'), sheet = $('sheet'), root = document.documentElement;
const esc = s => String(s ?? '').replaceAll('&','&amp;').replaceAll('<','&lt;')
  .replaceAll('>','&gt;').replaceAll('"','&quot;').replaceAll("'",'&#39;');
const clone = x => JSON.parse(JSON.stringify(x));
const pair = (en,fa) => [en,fa];
let uid = 0;
const id = () => ++uid;
const BASE = Date.UTC(2026,11,30), DAY = 86400000, launch = Date.now();
const now = () => 14*3600 + 32*60 + Math.floor((Date.now()-launch)/1000);
const tools = ['link','tasks','indent','outdent','up','down','clock','tomorrow','more'];
const starter = () => pair(
  '# Morning notes\n- What matters most today?\n# Studio\n- [ ] Review priorities\n# Evening reflection',
  '# یادداشت‌های صبح\n- امروز چه چیزی برایم مهم‌تر است؟\n# استودیو\n- [ ] مرور اولویت‌ها\n# مرور شبانه');
function block(text, depth=0, kind='text', priority='', when=0) {
  return {id:id(), text, depth, kind, priority, when, stamp:id()};
}
function workspace(name) {
  return {
    name, docs:{}, habits:[], activities:[], intervals:[], undo:[], redo:[],
    prefs:{continuous:true, compact:false, completed:true, tracked:true, scheduled:false,
      related:true, enabled:false, size:19, symbol:'☼', template:starter(),
      tools:[...tools], hidden:[]},
    legacy:pair('Measure the long wall before ordering shelves.','قبل از سفارش قفسه، طول دیوار را اندازه بگیرم.'),
    draft:pair('Ask Mina for the contact sheets.','از مینا برگه‌های کنتاکت را بگیرم.'),
    capture:'', tabs:{}, folded:{}
  };
}
const studio = workspace(pair('Studio','استودیو'));
const blankGraph = name=>({...workspace(name),legacy:'',draft:null});
const graphs = [studio,blankGraph(pair('Weekend','آخر هفته'))];
let g=studio, prefs=g.prefs;
const ui={lang:'en',theme:'light',calendar:'gregory',font:16};
const t = (en,fa) => ui.lang==='fa'?fa:en;
const local = x => Array.isArray(x)?t(...x):x;
const num = n => String(n).replace(/[0-9]/g, c=>t(c,'۰۱۲۳۴۵۶۷۸۹'[+c]));
const pad = n => String(n).padStart(2,'0');
const hm = seconds => {
  const withinDay=((seconds%86400)+86400)%86400;
  return num(pad(Math.floor(withinDay/3600))+':'+pad(Math.floor(withinDay/60)%60));
};
function duration(seconds,exact=false) {
  if(exact) return num([Math.floor(seconds/3600),Math.floor(seconds/60)%60,seconds%60].map(pad).join(':'));
  let m=Math.floor(seconds/60), h=Math.floor(m/60);
  return [h?num(h)+t('h',' ساعت'):'',m%60||!h?num(m%60)+t('m',' دقیقه'):''].filter(Boolean).join(' ');
}
function date(d,options={month:'long',day:'numeric',year:'numeric'}) {
  return new Intl.DateTimeFormat(t('en-US','fa-IR')+'-u-ca-'+ui.calendar,
    {...options,timeZone:'UTC'}).format(BASE+d*DAY).replace(/ AP\b/,'');
}
const short = d=>date(d,{month:'short',day:'numeric',year:'numeric'});
const weekday = d=>date(d,{weekday:'long'});
const relative = d=>d===0?t('Today','امروز'):d===-1?t('Yesterday','دیروز'):d===1?t('Tomorrow','فردا'):weekday(d);
const journalKey = d=>'@'+d;
const isDay = key=>key.startsWith('@');
const offset = key=>Number(key.slice(1));
const title = k=>isDay(k)?date(offset(k)):local(g.docs[k]?.title || '');
const all = ()=>Object.entries(g.docs);
const blocks = k=>g.docs[k]?.blocks || [];
const find = (k,i)=>blocks(k).find(b=>b.id===+i);
const task = b=>b.kind==='todo'||b.kind==='done';
const normalize = s=>s.trim().normalize('NFC').toLowerCase().replaceAll('ي','ی').replaceAll('ك','ک');
const matches = (s,q)=>normalize(s).includes(normalize(q));
function resolve(s) {
  if(/^\d{4}-\d{2}-\d{2}$/.test(s)){
    const k=journalKey((Date.parse(s+'T00:00:00Z')-BASE)/DAY);
    if(g.docs[k])return k;
  }
  return all().find(([k,p])=>[title(k),...[p.title].flat()].some(n=>n&&normalize(n)===normalize(s)))?.[0];
}

// Seed creation, conversion and journal dates independently.
function seed() {
  const b=(en,fa,...args)=>block(pair(en,fa),...args);
  const page=(key,en,fa,d,h,...items)=>{
    g.docs[key]={title:pair(en,fa),created:d*86400+h*3600,blocks:items,pin:key==='atlas'};
  };
  page('atlas','Atlas redesign','بازطراحی اطلس',-12,9,
    b('Design principles','اصول طراحی',0,'h'),
    b('Keep the writing surface quiet. Let people find their way back with one tap.','فضای نوشتن خلوت بماند. با یک لمس بتوان به جای قبلی برگشت.'),
    b('Walk through the first draft with [[Mina Farahani]].','پیش‌نویس اول را با [[مینا فراهانی]] مرور کنم.'),
    b('Compare two layouts for the critique','مقایسهٔ دو چیدمان برای جلسهٔ نقد',0,'todo','A',-2),
    b('Check contrast in dark mode','بررسی کنتراست در حالت تیره',1,'todo','B',-1));
  g.docs.atlas.blocks[4].explicit=1;
  page('research','Atlas redesign / Interviews','بازطراحی اطلس / مصاحبه‌ها',-1,17,
    b('First impressions','اولین برداشت‌ها',0,'h'),
    b('In [[Atlas redesign]], start on the last open day.','در [[بازطراحی اطلس]]، آخرین روز بازشده را نشان بدهیم.'),
    b('Two readers looked for the calendar first.','دو نفر اول دنبال تقویم گشتند.',1),
    b('Send Mina the transcript','متن مصاحبه را برای مینا بفرستم',0,'done','A',-1));
  page('field','Field notes','یادداشت‌های میدانی',0,10,
    b('Winter light','نور زمستان',0,'h'),
    b('The market before opening time. Olive shutters, copper awnings.','بازار پیش از باز شدن مغازه‌ها. کرکره‌های زیتونی و سایه‌بان‌های مسی.'),
    b('Scan the last roll of film','اسکن آخرین حلقهٔ فیلم',0,'todo','C'),
    b('Market walk from [[2026-12-26]].','پیاده‌روی در بازار، [[2026-12-26]].'));
  page('mina','Mina Farahani','مینا فراهانی',-6,9,
    b('Design partner on [[Atlas redesign]].','همکار طراحی در [[بازطراحی اطلس]].'),
    b('Next time, compare our notes from the first walkthrough.','دفعهٔ بعد یادداشت‌های اولین جلسه را مقایسه کنیم.'));
  page('reading','Reading list','فهرست مطالعه',-2,8,
    b('On the nightstand','کنار تخت',0,'h'),b('[[The Creative Act]] by Rick Rubin','[[عمل خلاقانه]] اثر ریک روبین'),
    b('Return the library books','پس دادن کتاب‌های کتابخانه',0,'todo','',-1));
  g.docs.reading.blocks[2].approx=true;
  page('book','The Creative Act','عمل خلاقانه',-15,12,
    b('Make space for ideas before trying to organize them.','قبل از مرتب کردن ایده‌ها، برایشان جا باز کنم.'),
    b('From [[Reading list]].','از [[فهرست مطالعه]].'));
  const day=(d,created,h,...items)=>page(journalKey(d),'','',created,h,...items);
  day(0,0,8,
    b('Morning notes','یادداشت‌های صبح',0,'h'),
    b('A quiet start. Took the long way to the studio and left my phone in my bag.','صبح آرامی بود. از مسیر طولانی‌تر به استودیو رفتم و گوشی‌ام را از کیفم بیرون نیاوردم.'),
    b('Read a few pages of [[The Creative Act]] over coffee.','همراه قهوه چند صفحه از [[عمل خلاقانه]] را خواندم.',1),
    b('Studio','استودیو',0,'h'),
    b('Review the navigation flow for [[Atlas redesign]]','مرور مسیرهای ناوبری در [[بازطراحی اطلس]]',0,'todo','A'),
    b('Keep the first screen focused on writing.','تمرکز صفحهٔ اول روی نوشتن باشد.',1),
    b('Send the brief to [[Mina Farahani]]','ارسال خلاصهٔ طرح برای [[مینا فراهانی]]',0,'done','B'),
    b('Sketch the welcome screen','طراحی اولیهٔ صفحهٔ خوشامدگویی',0,'todo','B'),
    b('After work','بعد از کار',0,'h'),
    b('Pick up film from the lab','گرفتن فیلم‌ها از عکاسی',0,'todo'),
    b('Add the winter photos to [[Field notes]].','عکس‌های زمستان را به [[یادداشت‌های میدانی]] اضافه کنم.'));
  day(-1,-1,7,b('A slower Tuesday','سه‌شنبه‌ای آرام',0,'h'),
    b('Mapped the next two weeks in [[Atlas redesign]].','برای دو هفتهٔ آیندهٔ [[بازطراحی اطلس]] برنامه ریختیم.'),
    b('Collect feedback on [[Atlas redesign]]','جمع‌آوری بازخورد دربارهٔ [[بازطراحی اطلس]]',0,'todo','B'),
    b('Ask about the back button.','دربارهٔ دکمهٔ بازگشت بپرسم.',1),
    b('Book a table for Thursday','رزرو میز برای پنجشنبه',0,'done'));
  day(-2,-2,11,b('Weekly reset','شروع هفته',0,'h'),b('Cleared the desk and organized [[Field notes]].','میز را خلوت کردم و [[یادداشت‌های میدانی]] را مرتب کردم.'),
    b('Share December expenses','ارسال هزینه‌های ماه',0,'todo','C'));
  day(-4,0,13,b('Market walk','قدم زدن در بازار',0,'h'),
    b('Added these notes from Saturday after developing the photos.','بعد از ظاهر کردن عکس‌ها، یادداشت‌های شنبه را اینجا نوشتم.'),
    b('Print two photos for [[Mina Farahani]]','چاپ دو عکس برای [[مینا فراهانی]]',0,'todo','A'));
  day(2,-3,15,b('Friday plans','برنامهٔ جمعه',0,'h'),b('Meet by the old bridge at nine.','ساعت نه کنار پل قدیمی همدیگر را ببینیم.'));
  day(-7,-7,11,b('Studio lunch with [[Mina Farahani]].','ناهار در استودیو با [[مینا فراهانی]].'),b('Order paper samples','سفارش نمونه‌های کاغذ',0,'done','C'));
  const habit=(en,fa,time,days,record,step)=>({id:id(),name:pair(en,fa),time,days,record,step,anchor:0});
  g.habits=[
    habit('Morning walk','پیاده‌روی صبح','08:30',1,'11101110111111',5),
    habit('Read for 20 minutes','۲۰ دقیقه مطالعه','16:00',1,'11011101101110',10),
    habit('Write a field note','نوشتن یادداشت میدانی','20:30',2,'01010100010100',5),
    {...habit('Water the plants','آب دادن به گلدان‌ها','09:00',3,'00100100100100',0),anchor:1}
  ];
  g.activities=[pair('Design','طراحی'),pair('Reading','مطالعه'),pair('Interviews','مصاحبه‌ها')];
  g.intervals=[[0,0,14,null],[1,0,8,8.5],[0,0,10,11.25],[2,-1,12,13],[0,-1,9,10.5],[1,-2,8,8.75],[0,-4,9,11],[2,-7,14,15]]
    .map(([activity,d,start,end])=>({id:id(),activity,d,start:start*3600,end:end===null?null:end*3600}));
}
seed();

// Reusable controls. Values are escaped at HTML boundaries, actions carry stable keys.
const I = name=>`<svg class="i-${name}" viewBox="0 0 24 24" aria-hidden="true"><path d="${paths[name]}"/></svg>`;
function btn(a,body,v='',cls='',label='',attrs='') {
  return `<button type="button" class="${cls}" data-a="${a}" data-v="${esc(v)}"
    ${label?`aria-label="${esc(label)}" title="${esc(label)}"`:''} ${attrs}>${body}</button>`;
}
const icon=(a,n,label,v='',cls='',attrs='')=>btn(a,I(n),v,'icon '+cls,label,attrs);
const sub=(s)=>`<small>${s}</small>`;
const tag=s=>`<span class="tag">${s}</span>`;
const heading=(s,after='')=>`<div class="row heading"><h1>${s}</h1>${after}</div>`;
const group=s=>`<h2 class="group">${s}</h2>`;
const row=(s,after='')=>`<div class="row"><div class="grow">${s}</div>${after}</div>`;
const empty=(s,hint='',n='page')=>`<div class="empty">${I(n)}<strong>${s}</strong>${sub(hint)}</div>`;
const option=(a,n,s,v='',hint='',end=I('right'))=>btn(a,I(n)+`<span class="grow">${s}${hint?sub(hint):''}</span>`+end,v,'option');
const toggle=(key,name,on,hint='')=>btn('toggle',`<span class="grow">${name}${hint?sub(hint):''}</span><span class="switch"></span>`,key,'option','',`role="switch" aria-checked="${on}"`);
const segment=(a,choices,val)=>`<div class="segments">${choices.map(([v,l])=>btn(a,l,v,'','',`aria-pressed="${v===val}"`)).join('')}</div>`;
const select=(key,label,choices,val)=>`<label class="setting">${label}<select name="${key}">${choices.map(([v,l])=>`<option value="${esc(v)}" ${v==val?'selected':''}>${esc(l)}</option>`).join('')}</select></label>`;
const field=(key,label,value='',type='text',attrs='required')=>`<label class="field">${label}<input name="${key}" type="${type}" value="${esc(value)}" dir="auto" ${attrs}></label>`;
const area=(key,label,value,attrs='')=>`<label class="field">${label}<textarea name="${key}" rows="4" dir="auto" ${attrs}>${esc(value)}</textarea></label>`;
const saveLabel=()=>t('Save','ذخیره');
const submit=(text=saveLabel())=>`<button class="primary wide" type="submit">${text}</button>`;
const form=(name,body,label)=>`<form data-form="${name}" novalidate>${body}<p class="error" role="alert"></p>${submit(label)}</form>`;
const searchBox=(key,placeholder,value='')=>`<label class="search">${I('search')}<input type="search" dir="auto" name="${key}" aria-label="${placeholder}" placeholder="${placeholder}" value="${esc(value)}" autocomplete="off"></label>`;
const names={
  journal:pair('Journal','روزنوشت'), pages:pair('Pages','صفحه‌ها'), tasks:pair('Tasks','کارها'),
  habits:pair('Habits','عادت‌ها'), time:pair('Time','زمان'), settings:pair('Settings','تنظیمات'),
  search:pair('Search','جست‌وجو'), template:pair('Daily Template','الگوی روزانه'),
  graphs:pair('Local graphs','گراف‌های محلی'), toolbar:pair('Editor toolbar','نوار ابزار ویرایش'),
  legacy:pair('Single note','یادداشت تکی'), history:pair('History','تاریخچه'),
  habit:pair('Habit history','تاریخچهٔ عادت'), page:pair('Page','صفحه'), day:pair('Journal','روزنوشت'),
  archived:pair('Archived habits','عادت‌های بایگانی‌شده'), recovery:pair('Draft recovery','بازیابی پیش‌نویس'),
  report:pair('Time report','گزارش زمان'), graphList:pair('Local graphs','گراف‌های محلی')
};
const nameOf = key=>local(names[key]);
const nav = ['journal','pages','tasks','habits','time'];
const route = (name,props={})=>({name,y:0,q:'',d:0,priority:'all',status:'open',...props});
let stack=[], r, edit=null, modal=null, noticeTimer, loadingTimer;
function home(key) {
  remember();
  stack=g.tabs[key] ||= [route(key)];
  r=stack.at(-1);
  display();
}
function remember() {
  if(!r)return;
  r.y=view.scrollTop;
  const target=document.activeElement?.closest('[data-a]');
  r.returnTo=target?[target.dataset.a,target.dataset.v]:null;
  edit=null;
}
function go(name,props) {
  remember();
  stack.push(route(name,props));
  r=stack.at(-1);
  display();
}
function back() {
  if(edit){ finish();return; }
  if(stack.length===1)return;
  stack.pop();
  r=stack.at(-1);
  display(true);
}
function display(restore=false) {
  clearTimeout(noticeTimer);
  $('notice').replaceChildren();
  edit=null;
  render(r.y);
  const target=restore&&r.returnTo&&[...document.querySelectorAll('#workspace [data-a]')].find(
    b=>b.dataset.a===r.returnTo[0]&&b.dataset.v===r.returnTo[1]);
  (target || (r.name==='search'&&view.querySelector('input')) || view).focus({preventScroll:true});
}
function toast(message,a='',label='',value='') {
  clearTimeout(noticeTimer);
  $('notice').innerHTML=esc(message)+(a?btn(a,label,value):'');
  noticeTimer=setTimeout(()=>$('notice').replaceChildren(),3400);
}
function show(type,title,body,props={}) {
  modal={type,...props};
  sheet.innerHTML=`<div class="row sheethead"><h2 id="sheetTitle" class="grow">${esc(title)}</h2>${icon('dismiss','close',t('Close','بستن'))}</div>${body}`;
  if(!sheet.open)sheet.showModal();
  sheet.scrollTop=0;
  (sheet.querySelector('[autofocus]')||sheet.querySelector('button'))?.focus({preventScroll:true});
}
function dismiss(restore=true) {
  if(!sheet.open)return;
  sheet.close();
  modal=null;
  if(restore&&edit) focusEditor();
}
function ask(title,body,action,v,label=saveLabel()) {
  show('confirm',title,`<p>${esc(body)}</p>`+btn(action,label,v,'primary wide'));
}
function chrome() {
  $('dock').hidden=!!r.closed;
  if(r.closed) {
    $('bar').innerHTML='<div class="brand row"><span class="logo">'+I('logo')+'</span> GraphDesk</div>';
    $('float').replaceChildren();
    return;
  }
  const subpage=stack.length>1, writing=['page','journal','day','tasks'].includes(r.name);
  const previous=stack.at(-2);
  let left=subpage?btn('back',I('left')+`<span>${nameOf(previous.name)}</span>`,'','back',t('Back to ','بازگشت به ')+nameOf(previous.name)):
    btn('graphs',`<span class="logo">${I('logo')}</span><span>${esc(local(g.name))}</span>${I('down')}`,'','brand',nameOf('graphs')+' · '+local(g.name));
  let controls=writing?icon('undo','undo',t('Undo','واگرد'),'','',g.undo.length?'':'disabled')+
    icon('redo','redo',t('Redo','انجام دوباره'),'','',g.redo.length?'':'disabled'):'';
  if(r.name!=='search'&&r.name!=='graphList')controls+=icon('go','search',nameOf('search'),'search');
  if(!['settings','graphList','template','toolbar'].includes(r.name))controls+=icon('go','settings',nameOf('settings'),'settings');
  $('bar').innerHTML=left+'<span class="grow"></span>'+controls;
  dock();
}
function dock() {
  $('dock').innerHTML=edit?editorBar():`<nav aria-label="${t('Workspace','فضای کار')}">${nav.map(n=>
    btn('nav',`<span>${I(n==='time'?'clock':n)}</span>${nameOf(n)}`,n,'','',stack[0].name===n?'aria-current="page"':'')).join('')}</nav>`;
  $('float').innerHTML=!edit&&['journal','day','tasks'].includes(r.name)?
    icon('capture','pen',t('Quick capture','ثبت سریع'),r.name==='tasks'?'todo':'','fab'):'';
}
function render(y=view.scrollTop) {
  root.lang=ui.lang;
  root.dir=t('ltr','rtl');
  root.classList.toggle('dark',ui.theme==='dark'||(ui.theme==='system'&&matchMedia('(prefers-color-scheme: dark)').matches));
  root.style.setProperty('--font',ui.font+'px');
  root.classList.toggle('compact',prefs.compact);
  document.querySelector('[name="theme-color"]').content=root.classList.contains('dark')?'#222421':'#fcfbf8';
  document.title='GraphDesk · '+nameOf(r.name);
  chrome();
  view.innerHTML=screens[r.name]();
  view.scrollTop=y;
  updateDay();
  tick();
}
function source(key,bid) {
  if(!g.docs[key])return;
  if(bid) {
    const list=blocks(key), i=list.findIndex(b=>b.id===+bid);
    let depth=list[i]?.depth;
    for(let j=i-1;j>=0&&depth>0;j--) {
      if(list[j].depth<depth) {
        delete g.folded[list[j].id];
        depth=list[j].depth;
      }
    }
  }
  const props={key,highlight:+bid||null};
  if(isDay(key))go('day',{...props,d:offset(key)});
  else go('page',props);
  if(bid) {
    const target=$('b'+bid);
    target?.scrollIntoView({block:'center'});
    target?.querySelector('.copy')?.focus({preventScroll:true});
  }
}
function checkpoint(key) {
  g.undo.push(clone(g.docs));
  if(g.undo.length>40)g.undo.shift();
  g.redo=[];
  if(key)g.docs[key].updated=now();
}
function travel(from,to) {
  if(!from.length)return;
  edit=null;
  to.push(clone(g.docs));
  g.docs=from.pop();
  if(r.name==='page'&&!g.docs[r.key])back();
  else render();
}

// Reading and writing share one outline. Only the focused row mounts a textarea.
function rich(text,interactive=true) {
  return text.split(/(\[\[[^[\]\n]+\]\])/g).map((part,i)=>{
    if(!(i%2))return esc(part);
    const label=part.slice(2,-2), key=resolve(label);
    return key&&interactive?btn('source',esc(title(key)),key,'ref',t('Open page ','باز کردن صفحهٔ ')+title(key)):
      `<span class="ref">${esc(key?title(key):label)}</span>`;
  }).join('');
}
function references(b,key) {
  return [...local(b.text).matchAll(/\[\[([^[\]\n]+)\]\]/g)].some(m=>resolve(m[1])===key);
}
function relatedOrder([a,p],[b,q]) {
  if(isDay(a))return isDay(b)?offset(b)-offset(a):1;
  if(isDay(b))return -1;
  // Stable sort preserves source order for identical timestamps.
  return (q.updated??q.created)-(p.updated??p.created)||q.created-p.created;
}
function related(key) {
  const links=all().filter(([k])=>k!==key).sort(relatedOrder)
    .flatMap(([k,p])=>p.blocks.filter(b=>references(b,key)).map(b=>({k,b})));
  if(!links.length&&isDay(key))return '';
  return `<details class="related" open><summary>${t('Related pages','صفحه‌های مرتبط')} · ${num(new Set(links.map(l=>l.k)).size)}</summary>`+
    (links.map(({k,b})=>{
      const list=blocks(k), start=list.indexOf(b), children=list.slice(start+1,endOf(list,start));
      return `<div class="snippet">${btn('source',I(isDay(k)?'journal':'page')+esc(title(k)),k+':'+b.id,'crumb')}
        <p dir="auto">${rich(local(b.text),false)}</p>${children.length?`<details><summary>${t('Nested notes','یادداشت‌های زیرمجموعه')} · ${num(children.length)}</summary>${children.map(c=>`<p dir="auto">${rich(local(c.text),false)}</p>`).join('')}</details>`:''}</div>`;
    }).join('')||sub(t('No backlinks yet.','هنوز پیوند ورودی ندارد.')))+ '</details>';
}
function endOf(list,i) {
  let j=i+1;
  while(j<list.length&&list[j].depth>list[i].depth)j++;
  return j;
}
function priority(p) {
  return `<span class="priority ${p}">${p||'–'}</span>`;
}
const priorities=()=>[['all',t('All','همه')],['A','A'],['B','B'],['C','C'],['',t('No priority','بدون اولویت')]];
function line(key,b,flat=false,virtual=false) {
  const v=key+':'+b.id, active=edit?.b===b, done=b.kind==='done', value=local(b.text);
  const marker=task(b)?btn('check',`<span>${done?I('check'):''}</span>`,v,'checkbox',t('Toggle completion','تغییر وضعیت')+' · '+value,
    `role="checkbox" aria-checked="${done}" ${virtual?'disabled':''}`):
    btn('options','<span></span>',v,'dot '+(g.folded[b.id]?'folded':''),t('Block options','گزینه‌های بلوک'),virtual?'disabled':'');
  const flag=task(b)&&(b.priority||flat)?btn('priority',priority(b.priority),v,'flag',t('Priority','اولویت')+' '+(b.priority||priorities().at(-1)[1])):'';
  const content=active?`<textarea id="editor" dir="auto" rows="1" aria-label="${t('Edit block','ویرایش بلوک')}" placeholder="${t('Write a note…','یادداشتی بنویسید…')}">${esc(edit.value)}</textarea>`:
    `<div class="copy" tabindex="0" role="group" aria-label="${esc(t('Edit ','ویرایش ')+value)}" data-a="edit" data-v="${v}" dir="auto">${rich(value)||sub(t('Write a note…','یادداشتی بنویسید…'))}</div>`;
  return `<div id="b${b.id}" class="block ${b.kind} ${active?'editing':''} ${!edit&&r.highlight===b.id?'hit':''} ${b.depth&&!flat?'nested':''}"
    style="--level:${flat?0:Math.min(b.depth,4)};${b.size?'--size:'+b.size+'px':''}">
    ${marker}<div class="grow">${content}${b.record?btn('record',I('clock')+`<bdi>${num(b.record.join(' – '))}</bdi>`,v,'record'):''}</div>${flag}</div>`;
}
function templateRows() {
  let level=0;
  return local(prefs.template).split('\n').filter(l=>l.trim()).map((line,i)=>{
    const heading=line.startsWith('# '), todo=/^\s*- \[ \]/.test(line);
    const depth=heading?0:Math.min(level+1,4,Math.floor(line.match(/^\s*/)[0].length/2));
    level=depth;
    const value=line.replace(/^\s*(# |- \[ \] ?|- )/,'');
    return {id:'v'+i,text:(heading&&prefs.symbol?prefs.symbol+' ':'')+value,depth,
      kind:heading?'h':todo?'todo':'text',size:heading?+prefs.size:null,priority:'',when:0};
  });
}
function eligible(key) {
  // A cleared document is a tombstone. Visiting a date never creates a document.
  return isDay(key)&&!g.docs[key]&&prefs.enabled&&!!local(prefs.template).trim();
}
function createDay(key,tree=[]) {
  if(g.docs[key])return;
  tree.forEach(b=>{b.id=id();b.stamp=id();});
  g.docs[key]={created:now(),sequence:id(),blocks:tree};
}
function outline(key) {
  const preview=eligible(key), session=edit?.key===key?edit:null;
  const list=preview?(session?.tree||templateRows()):blocks(key);
  let html=preview?`<div class="previewLabel">${I('template')}${t('Preview · type to apply','پیش‌نمایش · با نوشتن اعمال می‌شود')}</div>`:'';
  let hidden=Infinity;
  for(const b of list) {
    if(b.depth>hidden)continue;
    hidden=Infinity;
    if(isDay(key)&&!prefs.completed&&b.kind==='done'&&b.id!==r.highlight&&edit?.b!==b)continue;
    html+=line(key,b,false,preview);
    if(g.folded[b.id])hidden=b.depth;
  }
  if(session?.extra)html+=line(key,session.b,false,true);
  else html+=btn('add',I('plus')+(list.length?t('Add block','افزودن بلوک'):t('Write your first note','اولین یادداشت را بنویسید')),key,'add');
  return html;
}
function begin(key,bid) {
  const tree=eligible(key)?templateRows():null;
  const b=bid?(tree||blocks(key)).find(b=>String(b.id)===String(bid)):block('');
  if(!b)return;
  r.highlight=null;
  edit={key,b,tree,extra:!bid,dirty:false,value:local(b.text)};
  refreshEditor();
}
function focusEditor() {
  const el=$('editor');
  if(!el||!edit)return;
  el.focus({preventScroll:true});
  el.setSelectionRange(edit.start??el.value.length,edit.end??el.value.length);
  resizeEditor(el);
  el.scrollIntoView({block:'nearest'});
}
function resizeEditor(el) {
  el.style.height='0px';
  el.style.height=el.scrollHeight+'px';
}
function refreshEditor() {
  const x=$('tools')?.scrollLeft || 0;
  render();
  if($('tools'))$('tools').scrollLeft=x;
  focusEditor();
}
function commitInput(value) {
  const e=edit;
  if(!e||value===e.value)return;
  if(!e.dirty) {
    if((e.tree||e.extra)&&(!value.trim()||value.trim()===e.value.trim())) {
      e.value=value;
      return;
    }
    checkpoint();
    const previewIds=(e.tree||[]).map(b=>b.id);
    createDay(e.key,e.tree||[]);
    // Keep the live textarea and IME. Bind surrounding targets to committed IDs.
    previewIds.forEach((v,i)=>{
      const node=$('b'+v), bid=e.tree[i].id;
      if(!node)return;
      node.id='b'+bid;
      for(const control of node.querySelectorAll('[data-v]')) {
        if(control.dataset.v===e.key+':'+v) {
          control.dataset.v=e.key+':'+bid;
          control.removeAttribute('disabled');
        }
      }
    });
    $('b'+e.b.id)?.querySelector('.dot, .checkbox')?.removeAttribute('disabled');
    if(e.extra)blocks(e.key).push(e.b);
    e.tree=null;
    e.extra=false;
    e.dirty=true;
    $('bar').querySelector('[data-a="undo"]').disabled=false;
    $('bar').querySelector('[data-a="redo"]').disabled=true;
    $('editor')?.closest('.day')?.querySelector('.previewLabel')?.remove();
  }
  e.value=value;
  e.b.text=value;
  g.docs[e.key].updated=now();
}
function finish() {
  if(!edit)return;
  const bid=edit.b.id;
  r.highlight=null;
  edit=null;
  render();
  ($('b'+bid)?.querySelector('.copy')||view).focus({preventScroll:true});
}
function insertSibling() {
  if(r.name==='tasks'||edit.extra||edit.tree){finish();return;}
  const {key,b,start,end,value}=edit, list=blocks(key);
  const i=list.indexOf(b), pos=start??value.length;
  checkpoint(key);
  const next=block(value.slice(end??pos),b.depth,task(b)?'todo':'text');
  b.text=value.slice(0,pos);
  list.splice(endOf(list,i),0,next);
  begin(key,next.id);
  edit.start=edit.end=0;
  focusEditor();
}
function removeBlock(key,b,transfer=false) {
  const list=blocks(key), i=list.indexOf(b);
  checkpoint(key);
  list.splice(i,endOf(list,i)-i);
  edit=null;
  if(transfer&&list.length)begin(key,list[Math.max(0,i-1)].id);
  else {render();toast(t('Block deleted','بلوک حذف شد'),'undo',t('Undo','واگرد'));}
}
function moveBlock(key,b,action) {
  const list=blocks(key), i=list.indexOf(b), end=endOf(list,i);
  let prev=i-1;
  while(prev>=0&&list[prev].depth>b.depth)prev--;
  const canPrev=prev>=0&&list[prev].depth===b.depth;
  if((action==='up'||action==='indent')&&!canPrev||action==='outdent'&&!b.depth||
     action==='down'&&list[end]?.depth!==b.depth||action==='indent'&&b.depth>=4) {
    toast(t('At the edge of this outline','به مرز این فهرست رسیدید'));return;
  }
  checkpoint(key);
  if(action==='indent'||action==='outdent') {
    for(const node of list.slice(i,end))node.depth+=action==='indent'?1:-1;
    if(canPrev)delete g.folded[list[prev].id];
  } else {
    const target=action==='up'?prev:endOf(list,end)-(end-i);
    list.splice(target,0,...list.splice(i,end-i));
  }
  if(edit)refreshEditor();else render();
}
function toolLabel(key) {
  return local({
    link:pair('Page link','پیوند صفحه'),tasks:pair('Toggle task','تغییر نوع کار'),
    indent:pair('Indent','افزایش تورفتگی'),outdent:pair('Outdent','کاهش تورفتگی'),
    up:pair('Move up','بالا بردن'),down:pair('Move down','پایین بردن'),clock:pair('Time record','ثبت زمان'),
    tomorrow:pair('Move to tomorrow','انتقال به فردا'),more:pair('Block options','گزینه‌های بلوک')
  }[key]);
}
function editorBar() {
  const flat=r.name==='tasks';
  return `<div class="row editorBar"><div id="tools">${prefs.tools.filter(k=>!prefs.hidden.includes(k)&&(!flat||['link','more','clock'].includes(k)))
    .map(k=>icon('tool',k==='tomorrow'?'cal':k,toolLabel(k),k)).join('')}${icon('customize','keyboard',nameOf('toolbar'))}</div>
    ${icon('finish','check',t('Done','تأیید'),'','primary')}</div>`;
}
function options(key,b) {
  const v=key+':'+b.id,list=blocks(key),i=list.indexOf(b);
  show('options',toolLabel('more'),
    segment('kind',[['text',t('Text','متن')],['h',t('Heading','عنوان')],['todo',t('To-do','کار')]],task(b)?'todo':b.kind)+
    (task(b)?group(t('Priority','اولویت'))+segment('setPriority',priorities().slice(1),b.priority):'')+
    (task(b)&&!isDay(key)?option('taskDate','cal',t('Task date','تاریخ کار'),v,
      b.explicit==null?t('Use conversion date','تاریخ تبدیل به کار'):date(b.explicit)):'')+
    (list[i+1]?.depth>b.depth?option('fold',g.folded[b.id]?'down':'up',g.folded[b.id]?t('Expand','گسترش'):t('Collapse','جمع کردن'),v):'')+
    option('record','clock',toolLabel('clock'),v)+
    option('child','indent',t('Add child','افزودن زیرمجموعه'),v)+
    btn('delete',I('bin')+t('Delete block and children','حذف بلوک و زیرمجموعه‌ها'),v,'option danger'),{key,b});
}
function setKind(b,kind) {
  if(kind==='todo'&&!task(b)){b.when=0;b.stamp=id();delete b.approx;delete b.explicit;}
  if(kind!=='todo')b.priority='';
  b.kind=kind;
}
function record(key,b) {
  show('record',toolLabel('clock'),form('record',field('from',t('Start','شروع'),b.record?.[0]||'09:00','time')+
    field('to',t('End','پایان'),b.record?.[1]||'10:00','time'))+
    (b.record?btn('unrecord',t('Remove record','حذف زمان'),'','danger wide'):''),{key,b});
}

// Journal. The landscape stays at the trailing edge in both writing directions.
function hills(d) {
  const winter=[11,0,1].includes(new Date(BASE+d*DAY).getUTCMonth());
  return `<svg class="hills ${winter?'winter':''}" aria-hidden="true" viewBox="0 0 188 92" preserveAspectRatio="xMaxYMax slice">
    <circle cx="121" cy="33" r="18" fill="#eac182"/>
    <path d="M0 64Q30 46 50 48T96 48Q137 30 157 39T205 38V94H0" fill="#d7ddc7"/>
    <path d="M0 83Q37 47 74 53T132 62L188 41V92H0" fill="#b9c5a1"/>
    <path d="M0 87Q42 70 76 72C127 76 149 42 195 52V95H0" fill="#919f79"/>
    <path d="M17 92Q54 69 99 76T190 68V95" fill="#74835c"/>
    <g fill="#526644">${[91,113,139,145,153,167,174,181,187].map((x,i)=>{
      const h=[13,9,16,24,18,30,22,35,27][i];
      return `<path transform="translate(${x} ${88-(x-91)*.19}) scale(${h/30})" d="M0-30l-5 14h2l-5 12h7v7h2v-7h7L3-16h2Z"/>`;
    }).join('')}<path d="M57 92Q140 79 188 65V92Z"/></g>
    <path d="M72 23q4-1 6 3 2-4 6-4m3-7q3 0 4 2 2-3 5-3" stroke="#647153" stroke-width="1.5" fill="none"/></svg>`;
}
function journal() {
  const days=[r.d];
  if(prefs.continuous)days.push(...all().filter(([k,p])=>isDay(k)&&offset(k)<r.d&&p.blocks.length)
    .map(([k])=>offset(k)).sort((a,b)=>b-a));
  return `<div class="journalHead row"><h1 class="grow">${nameOf('journal')}</h1>
    ${icon('step','left',t('Previous day','روز قبل'),-1)}
    ${btn('today',relative(0),'','today')}
    ${icon('step','right',t('Next day','روز بعد'),1)}
    ${icon('calendar','cal',t('Calendar','تقویم'))}
    ${icon('filters','filter',t('Journal settings and filters','تنظیمات و فیلترهای روزنوشت'))}</div>`+
    days.map(d=>{
      const key=journalKey(d);
      const time=prefs.tracked?intervalsOn(d):[];
      const habits=prefs.scheduled?scheduled(d):[];
      return `<section class="day" data-day="${d}">
        ${btn('calendar',hills(d)+`<span class="dateText"><strong>${relative(d)}</strong>${sub((Math.abs(d)<=1?weekday(d)+' · ':'')+date(d))}</span>`,d,'banner')}
        ${outline(key)}
        ${time.length?option('dailyReport','clock',t('Tracked time','زمان ثبت‌شده'),d,duration(total(time))):''}
        ${habits.length?group(t('Scheduled habits','عادت‌های برنامه‌ریزی‌شده'))+habits.map(h=>option('habit','habits',esc(local(h.name)),h.id,num(h.time))).join(''):''}
        ${prefs.related?related(key):''}
      </section>`;
    }).join('')+(prefs.continuous?`<p class="end">${t('Beginning of this journal','آغاز این روزنوشت')}</p>`:
    btn('step',I('left')+t('Previous day','روز قبل'),-1,'wide subtle'));
}
function updateDay() {
  if(!['journal','day'].includes(r.name))return;
  const edge=view.getBoundingClientRect().top+95;
  r.visible=r.d;
  for(const s of view.querySelectorAll('.day'))if(s.getBoundingClientRect().top<=edge)r.visible=+s.dataset.day;
}
function reveal(d) {
  edit=null;
  r.d=d;r.highlight=null;
  render(0);
  view.focus({preventScroll:true});
}
function journalPrefs() {
  return segment('mode',[['continuous',t('Continuous','پیوسته')],['single',t('Day by day','روز به روز')]],prefs.continuous?'continuous':'single')+
    toggle('completed',t('Show completed tasks','نمایش کارهای انجام‌شده'),prefs.completed)+
    toggle('related',t('Related pages','صفحه‌های مرتبط'),prefs.related)+
    toggle('tracked',t('Tracked time','زمان ثبت‌شده'),prefs.tracked)+
    toggle('scheduled',t('Scheduled habits','عادت‌های برنامه‌ریزی‌شده'),prefs.scheduled)+
    option('go','template',nameOf('template'),'template',prefs.enabled?t('On','روشن'):t('Off','خاموش'));
}
function calendar(d) {
  const dayNum=n=>Number(new Intl.DateTimeFormat('en-US-u-ca-'+ui.calendar,{day:'numeric',timeZone:'UTC'}).format(BASE+n*DAY));
  const first=d-dayNum(d)+1;
  let next=first+28;
  while(next-first<31&&dayNum(next)!==1)next++;
  const saturday=ui.calendar==='persian';
  let cells=t(saturday?['Sa','Su','Mo','Tu','We','Th','Fr']:['Su','Mo','Tu','We','Th','Fr','Sa'],
    saturday?['ش','ی','د','س','چ','پ','ج']:['ی','د','س','چ','پ','ج','ش']).map(sub).join('');
  cells+='<span></span>'.repeat((new Date(BASE+first*DAY).getUTCDay()+Number(saturday))%7);
  for(let n=first;n<next;n++) {
    const has=blocks(journalKey(n)).length;
    cells+=btn('pickDate',num(n-first+1),n,(has?'has ':'')+(n===0?'primary':''),date(n)+(has?t(', has notes','، دارای یادداشت'):''),
      `aria-pressed="${n===r.visible}"`);
  }
  show('calendar',t('Calendar','تقویم'),`<div class="row spread">${icon('month','left',t('Previous month','ماه قبل'),first-1)}
    <strong>${date(d,{month:'long',year:'numeric'})}</strong>${icon('month','right',t('Next month','ماه بعد'),next)}</div>
    <div class="calendar">${cells}</div>${sub(t('Dots mark days with notes.','نقطه نشان‌دهندهٔ روز دارای یادداشت است.'))}${btn('pickDate',relative(0),0,'wide subtle')}`);
}
function capture(todo=false) {
  show('capture',t('Quick capture','ثبت سریع'),sub(nameOf('journal')+' · '+date(0))+
    form('capture',area('text',t('Add to today','افزودن به امروز'),g.capture,'autofocus required')+
    `<label class="tick"><input type="checkbox" name="todo" ${todo?'checked':''}>${t('Make a task','تبدیل به کار')}</label>`,t('Add to today','افزودن به امروز')));
}
function appendToday(text,todo) {
  const key='@0', b=block(text,0,todo?'todo':'text');
  const anchor=view.querySelector(`[data-day="${r.visible}"]`);
  const old=anchor?.getBoundingClientRect().top;
  checkpoint();
  createDay(key,eligible(key)?templateRows():[]);
  blocks(key).push(b);
  render();
  if(anchor&&+anchor.dataset.day!==0)view.scrollTop+=view.querySelector(`[data-day="${anchor.dataset.day}"]`).getBoundingClientRect().top-old;
  toast(t('Added to today','به امروز اضافه شد'),'source',t('View','نمایش'),key+':'+b.id);
}

// Pages & retrieval. Filter before matching. Never sort this list by title or journal day.
const newest=(a,b)=>b[1].created-a[1].created||(b[1].sequence||0)-(a[1].sequence||0)||a[0].localeCompare(b[0]);
function pageRow([key,p]) {
  const journal=isDay(key);
  const created=short(Math.floor(p.created/86400))+' · '+hm(p.created);
  return btn('source',I(journal?'journal':'page')+`<span class="grow"><span class="pageName"><bdi>${esc(title(key))}</bdi>
    ${journal?tag(nameOf('journal')):''}</span>${sub(t('Created ','ایجاد ')+created)}</span>`+
    (p.pin?I('pin'):I('right')),key,'option pageRow');
}
function results(global=false) {
  const q=r.q.trim(), pool=all().filter(([key])=>global||r.include||!isDay(key)).sort(newest);
  const pages=pool.filter(([k])=>matches(title(k),q));
  const hits=q?pool.flatMap(([k,p])=>p.blocks.filter(b=>matches(local(b.text),q)).map(b=>
    btn('source',`<span class="grow">${sub(esc(title(k)))}<bdi>${rich(local(b.text),false)}</bdi></span>`,k+':'+b.id,'option result'))):[];
  return (pages.length?group((global?nameOf('pages'):t('Newest created first','تازه‌ترین صفحه‌ها'))+' · '+num(pages.length))+pages.map(pageRow).join(''):'')+
    (hits.length?group(t('Matching blocks','بلوک‌های پیدا‌شده')+' · '+num(hits.length))+hits.join(''):'')||
    empty(q?t('No matches','نتیجه‌ای پیدا نشد'):t('No pages yet','هنوز صفحه‌ای نیست'),
      q?t('Try a different phrase.','عبارت دیگری را امتحان کنید.'):t('Start with a new page.','صفحه‌ای بسازید.'),'search');
}
function pages() {
  return heading(nameOf('pages'),btn('newPage',I('plus')+t('New page','صفحهٔ جدید'),'','primary'))+
    searchBox('pages',t('Search pages and blocks','جست‌وجوی صفحه‌ها و بلوک‌ها'),r.q)+
    toggle('include',t('Include journal days','نمایش روزهای روزنوشت'),!!r.include)+
    `<div id="results" aria-live="polite">${results()}</div>`;
}
function search() {
  return heading(nameOf('search'))+searchBox('search',t('Search this graph','جست‌وجو در این گراف'),r.q)+
    `<div id="results" aria-live="polite">${results(true)}</div>`;
}
function detail() {
  const k=r.key,p=g.docs[k];
  if(!p)return empty(t('Page unavailable','صفحه در دسترس نیست'));
  const child=all().filter(([key])=>!isDay(key)&&title(key).startsWith(title(k)+' / '));
  const parent=title(k).includes(' / ')?resolve(title(k).split(' / ').slice(0,-1).join(' / ')):null;
  return (parent?btn('source',I('left')+esc(title(parent)),parent,'crumb'):'')+
    heading(esc(title(k)),icon('pin','pin',p.pin?t('Unpin','برداشتن سنجاق'):t('Pin page','سنجاق صفحه'),'',
      p.pin?'subtle':'')+icon('rename','edit',t('Rename page','تغییر نام صفحه')))+
    sub(t('Created ','ایجاد ')+date(Math.floor(p.created/86400)))+
    (r.highlight?btn('back',I('left')+t('Back to ','بازگشت به ')+nameOf(stack.at(-2).name),'','crumb'):'')+
    `<section class="outline">${outline(k)}</section>`+
    (child.length?group(t('Child pages','زیرصفحه‌ها'))+child.map(pageRow).join(''):'')+related(k);
}
function pageForm(mode,value) {
  const rename=mode==='rename';
  show(mode,rename?t('Rename page','تغییر نام صفحه'):t('New page','صفحهٔ جدید'),
    form('page',field('title',t('Page title','عنوان صفحه'),value,'text','required autofocus maxlength="110"'),
    rename?saveLabel():t('Create page','ایجاد صفحه')));
}
function pickerRows(q) {
  return all().filter(([k])=>!isDay(k)&&matches(title(k),q)).sort(newest)
    .map(([k])=>option('link','page',esc(title(k)),k)).join('')||empty(t('No matching pages','صفحه‌ای پیدا نشد'));
}
function picker() {
  const q=edit.value.slice(edit.start,edit.end);
  show('picker',toolLabel('link'),searchBox('picker',t('Find a page','یافتن صفحه'),q)+
    btn('newLink',I('plus')+t('New page','صفحهٔ جدید'),'','wide subtle')+`<div id="choices">${pickerRows(q)}</div>`);
  sheet.querySelector('input').focus();
}
function insertLink(k) {
  const e=edit, ref='[['+title(k)+']]';
  const after=e.value.slice(e.end);
  const value=e.value.slice(0,e.start)+ref+after;
  commitInput(value);
  e.start=e.end=value.length-after.length;
  refreshEditor();
}
function savePage(input,mode) {
  const label=input.normalize('NFC').split('/').map(s=>s.trim()).join(' / ');
  const existing=resolve(label);
  if(!label||label.split(' / ').some(s=>!s)||/[\[\]\n]/.test(label)||/^\d{4}[-/]\d{1,2}[-/]\d{1,2}$/.test(input))
    return fail(t('Choose a page title without brackets or a date.','عنوانی بدون کروشه یا تاریخ انتخاب کنید.'));
  if(existing&&!(mode==='rename'&&existing===r.key))return fail(t('That title already exists.','این عنوان قبلاً استفاده شده است.'));
  checkpoint();
  dismiss(false);
  if(mode==='rename') {
    const old=title(r.key);
    for(const [k,p] of all()) {
      for(const b of p.blocks) {
        const rename=s=>s.replace(/\[\[([^[\]\n]+)\]\]/g,(m,n)=>{
          if(resolve(n)!==r.key)return m;
          p.updated=now();
          return '[['+label+']]';
        });
        b.text=Array.isArray(b.text)?b.text.map(rename):rename(b.text);
      }
      if(!isDay(k)&&title(k).startsWith(old+' / ')) {
        p.title=label+title(k).slice(old.length);
        p.updated=now();
      }
    }
    g.docs[r.key].title=label;
    g.docs[r.key].updated=now();
    render();
  } else {
    let path='',key;
    for(const part of label.split(' / ')) {
      path=path?path+' / '+part:part;
      key=resolve(path);
      if(!key){key='p'+id();g.docs[key]={title:path,created:now(),sequence:id(),blocks:[]};}
    }
    if(mode==='newLink')insertLink(key);
    else {source(key);begin(key);}
  }
}

// A task belongs to exactly one block. Backlinks never participate in this query.
function tasks() {
  const tasks=all().flatMap(([k,p])=>p.blocks.filter(task).map(b=>({
    k,b,d:isDay(k)?offset(k):(b.explicit??b.when)
  }))).filter(({b})=>(b.kind==='done')===(r.status==='done')&&(r.priority==='all'||r.priority===b.priority))
    .sort((a,b)=>b.d-a.d||b.b.stamp-a.b.stamp);
  let prev;
  return heading(nameOf('tasks'),tag(num(tasks.length)))+
    segment('status',[['open',t('Open','باز')],['done',t('Completed','انجام‌شده')]],r.status)+
    group(t('Priority','اولویت'))+segment('filterPriority',priorities(),r.priority)+
    (tasks.map(({k,b,d})=>{
      const head=d!==prev?group((Math.abs(d)<=1?relative(d)+' · ':'')+date(d)):'';
      prev=d;
      const meta=isDay(k)?nameOf('journal')+t(' › ',' ‹ ')+title(k):title(k);
      const reason=b.explicit!=null?t('Task date','تاریخ کار'):b.approx?t('≈ Approximate conversion','≈ زمان تقریبی تبدیل'):t('Converted to to-do','تبدیل به کار');
      return head+`<article class="taskRow">${line(k,b,true)}${btn('source',I(isDay(k)?'journal':'page')+
        `<span>${esc(meta)}${isDay(k)?'':sub(reason+' · '+short(d))}</span>`,k+':'+b.id,'crumb')}</article>`;
    }).join('')||empty(t('No matching tasks','کاری پیدا نشد'),t('Try another priority or status.','اولویت یا وضعیت دیگری را امتحان کنید.'),'tasks'));
}

// Habit records span the last two weeks, ending on the fixed demo day.
const scheduled=d=>g.habits.filter(h=>!h.archived&&(d-h.anchor)%h.days===0).sort((a,b)=>a.time.localeCompare(b.time));
const habitBy=i=>g.habits.find(h=>h.id===+i);
const hits=h=>h.record.split('1').length-1;
function habitRow(h) {
  const done=h.record.endsWith('1'),due=scheduled(0).includes(h);
  const next=Array.from({length:h.days},(_,i)=>i+1).find(n=>(n-h.anchor)%h.days===0);
  const when=due&&!done?(h.time<'14:32'?t('Overdue','گذشته از موعد'):t('Due today','مهلت امروز')):
    t('Next ','نوبت بعد ')+short(next);
  const check=btn('habitCheck',`<span>${done?I('check'):''}</span>`,h.id,'checkbox round '+(done?'filled':''),
    t('Log completion','ثبت انجام')+' '+local(h.name),`role="checkbox" aria-checked="${done}"`);
  return `<article class="habit row">${h.archived?'':check}${btn('habit',`<strong dir="auto">${esc(local(h.name))}</strong>${sub(h.archived?t('Archived','بایگانی‌شده'):when+' · '+num(h.time))}
    <span class="spark" aria-hidden="true">${[...h.record].map(c=>`<i class="${c==='1'?'on':''}"></i>`).join('')}</span>`,h.id,'grow habitName')}
    ${icon('editHabit','edit',t('Edit habit','ویرایش عادت'),h.id)}</article>`;
}
function habits() {
  const due=scheduled(0), done=due.filter(h=>h.record.endsWith('1')).length;
  const other=g.habits.filter(h=>!h.archived&&!due.includes(h));
  if(r.name==='archived')return heading(nameOf('archived'))+(g.habits.filter(h=>h.archived).map(habitRow).join('')||empty(t('Nothing archived','بایگانی خالی است')));
  return heading(nameOf('habits'),btn('editHabit',I('plus')+t('New habit','عادت جدید'),'','primary'))+
    (due.length?`<section class="summary">${row(t('Due today','برای امروز'),`<strong>${num(done+' / '+due.length)}</strong>`)}
      <progress value="${done}" max="${due.length}"></progress></section>`+due.map(habitRow).join(''):
      empty(t('Nothing scheduled today','امروز برنامه‌ای ندارید'),t('Set up a habit with a deadline.','برای عادت خود زمان تعیین کنید.'),'habits'))+
    (other.length?group(t('Upcoming','پیش رو'))+other.map(habitRow).join(''):'')+
    option('go','history',nameOf('archived'),'archived');
}
function habitDetail() {
  const h=habitBy(r.id);
  let streak=0;
  for(let i=13;i>=0;i--) {
    if((i-13-h.anchor)%h.days)continue;
    if(h.record[i]==='1')streak++;else if(i!==13)break;
  }
  const score=hits(h)*h.step;
  return heading(esc(local(h.name)),icon('editHabit','edit',t('Edit habit','ویرایش عادت'),h.id))+
    sub(t('Every ','هر ')+num(h.days)+t(' day(s) at ',' روز ساعت ')+num(h.time))+
    group(t('Progress · last 14 days','پیشرفت · ۱۴ روز اخیر'))+
    `<div class="summary stats">${[[hits(h),t('Completed','انجام‌شده')],[streak,t('In a row','پیاپی')],[score,t('Points','امتیاز')]].map(
      ([n,l])=>`<div><strong>${num(n)}</strong>${sub(l)}</div>`).join('')}</div>`+
    group(nameOf('history'))+sub(t('Tap a date to log or correct a check-in.','برای ثبت یا اصلاح، تاریخ را لمس کنید.'))+
    `<div class="week">${[...h.record].map((c,i)=>btn('log',sub(date(i-13,{weekday:'narrow'}))+date(i-13,{day:'numeric'}),i,'',date(i-13),`aria-pressed="${c==='1'}"`)).join('')}</div>`+
    sub(date(-13)+' – '+date(0))+
    btn('archive',h.archived?t('Restore habit','بازگرداندن عادت'):t('Archive habit','بایگانی عادت'),h.id,'wide subtle');
}
function checkHabit(h,index) {
  const a=[...h.record];
  a[index]=a[index]==='1'?'0':'1';h.record=a.join('');
  render();
  toast(a[index]==='1'?t('Completion recorded','انجام ثبت شد'):t('Check-in removed','ثبت حذف شد'));
}
function habitForm(h) {
  show('habit',h?t('Edit habit','ویرایش عادت'):t('New habit','عادت جدید'),
    form('habit',field('name',t('Habit name','نام عادت'),h?local(h.name):'','text','required autofocus maxlength="80"')+
      field('time',t('Deadline','مهلت'),h?.time||'18:00','time')+
      field('days',t('Repeat every (days)','تکرار هر چند روز'),h?.days??1,'number','min="1" max="30" required')+
      field('step',t('Points per completion','امتیاز هر بار انجام'),h?.step??5,'number','min="0" max="100" required')),
    {h});
}

// Timers run independently, including while another destination is open.
const intervalsOn=d=>g.intervals.filter(x=>x.d===d);
const total=list=>list.reduce((sum,x)=>sum+(x.end??now())-x.start,0);
const activityName=x=>local(g.activities[x.activity]);
const intervalBy=i=>g.intervals.find(x=>x.id===+i);
function tick() {
  for(const node of view.querySelectorAll('[data-timer]')) {
    node.textContent=duration(now()-Number(node.dataset.timer),true);
  }
}
function timeRow(x) {
  return btn('interval',`<span class="grow"><bdi>${esc(activityName(x))}</bdi>${sub(short(x.d)+' · '+hm(x.start)+' – '+(x.end==null?t('Now','اکنون'):hm(x.end)))}</span>
    <strong>${duration(total([x]))}</strong>${I('edit')}`,x.id,'option');
}
function timeView() {
  const running=g.intervals.filter(x=>x.end===null);
  return heading(t('Time tracking','ثبت زمان'),icon('interval','plus',t('Add interval','افزودن بازه')))+
    segment('timeTab',[['time',t('Overview','نمای کلی')],['history',nameOf('history')]],'time')+
    group(t('Running','در حال اجرا'))+
    (running.map(x=>`<div class="timer row">${btn('interval',`<bdi>${esc(activityName(x))}</bdi><strong dir="ltr" data-timer="${x.start}"></strong>`,x.id,'grow')}
      ${btn('stop',I('stop')+t('Stop','توقف'),x.id,'primary')}</div>`).join('')||
      empty(t('No active timer','زمان‌سنجی فعال نیست'),t('Start an activity below.','یک فعالیت را شروع کنید.'),'clock'))+
    row(group(t('Activities','فعالیت‌ها')),btn('newActivity',I('plus')+t('Activity','فعالیت'),'','crumb'))+
    g.activities.map((n,i)=>{
      const active=running.some(x=>x.activity===i);
      return btn('start',I(active?'clock':'play')+`<span class="grow" dir="auto">${esc(local(n))}</span>`+
        sub(active?t('Running','در حال اجرا'):t('Start','شروع')),i,'option','',active?'disabled':'');
    }).join('')+option('dailyReport','history',t('Today’s report','گزارش امروز'),0,duration(total(intervalsOn(0))));
}
function history() {
  const count=r.week?7:1;
  const list=g.intervals.filter(x=>x.d<=r.d&&x.d>r.d-count).sort((a,b)=>b.d-a.d||b.start-a.start);
  const summary=g.activities.map((n,i)=>[local(n),total(list.filter(x=>x.activity===i))]).filter(([,v])=>v>0);
  return heading(nameOf(r.name),icon('interval','plus',t('Add interval','افزودن بازه')))+
    (r.name==='history'?segment('timeTab',[['time',t('Overview','نمای کلی')],['history',nameOf('history')]],'history'):'')+
    `<div class="row spread range">${icon('range','left',t('Previous period','بازهٔ قبل'),-count)}
      <strong>${r.week?date(r.d-6,{month:'short',day:'numeric'})+' – ':''}${short(r.d)}</strong>
      ${icon('range','right',t('Next period','بازهٔ بعد'),count,'',r.d===0?'disabled':'')}</div>`+
    segment('period',[['day',t('Day','روز')],['week',t('Week','هفته')]],r.week?'week':'day')+
    (list.length?`<div class="summary">${row(t('Total time','مجموع زمان'),`<strong>${duration(total(list))}</strong>`)}
      <div class="bar">${summary.map(([,v],i)=>`<i style="width:${100*v/total(list)}%;opacity:${1-(i%4)*.17}"></i>`).join('')}</div>
      ${summary.map(([n,v])=>row(sub(esc(n)),sub(duration(v)))).join('')}</div>`+group(t('Intervals','بازه‌ها'))+list.map(timeRow).join(''):
      empty(t('No time logged','زمانی ثبت نشده است'),t('Choose a different period.','بازهٔ دیگری انتخاب کنید.'),'clock'));
}
function intervalForm(x) {
  if(!g.activities.length){activityForm();return;}
  const choices=g.activities.map((n,i)=>[i,local(n)]);
  const d=x?.d??r.d;
  const dates=[...new Set([d,...Array.from({length:14},(_,i)=>-i)])].sort((a,b)=>b-a).map(n=>[n,date(n)]);
  const format=s=>pad(Math.floor(s/3600)%24)+':'+pad(Math.floor(s/60)%60);
  show('interval',x?t('Edit interval','ویرایش بازه'):t('Add interval','افزودن بازه'),
    form('interval',select('activity',t('Activity','فعالیت'),choices,x?.activity??0)+select('date',t('Day','روز'),dates,d)+
      field('from',t('Start','شروع'),format(x?.start??32400),'time')+
      field('to',t('End','پایان'),x?(x.end===null?'':format(x.end)):'10:00','time','')+
      sub(t('Leave end blank to run a timer today.','برای شروع زمان‌سنج امروز، پایان را خالی بگذارید.')))+
      (x?btn('deleteInterval',t('Delete interval','حذف بازه'),x.id,'wide danger'):''),{x});
}
function activityForm() {
  show('activity',t('New activity','فعالیت جدید'),form('activity',field('name',t('Activity name','نام فعالیت'),'','text','autofocus required maxlength="80"')));
}

function settings() {
  return heading(nameOf('settings'))+group(t('Appearance','ظاهر'))+
    select('theme',t('Theme','پوسته'),[['light',t('Light','روشن')],['dark',t('Dark','تیره')],['system',t('System','سیستم')]],ui.theme)+
    select('font',t('Editor font size','اندازهٔ متن ویرایشگر'),[[15,t('Small','کوچک')],[16,t('Default','پیش‌فرض')],[18,t('Large','بزرگ')],[20,t('Extra large','خیلی بزرگ')]],ui.font)+
    select('lang',t('Language','زبان'),[['en','English'],['fa','فارسی']],ui.lang)+
    select('calendar',t('Calendar','تقویم'),[['gregory',t('Gregorian','میلادی')],['persian',t('Jalali','هجری شمسی')]],ui.calendar)+
    toggle('compact',t('Compact writing','نوشتار فشرده'),prefs.compact)+
    group(nameOf('journal')+' · '+esc(local(g.name)))+journalPrefs()+
    option('go','keyboard',nameOf('toolbar'),'toolbar')+
    group(t('Workspace','فضای کار'))+
    option('go','graph',nameOf('graphs'),'graphList',esc(local(g.name)))+
    option('go','page',nameOf('legacy'),'legacy')+
    option('go','history',nameOf('recovery'),'recovery')+
    `<p class="end">${t('GraphDesk demo · Sample data resets on reload.','نسخهٔ نمایشی گراف‌دسک · با بارگذاری دوباره، داده‌ها بازنشانی می‌شوند.')}</p>`;
}
function templatePreview() {
  return templateRows().map(b=>`<div dir="auto" style="padding-inline-start:${b.depth*16}px">${b.kind==='h'?`<strong style="font-size:${b.size}px">${esc(b.text)}</strong>`:
    (task(b)?'☐ ':'• ')+esc(b.text)}</div>`).join('')||sub(t('Add a line to preview it.','برای پیش‌نمایش یک خط اضافه کنید.'));
}
function template() {
  return heading(nameOf('template'))+
    toggle('enabled',t('Enable daily template','فعال کردن الگوی روزانه'),prefs.enabled)+
    `<p class="hint">${t('Only unused days show a preview. Your first edit or capture applies it once. Clearing a day keeps it blank.',
      'فقط روزهای استفاده‌نشده پیش‌نمایش دارند. اولین ویرایش یا ثبت سریع، الگو را یک بار اعمال می‌کند. روز پاک‌شده خالی می‌ماند.')}</p>`+
    select('size',t('Heading size','اندازهٔ عنوان'),[16,19,22,25].map(n=>[n,num(n)]),prefs.size)+
    select('symbol',t('Heading icon','نماد عنوان'),[['',t('None','بدون نماد')],...['☼','✧','❧','◇','✎','◉'].map(x=>[x,x])],prefs.symbol)+
    area('template',t('Template content','متن الگو'),local(prefs.template),'class="templateText"')+
    sub(t('Use # for a heading, - for a note, - [ ] for a task. Two spaces indent.','برای عنوان از #، برای یادداشت از - و برای کار از ‎- [ ]‎ استفاده کنید. دو فاصله برای تورفتگی.'))+
    btn('starter',t('Restore starter text','بازنشانی متن اولیه'),'','crumb')+group(t('Preview','پیش‌نمایش'))+
    `<div class="preview" id="preview">${templatePreview()}</div>`+sub(t('Changes apply immediately to this graph.','تغییرات بلافاصله روی این گراف اعمال می‌شوند.'));
}
function toolbar() {
  return heading(nameOf('toolbar'))+sub(t('Show and reorder editing shortcuts.','میان‌برهای ویرایش را انتخاب و مرتب کنید.'))+
    prefs.tools.map((k,i)=>`<div class="row order"><label class="tick grow"><input type="checkbox" name="tool" value="${k}" ${prefs.hidden.includes(k)?'':'checked'}>${toolLabel(k)}</label>
      ${icon('raise','up',toolLabel(k)+' · '+toolLabel('up'),k,'',i?'':'disabled')}
      ${icon('lower','down',toolLabel(k)+' · '+toolLabel('down'),k,'',i===prefs.tools.length-1?'disabled':'')}</div>`).join('');
}
function graphOptions() {
  return sub(t('Fictional graphs · Changes last until reload.','گراف‌های نمونه · تغییرات تا بارگذاری دوباره می‌مانند.'))+
    graphs.map((graph,i)=>option('switch','graph',esc(local(graph.name)),i,graph===g&&!r.closed?t('Current graph','گراف فعلی'):'',
      graph===g&&!r.closed?I('check'):I('right'))).join('')+
    btn('createGraph',I('plus')+t('New graph','گراف جدید'),'','wide subtle');
}
function graphList() {
  return heading(nameOf('graphs'))+graphOptions()+
    (r.closed?'':btn('closeGraph',t('Close current graph','بستن گراف فعلی'),'','wide'))+
    group(t('Demo states','حالت‌های نمایشی'))+
    option('loadError','history',t('Simulate opening error','شبیه‌سازی خطای باز کردن'));
}
function openGraph(i,error=false) {
  clearTimeout(loadingTimer);
  const target=graphs[i];
  show('loading',t('Opening graph','در حال باز کردن گراف'),`<div class="loading" role="status">${esc(local(target.name))}<progress></progress></div>`);
  loadingTimer=setTimeout(()=>{
    if(modal?.type!=='loading')return;
    if(error) {
      show('error',t('Couldn’t open graph','باز کردن گراف ممکن نشد'),
        `<p role="alert">${t('The local copy is unavailable. Your current graph is unchanged.','نسخهٔ محلی در دسترس نیست. گراف فعلی تغییری نکرده است.')}</p>`+
        btn('retry',t('Retry','تلاش دوباره'),i,'primary wide'));
      return;
    }
    dismiss(false);
    remember();
    g=target;prefs=g.prefs;
    g.tabs={};r=null;
    home('journal');
  },650);
}
function legacy() {
  return heading(nameOf('legacy'))+form('legacy',area('legacy',t('Studio shelves','قفسه‌های استودیو'),r.draft??local(g.legacy),'class="long"'))+
    btn('reloadNote',t('Reload saved note','بارگذاری یادداشت ذخیره‌شده'),'','wide')+
    option('go','history',nameOf('recovery'),'recovery');
}
function recovery() {
  return heading(nameOf('recovery'))+(g.draft?
    group(t('Unsent journal note','یادداشت ارسال‌نشدهٔ روزنوشت'))+
    area('draft',t('Review draft','مرور پیش‌نویس'),local(g.draft))+
    btn('restoreDraft',t('Add to today','افزودن به امروز'),'','primary wide')+
    btn('discardDraft',t('Discard draft','حذف پیش‌نویس'),'','danger wide'):
    empty(t('No pending drafts','پیش‌نویس معلقی ندارید'),'','history'));
}
const screens={journal,day:journal,pages,page:detail,search,tasks,habits,habit:habitDetail,archived:habits,
  time:timeView,history,report:history,settings,template,toolbar,graphList,legacy,recovery};

// Forms stay mounted through validation so failed submissions preserve input.
function fail(text) {
  (sheet.open?sheet:view).querySelector('.error').textContent=text;
}
const seconds=s=>Number(s.slice(0,2))*3600+Number(s.slice(3,5))*60;
document.addEventListener('submit',event=>{
  event.preventDefault();
  const el=event.target;
  const data=Object.fromEntries(new FormData(el));
  if(!el.checkValidity()||['name','title','text'].some(k=>k in data&&!data[k].trim()))
    return fail(t('Check the required fields and ranges.','فیلدهای الزامی و محدوده‌ها را بررسی کنید.'));
  switch(el.dataset.form) {
    case 'taskDate':
      checkpoint(modal.key);
      modal.b.explicit=data.when===''?null:+data.when;
      edit=null;
      break;
    case 'page': return savePage(data.title.trim(),modal.type);
    case 'capture':
      dismiss(false);
      g.capture='';
      return appendToday(data.text.trim(),!!data.todo);
    case 'record':
      if(data.from===data.to)return fail(t('Choose different times.','دو زمان متفاوت انتخاب کنید.'));
      checkpoint(modal.key);modal.b.record=[data.from,data.to];break;
    case 'habit': {
      const h=modal.h||{id:id(),record:'00000000000000',anchor:0};
      if(!modal.h)g.habits.push(h);
      if(h.days!==+data.days)h.anchor=0;
      Object.assign(h,{name:data.name.trim(),time:data.time,days:+data.days,step:+data.step});
      break;
    }
    case 'activity':
      if(g.activities.some(n=>normalize(local(n))===normalize(data.name)))return fail(t('This activity exists.','این فعالیت موجود است.'));
      g.activities.push(data.name.trim());break;
    case 'interval': {
      const start=seconds(data.from), end=data.to?seconds(data.to):null, d=+data.date,activity=+data.activity;
      if(end!==null&&end<=start||d>0||d===0&&(end??start)>now()||end===null&&d!==0)
        return fail(t('Check the day and time order. Future intervals are unavailable.','روز و ترتیب زمان‌ها را بررسی کنید. بازهٔ آینده مجاز نیست.'));
      if(end===null&&g.intervals.some(x=>x!==modal.x&&x.activity===activity&&x.end===null))
        return fail(t('This timer is already running.','این زمان‌سنج فعال است.'));
      const x=modal.x||{id:id()};
      if(!modal.x)g.intervals.push(x);
      Object.assign(x,{d,start,end,activity});break;
    }
    case 'graph':
      if(graphs.some(x=>normalize(local(x.name))===normalize(data.name)))return fail(t('This name is in use.','این نام استفاده شده است.'));
      graphs.push(blankGraph(data.name.trim()));
      return openGraph(graphs.length-1);
    case 'legacy':
      g.legacy=data.legacy;r.draft=null;
      toast(t('Note saved in this demo','یادداشت در این نسخهٔ نمایشی ذخیره شد'));break;
  }
  dismiss(false);
  if(edit)refreshEditor();else render();
});
document.addEventListener('input',event=>{
  const el=event.target,s=el.value;
  if(el.id==='editor') {
    resizeEditor(el);
    if(el.getBoundingClientRect().bottom>view.getBoundingClientRect().bottom-12)el.scrollIntoView({block:'end'});
    if(!event.isComposing)commitInput(s);
    return;
  }
  switch(el.name) {
    case 'text':if(modal?.type==='capture')g.capture=s;break;
    case 'pages':case 'search':r.q=s;$('results').innerHTML=results(el.name==='search');break;
    case 'picker':$('choices').innerHTML=pickerRows(s);break;
    case 'template':prefs.template=s;$('preview').innerHTML=templatePreview();break;
    case 'legacy':r.draft=s;break;
    case 'draft':g.draft=s;break;
  }
});
document.addEventListener('compositionend',e=>{if(e.target.id==='editor')commitInput(e.target.value);});
document.addEventListener('change',event=>{
  const el=event.target,k=el.name;
  if(sheet.open)return;
  if(Object.hasOwn(ui,k))ui[k]=el.value;
  else if(['size','symbol'].includes(k))prefs[k]=el.value;
  else if(k==='tool') {
    prefs.hidden=el.checked?prefs.hidden.filter(x=>x!==el.value):[...prefs.hidden,el.value];
    return;
  } else return;
  render();
  view.querySelector(`[name="${k}"]`)?.focus({preventScroll:true});
});

function runTool(action) {
  const {key,b,extra,tree}=edit;
  if(action==='link')return picker();
  if(extra&&action==='tasks') {
    setKind(b,task(b)?'text':'todo');refreshEditor();return;
  }
  if(extra||tree) {
    toast(t('Write something first.','ابتدا چیزی بنویسید.'));return;
  }
  switch(action) {
    case 'more':return options(key,b);
    case 'clock':return record(key,b);
    case 'tasks':
      checkpoint(key);setKind(b,task(b)?'text':'todo');refreshEditor();return;
    case 'tomorrow': {
      if(key==='@1')return;
      checkpoint(key);
      const list=blocks(key),i=list.indexOf(b),depth=b.depth;
      const moved=list.splice(i,endOf(list,i)-i);
      moved.forEach(x=>x.depth-=depth);
      createDay('@1',eligible('@1')?templateRows():[]);
      blocks('@1').push(...moved);
      finish();
      toast(t('Moved to tomorrow','به فردا منتقل شد'),'source',t('View','نمایش'),'@1:'+b.id);
      return;
    }
    default:moveBlock(key,b,action);
  }
}
function filterSheet() {
  show('filters',t('Journal settings','تنظیمات روزنوشت'),journalPrefs());
}
function changePrefs(key,value) {
  prefs[key]=value;
  if(modal?.type==='filters') {
    const y=sheet.scrollTop;
    filterSheet();sheet.scrollTop=y;
  }
  if(key==='continuous') {
    const journal=stack.findLast(x=>x.name==='journal'||x.name==='day');
    if(journal){journal.d=journal.visible??journal.d;journal.y=0;}
  }
  render(key==='continuous'&&['day','journal'].includes(r.name)?0:view.scrollTop);
}
function action(a,v) {
  const [key,bid]=v.split(':'), b=find(key,bid), m=modal;
  if(!m&&edit&&a!=='tool'&&a!=='finish'&&a!=='customize') {
    r.highlight=null;
    edit=null;
    render();
  }
  switch(a) {
    case 'dismiss':return dismiss();
    case 'back':return back();
    case 'go':dismiss(false);return go(v);
    case 'nav':
      if(v===stack[0].name) {
        if(stack.length>1){stack.splice(1);r=stack[0];display(true);}
        else if(v==='journal')reveal(0);
        else view.scrollTop=0;
      } else home(v);
      return;
    case 'source':return source(key,bid);
    case 'undo':return travel(g.undo,g.redo);
    case 'redo':return travel(g.redo,g.undo);
    case 'calendar':return calendar(v===''?r.visible:+v);
    case 'month':return calendar(+v);
    case 'pickDate':dismiss(false);return reveal(+v);
    case 'step':return reveal(r.visible+(+v));
    case 'today':return reveal(0);
    case 'filters':return filterSheet();
    case 'mode':return changePrefs('continuous',v==='continuous');
    case 'toggle':
      if(v==='include'){r.include=!r.include;return render(0);}
      return changePrefs(v,!prefs[v]);
    case 'capture':return capture(v==='todo');
    case 'add':return begin(v);
    case 'edit':return begin(key,bid);
    case 'finish':return finish();
    case 'tool':return runTool(v);
    case 'customize':finish();return go('toolbar');
    case 'options':case 'priority':return options(key,b);
    case 'check':
      checkpoint(key);b.kind=b.kind==='done'?'todo':'done';
      render();
      if(r.name==='tasks'||!prefs.completed)toast(b.kind==='done'?t('Completed','انجام شد'):t('Reopened','دوباره باز شد'),'undo',t('Undo','واگرد'));
      return;
    case 'taskDate': {
      const choices=[['',t('Conversion date','تاریخ تبدیل')],...Array.from({length:31},(_,i)=>[i-15,short(i-15)])];
      return show('taskDate',t('Task date','تاریخ کار'),form('taskDate',
        select('when',t('Display date','تاریخ نمایش'),choices,b.explicit??'')),{key,b});
    }
    case 'kind':case 'setPriority':
      checkpoint(m.key);
      if(a==='kind')setKind(m.b,v);else m.b.priority=v;
      if(r.name==='tasks')edit=null;
      break;
    case 'record':return record(key,b);
    case 'unrecord':checkpoint(m.key);delete m.b.record;break;
    case 'delete':
      dismiss(false);return removeBlock(key,b);
    case 'fold':
      g.folded[b.id]=!g.folded[b.id];edit=null;break;
    case 'child': {
      checkpoint(key);
      const next=block('',b.depth+1);
      delete g.folded[b.id];
      blocks(key).splice(blocks(key).indexOf(b)+1,0,next);
      dismiss(false);
      if(r.name==='tasks')source(key,b.id);
      return begin(key,next.id);
    }
    case 'newPage':return pageForm('newPage',r.q);
    case 'rename':return pageForm('rename',title(r.key));
    case 'pin':checkpoint();g.docs[r.key].pin=!g.docs[r.key].pin;break;
    case 'newLink':return pageForm('newLink',sheet.querySelector('input').value);
    case 'link':dismiss(false);return insertLink(v);
    case 'status':r.status=v;return render(0);
    case 'filterPriority':r.priority=v;return render(0);
    case 'habit':return go('habit',{id:+v});
    case 'editHabit':return habitForm(habitBy(v));
    case 'habitCheck':return checkHabit(habitBy(v),13);
    case 'log':return checkHabit(habitBy(r.id),+v);
    case 'archive':
      habitBy(v).archived=!habitBy(v).archived;return back();
    case 'timeTab':
      if(v==='history'&&r.name==='time')go('history');
      else if(v==='time'&&r.name==='history')back();
      return;
    case 'dailyReport':return go('report',{d:+v});
    case 'period':r.week=v==='week';break;
    case 'range':r.d=Math.min(0,r.d+(+v));break;
    case 'newActivity':return activityForm();
    case 'start':g.intervals.push({id:id(),activity:+v,d:0,start:now(),end:null});break;
    case 'stop':intervalBy(v).end=now();toast(t('Interval saved','بازه ذخیره شد'));break;
    case 'interval':return intervalForm(intervalBy(v));
    case 'deleteInterval':
      return ask(t('Delete interval?','حذف بازه؟'),activityName(intervalBy(v)),'removeInterval',v,t('Delete','حذف'));
    case 'removeInterval':g.intervals=g.intervals.filter(x=>x.id!==+v);break;
    case 'starter':prefs.template=starter();break;
    case 'raise':case 'lower': {
      const i=prefs.tools.indexOf(v),j=i+(a==='raise'?-1:1);
      [prefs.tools[i],prefs.tools[j]]=[prefs.tools[j],prefs.tools[i]];
      break;
    }
    case 'graphs':return show('graphs',nameOf('graphs'),graphOptions()+option('go','settings',t('Manage graphs','مدیریت گراف‌ها'),'graphList'));
    case 'switch':
      if(graphs[+v]===g&&!r.closed){dismiss();return;}
      return ask(t('Open graph?','گراف باز شود؟'),local(graphs[+v].name)+t(' · Your notes stay in their own graph.',' · یادداشت‌ها در گراف خود می‌مانند.'),'retry',v,t('Open','باز کردن'));
    case 'retry':return openGraph(+v);
    case 'loadError':return openGraph(graphs.indexOf(g),true);
    case 'createGraph':return show('graph',t('New graph','گراف جدید'),
      form('graph',field('name',t('Graph name','نام گراف'),'','text','required autofocus maxlength="48"'),t('Create and open','ایجاد و باز کردن')));
    case 'closeGraph':return ask(t('Close graph?','گراف بسته شود؟'),t('You can reopen it from this list.','از همین فهرست می‌توانید دوباره آن را باز کنید.'),'closeNow','',t('Close graph','بستن گراف'));
    case 'closeNow':
      dismiss(false);
      stack=[route('graphList',{closed:true})];r=stack[0];return display();
    case 'reloadNote':r.draft=null;break;
    case 'restoreDraft':
      if(!local(g.draft).trim())return;
      { const text=local(g.draft);g.draft=null;return appendToday(text,false); }
    case 'discardDraft':return ask(t('Discard draft?','حذف پیش‌نویس؟'),local(g.draft),'discardNow','',t('Discard','حذف'));
    case 'discardNow':g.draft=null;break;
  }
  dismiss(false);
  if(edit)refreshEditor();else render();
}
function saveCaret() {
  const node=$('editor');
  if(edit&&node){edit.start=node.selectionStart;edit.end=node.selectionEnd;}
}
let holdTimer,held=false,holdX=0,holdY=0;
document.addEventListener('pointerdown',e=>{
  held=false;
  if(e.target.closest('[data-a="today"]')) {
    holdX=e.clientX;holdY=e.clientY;
    holdTimer=setTimeout(()=>{held=true;if(edit)finish();capture(true);},500);
  }
  if(edit&&!sheet.open) {
    saveCaret();
    if(e.target.closest('#dock button'))e.preventDefault();
  }
});
document.addEventListener('pointermove',e=>{
  if(Math.hypot(e.clientX-holdX,e.clientY-holdY)>10)clearTimeout(holdTimer);
});
for(const event of ['pointerup','pointercancel'])document.addEventListener(event,()=>clearTimeout(holdTimer));
document.addEventListener('click',event=>{
  if(event.target===sheet) {
    const rect=sheet.getBoundingClientRect();
    if(event.clientY<rect.top||event.clientX<rect.left||event.clientX>rect.right)dismiss();
    return;
  }
  const button=event.target.closest('[data-a]');
  if(!button) {
    if(edit&&!sheet.open&&!event.target.closest('#editor, #dock, .block'))finish();
    return;
  }
  if(held&&button.dataset.a==='today'&&event.detail)return;
  if(!sheet.open)saveCaret();
  const {a,v}=button.dataset;
  action(a,v||'');
  // Keep keyboard position when a setting redraws its own control.
  if(event.detail===0&&!edit&&!button.isConnected&&
     ['toggle','status','filterPriority','mode','period','raise','lower','log','habitCheck'].includes(a)) {
    const scope=sheet.open?sheet:view;
    [...scope.querySelectorAll('[data-a]')].find(el=>el.dataset.a===a&&el.dataset.v===v)?.focus({preventScroll:true});
  }
});
sheet.addEventListener('cancel',e=>{e.preventDefault();dismiss();});
// Some mobile keyboards send an editing intent without an Enter keydown.
document.addEventListener('beforeinput',e=>{
  if(e.target.id!=='editor'||e.isComposing||!e.cancelable||!edit)return;
  if(e.inputType==='insertParagraph'||(e.inputType==='insertLineBreak'&&!softBreak)) {
    e.preventDefault();saveCaret();insertSibling();
  } else if(e.inputType==='deleteContentBackward'&&!e.target.value) {
    eraseEmpty(e);
  }
});
function eraseEmpty(e) {
  if(edit.tree||edit.extra||r.name==='tasks')return;
  const list=blocks(edit.key),i=list.indexOf(edit.b);
  if(endOf(list,i)===i+1&&!edit.b.record) {
    e.preventDefault();removeBlock(edit.key,edit.b,true);
  }
}
let softBreak=false;
document.addEventListener('keyup',()=>{softBreak=false;});
document.addEventListener('keydown',e=>{
  if(e.isComposing||e.keyCode===229||sheet.open)return;
  if(e.key==='Escape'){e.preventDefault();back();return;}
  if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='k'&&!r.closed) {
    e.preventDefault();go('search');return;
  }
  if(e.target.matches('.copy')&&['Enter',' '].includes(e.key)) {
    e.preventDefault();e.target.click();return;
  }
  if(e.target.id!=='editor'||!edit)return;
  saveCaret();
  softBreak=e.key==='Enter'&&e.shiftKey;
  if(e.key==='Enter'&&!e.shiftKey){e.preventDefault();insertSibling();}
  if(e.key==='Backspace'&&!e.target.value)eraseEmpty(e);
  if(e.key==='Tab'&&e.altKey) {
    e.preventDefault();runTool(e.shiftKey?'outdent':'indent');
  }
});
view.addEventListener('scroll',updateDay,{passive:true});
// Paging takes a fresh outward gesture at the boundary. Long entries scroll normally.
let boundary;
view.addEventListener('touchstart',event=>{
  boundary=null;
  if(edit||prefs.continuous||!['journal','day'].includes(r.name)||event.touches.length!==1)return;
  const {clientX:x,clientY:y}=event.touches[0];
  boundary={x,y,top:view.scrollTop<=1,end:view.scrollHeight-view.clientHeight-view.scrollTop<2};
},{passive:true});
view.addEventListener('touchend',event=>{
  if(!boundary||edit||event.touches.length)return;
  const {clientX,clientY}=event.changedTouches[0], dy=clientY-boundary.y;
  if(Math.abs(dy)>Math.max(76,Math.abs(clientX-boundary.x)*1.5)) {
    if(dy<0&&boundary.end)reveal(r.d-1);
    else if(dy>0&&boundary.top)reveal(r.d+1);
  }
  boundary=null;
},{passive:true});
function fitViewport() {
  const vv=window.visualViewport;
  if(!vv||vv.scale!==1)return;
  root.style.setProperty('--height',vv.height+'px');
  root.style.setProperty('--top',vv.offsetTop+'px');
  if(edit&&!sheet.open)$('editor')?.scrollIntoView({block:'nearest'});
}
window.visualViewport?.addEventListener('resize',fitViewport);
window.visualViewport?.addEventListener('scroll',fitViewport);
matchMedia('(prefers-color-scheme: dark)').addEventListener('change',()=>{if(ui.theme==='system')render();});
setInterval(tick,1000);
fitViewport();
home('journal');
})();
