const $=q=>document.querySelector(q),all=q=>[...document.querySelectorAll(q)]
const paths={
logo:'M6 6L18 12 6 18Z M6 2a4 4 0 1 1 0 8 4 4 0 1 1 0-8 M18 8a4 4 0 1 1 0 8 4 4 0 1 1 0-8 M6 14a4 4 0 1 1 0 8 4 4 0 1 1 0-8',
outline:'M8 5h13M11 12h10M8 19h13M3 5h.5M6 12h.5M3 19h.5',compact:'M3 5h18M3 10h18M3 15h18M3 20h18',
lang:'M2 5h12M8 2v3M5 8q2 5 7 8M12 5Q10 14 2 17M12 21l5-12 5 12M14 17h6',
more:'M5 12h.1M12 12h.1M19 12h.1',filter:'M3 7h3m5 0h10M3 17h10m5 0h3M6 7a2.5 2.5 0 1 0 5 0 2.5 2.5 0 1 0-5 0M13 17a2.5 2.5 0 1 0 5 0 2.5 2.5 0 1 0-5 0',
calendar:'M6 5h12q3 0 3 3v10q0 3-3 3H6q-3 0-3-3V8q0-3 3-3M7 3v4M17 3v4M3 10h18M8 15h2',
clock:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 7v5l3 2',
box:'M6 3h12q3 0 3 3v12q0 3-3 3H6q-3 0-3-3V6q0-3 3-3Z',task:'M4 13v5q0 3 3 3h10q3 0 3-3v-6M4 13V6q0-3 3-3h9M9 10l4 4 9-10',ok:'M5 12l5 5L20 6',
plus:'M4 12h16M12 4v16',close:'M6 6l12 12M18 6L6 18',down:'M5 9l7 7 7-7',up:'M5 15l7-7 7 7',first:'M5 15l7-7 7 7M5 4h14',last:'M5 9l7 7 7-7M5 20h14',
indent:'M3 4h18M3 20h18M12 10h9M12 14h9M4 9l3 3-3 3',outdent:'M3 4h18M3 20h18M12 10h9M12 14h9M7 9l-3 3 3 3',
tomorrow:'M5 19a7 7 0 0 1 14 0M2 19h20M12 3v4M4 7l2 2M20 7l-2 2',drag:'M9 5h.1M15 5h.1M9 12h.1M15 12h.1M9 19h.1M15 19h.1',keyboard:'M4 5h16q2 0 2 2v10q0 2-2 2H4q-2 0-2-2V7q0-2 2-2M6 9h.1M10 9h.1M14 9h.1M18 9h.1M6 12h.1M10 12h.1M14 12h.1M18 12h.1M8 15h8',undo:'M8 4L3 9l5 5M3 9h12a5 5 0 0 1 0 10h-4'}
function icon(i){if(!i)return '';return `<svg aria-hidden="true" viewBox="0 0 24 24" fill="${i==='logo'?'currentColor':'none'}" stroke="currentColor" stroke-width="${['more','drag'].includes(i)?3.3:1.9}" stroke-linecap="round" stroke-linejoin="round"><path d="${paths[i]}"/></svg>`}
function art(){
let trees=''
for(let i=0;i<41;i++){let x=160+i*7,y=102-(x-160)*.098+6*Math.sin(x/37),h=(10+16*Math.sin(i*9)**2)*(x/290)
trees+=`<path transform="translate(${x} ${y}) scale(${h/30})" d="M0 -30l-5 13h2l-5 10h3l-5 8H10L5-7h3l-5-10h2Z"/>`}
return `<svg class="art" viewBox="0 0 430 100" preserveAspectRatio="xMaxYMid slice" aria-hidden="true"><circle cx="316" cy="39" r="23" fill="#ffce80"/><path fill="#f3fbec" d="M175 32q8-5 15-3 12-19 26-2 10-2 18 5M346 19q8-6 14-4 9-14 21-1 8-2 14 5"/><path fill="#b5dfcd" d="M0 100Q85 79 175 66L239 36 265 47 278 44 322 60 383 25 430 39V100"/><path fill="#8dcab6" d="M65 100L177 56 258 72 298 55 326 58 392 36 430 52V100"/><path fill="#5caf9d" d="M80 100Q165 54 244 78T430 44V100"/><path fill="#309184" d="M106 100Q258 96 320 73T430 53V100"/><g fill="#176e65">${trees}<path d="M125 100Q360 90 430 62V100"/></g><path fill="none" stroke="#246559" stroke-width="1.6" d="M248 18q5 0 7 4 2-5 7-6M273 29q4 0 5 3 2-4 6-4M222 13q4 0 5 3 1-4 5-4"/></svg>`}
let fa=false,compact=false,hide=false,selected=new Set,fold=new Set,active=null,count=1,focusDay=null,seq=0,historyStack=[],timer
const tr=(a,b)=>fa?b:a,esc=s=>String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;')
const today=new Date(new Date().toLocaleString('en-US',{timeZone:'Asia/Tehran'}));today.setHours(12,0,0,0)
function date(d){let x=new Date(today);x.setDate(x.getDate()-d);return x}
const fmt=(d,opts)=>new Intl.DateTimeFormat(tr('en-US-u-ca-persian','fa-IR-u-ca-persian'),opts).format(date(d)).replace(' AP','')
const label=d=>d===0?tr('Today','امروز'):d===1?tr('Yesterday','دیروز'):d===-1?tr('Tomorrow','فردا'):fmt(d,{weekday:'long'})
function make(en='',persian='',kids=[],done=null,time=null){return {id:++seq,en,persian,kids,done,time}}
let days={0:[
make('Mobile design review #Graphdesk','بازبینی طراحی موبایل #گراف‌دسک',[
make('Keep the date visible while scrolling','تاریخ هنگام پیمایش دیده شود'),
make('Test selection on a small screen','تست انتخاب روی صفحه کوچک',[],false),
make('Share the new icons with Nika','ارسال آیکن‌های جدید برای نیکا',[],true)]),
make('Focus session','زمان تمرکز',[make('Journal interactions','تعامل‌های ژورنال',[],null,['09:15','10:45']),make('Review notes from yesterday','مرور یادداشت‌های دیروز',[],null,['11:00','11:25'])]),
make('Afternoon plans #Personal','برنامه عصر #شخصی',[make('Pick up coffee beans','خرید دانه قهوه',[],false),make('Walk in Laleh Park before sunset','پیاده‌روی در پارک لاله قبل از غروب',[],false)]),
make('Reading notes','یادداشت‌های مطالعه',[make('The best tools get out of the way.','بهترین ابزارها مزاحم کار نمی‌شوند.',[make('Try a quieter toolbar while writing','موقع نوشتن نوار ابزار ساده‌تری را امتحان کنم')])])]}
;[['Team check-in','جلسه تیم','Agree on the December release scope','تعیین محدوده نسخه آذر','Prototype walkthrough','بررسی نمونه اولیه'],['Weekend errands','کارهای آخر هفته','Print photos for the family album','چاپ عکس برای آلبوم خانوادگی','Photo editing','ویرایش عکس'],['Website refresh','به‌روزرسانی سایت','Rewrite the contact page','بازنویسی صفحه تماس','Copy review','بازخوانی متن'],['Trip to Rasht','سفر به رشت','Reserve a room near the market','رزرو اتاق نزدیک بازار','Trip planning','برنامه‌ریزی سفر'],['Weekly review','مرور هفته','Archive old sketches','بایگانی طرح‌های قدیمی','Inbox cleanup','مرتب کردن پیام‌ها'],['Persian typography','تایپوگرافی فارسی','Compare line heights','مقایسه فاصله خطوط','Font tests','تست فونت']].forEach(([a,b,c,d,e,f],i)=>days[[1,2,4,5,6,8][i]]=[make(a,b,[make(c,d,[],i%2===0),make(e,f,[],null,['10:20','11:00'])])])
let actions=['task','outdent','indent','up','down','clock','tomorrow','first','last'],off=['first','last']
let stamp=Date.UTC(today.getFullYear(),today.getMonth(),today.getDate())/86400000,key='graphdesk-journal-v1'
function save(){try{localStorage.setItem(key,JSON.stringify({stamp,days,seq,fa,compact,hide,actions,off}))}catch{}}
try{let data=JSON.parse(localStorage.getItem(key));if(data)({days,seq,fa,compact,hide,actions,off}=data);if(data&&data.stamp!==stamp){days=Object.fromEntries(Object.entries(days).map(([k,v])=>[+k+stamp-data.stamp,v]));days[0]??=[]}}catch{}
const title=n=>fa?n.persian:n.en
function btn(a,i,t,caption='',cl=''){return `<button data-a="${a}" aria-label="${t}" title="${t}" class="${cl}">${icon(i)}${caption}</button>`}
let map,visible
function index(){map=new Map;function walk(list,d,parent=null){list.forEach(n=>{map.set(n.id,{n,list,d,parent});walk(n.kids,d,n)})}for(let d in days)walk(days[d],+d)}
const old=()=>Object.keys(days).map(Number).filter(d=>d>0&&days[d].length).sort((a,b)=>a-b)
function duration(t){let [a,b]=t.map(s=>+s.slice(0,2)*60 + +s.slice(3)),m=(b-a+1440)%1440;return (m>=60?Math.floor(m/60)+tr('h ','ساعت '):'')+(m%60||!m?m%60+tr('m','دقیقه'):'')}
function rows(list,depth=0,parentSel=false){return list.map(n=>{
if(hide&&n.done)return rows(n.kids,depth,parentSel)
visible.push(n.id)
let sel=parentSel||selected.has(n.id),level=Math.min(depth,innerWidth<500?4:9),isEdit=active===n.id
let html=esc(title(n)).replace(/#[^\s]+/g,s=>`<span class="tag ${/Personal|شخصی/.test(s)?'blue':''}">${s}</span>`)
return `<div class="row ${depth?'':'root'} ${sel?'selected':''} ${n.done?'done':''} ${isEdit?'active':''}" style="--n:${level}" data-id="${n.id}">
${Array.from({length:level},(_,i)=>`<i class="rail" style="--i:${i}"></i>`).join('')}
${btn('dot','',tr('Block options','گزینه‌های بلوک'),'','dot '+(n.kids.length?'branch ':'')+(fold.has(n.id)?'fold':''))}
${n.done!==null?btn('check',n.done?'ok':'box',tr('Toggle completion','تغییر وضعیت'),'','check'):''}
<div class="copy">${isEdit?`<textarea class="edit" aria-label="Note" rows="1" dir="auto" placeholder="${tr('Write a note…','یادداشتی بنویسید…')}">${esc(title(n))}</textarea>`:`<span class="txt" dir="auto">${html||tr('New note','یادداشت جدید')}</span>`}
${n.time?`<div class="record" data-a="time">${icon('clock')}<bdi>${n.time.join(' – ')}</bdi><span class="dur">${duration(n.time)}</span></div>`:''}</div>
${selected.size?btn('grab','drag',tr('Drag to move','برای جابه‌جایی بکشید'),'','handle'):''}</div>${fold.has(n.id)?'':rows(n.kids,depth+1,sel)}`}).join('')}
function render(){
index();visible=[];document.documentElement.dir=fa?'rtl':'ltr';document.documentElement.lang=fa?'fa':'en';document.body.classList.toggle('compact',compact)
$('header').innerHTML=`<div class="brand">${icon('logo')}Graphdesk</div><nav>${['outline','compact'].map((a,i)=>{let t=i?tr('Compact','فشرده'):tr('Outline','درختی');return btn(a,a,t,'<span class="wide">'+t+'</span>',compact===!!i?'on':'')}).join('')}</nav>${btn('lang','lang',tr('فارسی','English'))}${btn('more','more',tr('More options','بیشتر'))}`
$('.tools').innerHTML='<h1>'+tr('Journal','ژورنال')+'</h1>'+btn('today','calendar',tr('Today','امروز'),tr('Today','امروز'),'outline')+btn('calendar','down',tr('Calendar','تقویم'))+btn('filter','filter',tr('Filter','فیلتر'),hide?tr('Open','باز'):'','outline '+(hide?'on':''))
let ds=focusDay===null?[0,...old().slice(0,count-1)]:[focusDay]
$('#feed').innerHTML=ds.map(d=>{let content=rows(days[d]||[]);return `<section class="day ${d?'past':''} ${content?'':'empty'}" data-day="${d}"><div class="date"><div><b>${label(d)}</b><small>${fmt(d,{weekday:Math.abs(d)<=1?'long':undefined,day:'numeric',month:'long',year:'numeric'})}</small></div>${art()}</div><div class="list">${content||btn('add','plus',tr('Write your first note','اولین یادداشت را بنویسید'),tr('Write your first note','اولین یادداشت را بنویسید'),'previous')}</div></section>`}).join('')+(focusDay===null&&count<=old().length?btn('previous','down',tr('Previous days','روزهای قبل'),tr('Previous days','روزهای قبل'),'previous outline'):'')
bar();save()
if($('.edit')){let e=$('.edit');e.focus({preventScroll:true});e.setSelectionRange(e.value.length,e.value.length);size(e)}
}
function name(a){return ({task:tr('Toggle task','تغییر نوع کار'),up:tr('Move up','بالا'),down:tr('Move down','پایین'),first:tr('Move to top','ابتدا'),last:tr('Move to bottom','انتها'),indent:tr('Indent','تورفتگی'),outdent:tr('Outdent','کاهش تورفتگی'),clock:tr('Time record','ثبت زمان'),tomorrow:tr('Move to tomorrow','انتقال به فردا')})[a]}
function bar(){
let s=selected.size
$('footer').innerHTML='<div class="bar">'+(s?btn('cancel','close',tr('Cancel','لغو'))+'<strong>'+s+'</strong>':'')+'<div class="scroll">'+actions.filter(a=>!off.includes(a)&&(!s||a!=='clock')).map(a=>btn(a,a,name(a))).join('')+'</div><div class="sep"></div>'+btn('settings','keyboard',tr('Customize toolbar','ویرایش نوار ابزار'))+(s||active?btn('cancel','ok',tr('Done','تأیید'),'','primary'):btn('add','plus',tr('New block','بلوک جدید'),'<span class="wide">'+tr('New block','بلوک جدید')+'</span>','primary'))+'</div>'
}
function size(e){e.style.height='auto';e.style.height=e.scrollHeight+'px'}
render()

let dialog=$('dialog'),target,month=0
function sheet(t,html){dialog.innerHTML='<div class="spread"><h2>'+t+'</h2>'+btn('dismiss','close',tr('Close','بستن'))+'</div>'+html;if(!dialog.open)dialog.showModal()}
function opt(a,t,i='',on=false){return btn(a,i,t,t,'option '+(on?'on':''))}
function toast(s,undo=false){clearTimeout(timer);$('#toast').innerHTML=s+(undo?btn('undo','undo',tr('Undo','واگرد'),tr('Undo','واگرد')):'');timer=setTimeout(()=>$('#toast').innerHTML='',3500)}
function snapshot(){historyStack.push(JSON.stringify(days));if(historyStack.length>40)historyStack.shift()}
function clear(){active=null;selected.clear()}
function reveal(d){clear();focusDay=d;count=1;render();scrollTo(0,0)}
function older(scroll){if(focusDay!==null||count>old().length||active||selected.size)return;let d=old()[count-1];count+=4;render();if(scroll)scrollTo({top:document.querySelector('[data-day="'+d+'"]').offsetTop-$('header').offsetHeight,behavior:'smooth'})}
function edit(id){clear();snapshot();active=id;render();ensure()}
function ensure(){let e=$('.edit');if(!e)return;let r=e.getBoundingClientRect();if(r.bottom>innerHeight-115||r.top<160)e.scrollIntoView({block:'center'})}
function current(){return +(all('.day').filter(e=>e.getBoundingClientRect().top<170).at(-1)?.dataset.day??focusDay??0)}
function add(d=current(),task=false,time=null){
snapshot();let n=make('','',[],task?false:null,time)
if(active){let {list,n:p}=map.get(active);list.splice(list.indexOf(p)+1,0,n)}else (days[d]??=[]).push(n)
clear();active=n.id;render();ensure()
}
function ancestor(p,id){while(id){if(id===p)return true;id=map.get(id)?.parent?.id}return false}
function roots(){let ids=selected.size?[...selected]:active?[active]:[];return [...map.keys()].filter(id=>ids.includes(id)&&!ids.some(p=>p!==id&&ancestor(p,id))).map(id=>map.get(id))}
function move(list,idx,parent){
let items=roots();if(!items.length||items.some(x=>ancestor(x.n.id,parent?.id)))return false
snapshot();let offset=items.filter(x=>x.list===list&&list.indexOf(x.n)<idx).length
items.forEach(x=>x.list.splice(x.list.indexOf(x.n),1));list.splice(idx-offset,0,...items.map(x=>x.n));if(parent)fold.delete(parent.id);return true
}
function action(a){
let items=roots(),x=items[0]
if(!x){
if(a==='task')return add(current(),true)
if(a==='clock')return timeSheet(null)
if(a==='tomorrow')return reveal(-1)
return toast(tr('Tap a block to edit it first','ابتدا یک بلوک را لمس کنید'))
}
let {list,n,parent}=x,i=list.indexOf(n),last=Math.max(...items.map(e=>list.indexOf(e.n)))
if(a==='task'){snapshot();for(let x of items)x.n.done=x.n.done===null?false:null}
else if(a==='clock')return timeSheet(n.id)
else if(a==='tomorrow'){let l=days[-1]??=[];move(l,l.length);clear();toast(tr('Moved to tomorrow','به فردا منتقل شد'),true)}
else{
let ok=false
if(a==='indent'&&i){let p=list[i-1];ok=move(p.kids,p.kids.length,p)}
if(a==='outdent'&&parent){let p=map.get(parent.id);ok=move(p.list,p.list.indexOf(parent)+1,p.parent)}
if(a==='up'&&i||a==='down'&&last<list.length-1||a==='first'||a==='last')ok=move(list,({up:i-1,down:last+2,first:0,last:list.length})[a],parent)
if(!ok)return toast(tr('Already at the edge','به انتها رسیدید'))
}
render();ensure()
}
function timeSheet(id){target=id;let t=map.get(id)?.n.time||['09:00','10:00'];sheet(name('clock'),`<div class="spread"><label>${tr('Start','شروع')} <input type="time" value="${t[0]}"></label><label>${tr('End','پایان')} <input type="time" value="${t[1]}"></label></div>`+btn('saveTime','ok',tr('Save','ذخیره'),tr('Save','ذخیره'),'primary')+(map.get(id)?.n.time?btn('removeTime','close',tr('Remove','حذف'),tr('Remove','حذف')):''))}
function settings(){sheet(tr('Keyboard actions','ابزارهای صفحه‌کلید'),'<p>'+tr('Check actions to show them. Drag the grips to reorder.','ابزارهای دلخواه را انتخاب کنید و برای تغییر ترتیب دستگیره را بکشید.')+'</p>'+actions.map(a=>`<div class="flex order" data-key="${a}"><label class="flex" style="gap:10px;flex:1"><input type="checkbox" ${off.includes(a)?'':'checked'}>${icon(a)}${name(a)}</label>${btn('raise','up',name('up'))}${btn('lower','down',name('down'))}${btn('sort','drag',tr('Reorder','مرتب‌سازی'),'','handle')}</div>`).join('')+btn('dismiss','ok',tr('Done','تأیید'),tr('Done','تأیید'),'primary'))}
const dayNumber=d=>+new Intl.DateTimeFormat('en-u-ca-persian',{day:'numeric'}).format(date(d))
function calendar(start){
month=start+dayNumber(start)-1
let html='',blank=(date(month).getDay()+1)%7
for(let c of tr(['Sa','Su','Mo','Tu','We','Th','Fr'],['ش','ی','د','س','چ','پ','ج']))html+='<small>'+c+'</small>'
html+='<span></span>'.repeat(blank)
for(let i=0;i<31;i++){let d=month-i;if(i&&dayNumber(d)===1)break;html+=btn('date'+d,'',label(d),fmt(d,{day:'numeric'}),d===0?'primary':days[d]?.length?'on':'')}
sheet(tr('Calendar','تقویم'),'<div class="spread">'+btn('prevMonth','',tr('Previous','قبلی'),tr('Previous','قبلی'))+fmt(month,{month:'long',year:'numeric'})+btn('nextMonth','',tr('Next','بعدی'),tr('Next','بعدی'))+'</div><div class="tile">'+html+'</div><p>'+tr('Tinted days have entries.','روزهای رنگی یادداشت دارند.')+'</p>')}
function options(id){target=id;let n=map.get(id).n;sheet(tr('Block','بلوک'),opt('select',tr('Select blocks','انتخاب بلوک‌ها'),'task')+(n.kids.length?opt('fold',fold.has(id)?tr('Expand','باز کردن'):tr('Collapse','بستن زیرمجموعه'),fold.has(id)?'down':'up'):'')+opt('convert',name('task'),'task')+opt('record',name('clock'),'clock')+opt('child',tr('Add child','افزودن زیرمجموعه'),'indent')+opt('delete',tr('Delete block and children','حذف بلوک و فرزندان'),'close'))}
function toggle(set,id){set.has(id)?set.delete(id):set.add(id)}
function select(id){active=null;toggle(selected,id);render()}
document.addEventListener('input',e=>{
if(e.target.matches('.edit')){let n=map.get(active).n;n.en=n.persian=e.target.value;size(e.target);save()}
if(e.target.matches('.order input')){let a=e.target.closest('.order').dataset.key;off=e.target.checked?off.filter(i=>i!==a):[...off,a];bar();save()}
})
document.addEventListener('keydown',e=>{if(dialog.open)return;if(e.key==='Escape'){clear();render()}if(e.target.matches('.edit')){if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing){e.preventDefault();add()}if(e.key==='Tab'){e.preventDefault();action(e.shiftKey?'outdent':'indent')}}})
$('footer').addEventListener('pointerdown',e=>{if(active&&e.target.closest('button'))e.preventDefault()})
function reorder(a,b){let i=actions.indexOf(a);actions.splice(i,1);actions.splice(Math.max(0,b),0,a);settings();bar();save()}
document.addEventListener('click',e=>{
if(Date.now()<ignore&&e.detail){ignore=0;return}
let el=e.target.closest('[data-a]'),a=el?.dataset.a,id=+e.target.closest('.row')?.dataset.id
if(e.target===dialog)return dialog.close()
if(id&&selected.size)return select(id)
if(!a){if(id&&active!==id)return edit(id);if(!dialog.open&&!id&&active&&!e.target.closest('footer')){clear();render()}return}
if(a==='raise'||a==='lower'){let k=el.closest('.order').dataset.key;return reorder(k,actions.indexOf(k)+(a==='raise'?-1:1))}
if(a==='sort')return
if(dialog.open)dialog.close()
let x=map.get(target)
if(actions.includes(a))return action(a)
if(a.startsWith('date'))return reveal(+a.slice(4)||null)
switch(a){
case 'dismiss':return
case 'compact':case 'outline':compact=a==='compact';break
case 'lang':fa=!fa;break
case 'today':return reveal(null)
case 'calendar':return calendar(current())
case 'prevMonth':return calendar(month+1)
case 'nextMonth':return calendar(month-32)
case 'filter':return sheet(tr('Task visibility','نمایش کارها'),opt('show',tr('Show completed tasks','نمایش کارهای انجام‌شده'),!hide?'ok':'',!hide)+opt('hide',tr('Hide completed tasks','پنهان کردن کارهای انجام‌شده'),hide?'ok':'',hide))
case 'show':case 'hide':hide=a==='hide';clear();break
case 'more':return sheet('Graphdesk',opt('settings',tr('Customize toolbar','ویرایش نوار ابزار'),'keyboard')+opt('guide',tr('Gesture guide','راهنمای حرکات'),'outline')+opt('undo',tr('Undo last change','واگرد'),'undo')+opt('reset',tr('Reset sample journal','بازنشانی ژورنال نمونه')))
case 'guide':return sheet(tr('Gesture guide','راهنمای حرکات'),'<p>'+tr('Tap text to edit. Tap a dot for block options. Hold text to select, then tap other blocks. Drag a grip to move the group. Shift sideways while dragging to change depth.','برای ویرایش روی متن بزنید. نقطه، منوی بلوک را باز می‌کند. متن را نگه دارید و بقیه بلوک‌ها را انتخاب کنید. با دستگیره گروه را جابه‌جا کنید و با حرکت افقی عمق را تغییر دهید.')+'</p><p>'+tr('Swipe up at the end for older days. Use the calendar to open an empty date. Changes stay in this browser.','در انتهای صفحه به بالا بکشید تا روزهای قبل ظاهر شوند. تغییرات در همین مرورگر ذخیره می‌شوند.')+'</p>')
case 'reset':return sheet(tr('Discard local changes?','تغییرات پاک شوند؟'),opt('confirm',tr('Restore sample data','بازنشانی داده‌ها'),'undo'))
case 'confirm':localStorage.removeItem(key);return location.reload()
case 'undo':if(!historyStack.length)return toast(tr('Nothing to undo','تغییری ثبت نشده'));days=JSON.parse(historyStack.pop());$('#toast').innerHTML='';clear();break
case 'previous':clear();return older(true)
case 'add':return add(el.closest('.day')?+el.closest('.day').dataset.day:current())
case 'dot':return options(id)
case 'time':case 'record':return timeSheet(id||target)
case 'saveTime':case 'removeTime':{let t=all('dialog input').map(i=>i.value);if(a==='saveTime'&&(!t[0]||!t[1]||t[0]===t[1]))return timeSheet(target)
if(!x)return add(current(),false,t);snapshot();x.n.time=a==='removeTime'?null:t;break}
case 'check':snapshot();let n=map.get(id).n;n.done=!n.done;if(hide&&n.done){clear();toast(tr('Completed','انجام شد'),true)}break
case 'convert':snapshot();x.n.done=x.n.done===null?false:null;break
case 'delete':snapshot();x.list.splice(x.list.indexOf(x.n),1);clear();toast(tr('Deleted','حذف شد'),true);break
case 'child':snapshot();let c=make();x.n.kids.push(c);fold.delete(target);clear();active=c.id;render();return ensure()
case 'fold':clear();toggle(fold,target);break
case 'select':return select(target)
case 'cancel':clear();break
case 'settings':return settings()
}
render()
})
let g,ignore=0,frame
function stop(){if(!g)return;clearTimeout(g.timer);cancelAnimationFrame(frame);g.ghost?.remove();document.body.classList.remove('dragging');all('.before,.after').forEach(e=>e.classList.remove('before','after'));g=null}
function drag(){
if(!g||!g.ghost)return
let {x,y,startX,id}=g,ghost=g.ghost
ghost.style.left=Math.max(8,Math.min(innerWidth-ghost.offsetWidth-8,x-65))+'px';ghost.style.top=y-65+'px'
let dy=y<130?-10:y>innerHeight-105?10:0
if(dy)scrollBy(0,dy)
let rows=all('.row'),best=Infinity,r
for(let row of rows){let rect=row.getBoundingClientRect(),dist=Math.abs(rect.top+rect.height/2-y);if(dist<best){best=dist;r=row}}
if(r){
let t=map.get(+r.dataset.id),rect=r.getBoundingClientRect(),after=y>rect.top+rect.height/2,dx=(x-startX)*(fa?-1:1),level=+r.style.getPropertyValue('--n')
let idx=t.list.indexOf(t.n)+Number(after),list=t.list,parent=t.parent
if(dx>30){list=t.n.kids;parent=t.n;idx=0;level++;after=true}
else if(dx< -30&&parent){let p=map.get(parent.id);list=p.list;idx=list.indexOf(parent)+Number(after);parent=p.parent;level--}
else if(after&&t.n.kids.length&&!fold.has(t.n.id)){list=t.n.kids;parent=t.n;idx=0;level++}
g.drop={idx,list,parent}
if(g.last!==r||g.after!==after){g.last?.classList.remove('before','after');r.classList.add(after?'after':'before');g.last=r;g.after=after}
r.style.setProperty('--inset','calc(12px + var(--step) * '+level+')')
}
if(dy)frame=requestAnimationFrame(drag)
}
document.addEventListener('pointerdown',e=>{
if(!e.isPrimary||e.button!==0||e.target.closest('textarea'))return
stop()
let r=e.target.closest('.row'),id=+r?.dataset.id,h=e.target.closest('.handle'),order=e.target.closest('.order')
g={startX:e.clientX,x:e.clientX,y:e.clientY,startY:e.clientY,id}
if(h){e.preventDefault();document.body.classList.add('dragging')
if(order){g.key=order.dataset.key;h.setPointerCapture(e.pointerId);return}
if(!selected.has(id)&&!roots().some(x=>ancestor(x.n.id,id)))selected.add(id)
let ghost=document.createElement('div');g.ghost=ghost;ghost.className='ghost';ghost.textContent=roots().length+' · '+title(roots()[0].n);document.body.append(ghost);h.setPointerCapture(e.pointerId);drag();return}
if(r&&!e.target.closest('.check'))g.timer=setTimeout(()=>{g.held=true;if(e.target.closest('.dot'))options(id);else select(id)},420)
})
document.addEventListener('pointermove',e=>{
if(!g)return
g.x=e.clientX;g.y=e.clientY
if(Math.hypot(g.x-g.startX,g.y-g.startY)>8)clearTimeout(g.timer)
if(g.ghost){cancelAnimationFrame(frame);frame=requestAnimationFrame(drag)}
if(g.key){let o=document.elementFromPoint(g.x,g.y)?.closest('.order');all('.order').forEach(el=>el.classList.toggle('on',el===o));if(o)g.dest=actions.indexOf(o.dataset.key)}
})
document.addEventListener('pointerup',e=>{
if(!g)return
if(g.ghost){cancelAnimationFrame(frame);g.x=e.clientX;g.y=e.clientY;drag()}
let {drop,key,dest,held}=g
if(held||key||g.ghost)ignore=Date.now()+100
stop()
if(key)return reorder(key,dest??actions.indexOf(key))
if(drop){if(move(drop.list,drop.idx,drop.parent)){clear();toast(tr('Blocks moved','منتقل شد'),true)}else toast(tr('Cannot move inside selection','انتقال به زیرمجموعه ممکن نیست'));render()}
})
document.addEventListener('pointercancel',stop)
document.addEventListener('contextmenu',e=>{if(e.target.closest('.row')&&!e.target.closest('textarea'))e.preventDefault()})
let startY,bottom=()=>scrollY+innerHeight>=document.documentElement.scrollHeight-4
document.addEventListener('touchstart',e=>{startY=e.touches[0].clientY},{passive:true})
document.addEventListener('touchmove',e=>{if(!dialog.open&&!g?.ghost&&bottom()&&startY-e.touches[0].clientY>35){startY=-1;older(false)}},{passive:true})
window.addEventListener('resize',ensure)
if(window.visualViewport)visualViewport.addEventListener('resize',()=>{let h=Math.max(0,innerHeight-visualViewport.height-visualViewport.offsetTop);$('footer').style.bottom=h+'px';if(active&&h)$('.edit')?.scrollIntoView({block:'center'})})

