// Compiled production App/editor/controller + in-memory IPC fixtures only.
// No HTML prototype imports, real graphs, disk storage or Fedora acceptance.
import { mount, tick } from 'svelte';
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import App from '../../src/App.svelte';
import { preferences } from '../../src/lib/preferences';
import { calendarFields } from '../../src/lib/dates';
import '../../src/foundation.css';

const journal = { id:'journal', title:'2026-11-13', journal_date:'2026-11-13' };
const dense = { id:'dense', title:'Dense writing notes', journal_date:null };
const target = { id:'target', title:'Small observations', journal_date:null };
const entries=['A','B'].map(graph_id=>({graph_id,path:`/synthetic-write-p1/${graph_id}.sqlite3`}));
const registry={remember:true,reopen:true,entries,warning:false};
const journalText=[
  ['Leave room for the useful thought, before opening the inbox. Writing should remain the center of this page.',null],
  ['A walk before work. Light on the pavement; the bakery just opening.\nA multiline note keeps its own rhythm without becoming a form.',null],
  ['Carry this into [[Small observations]]: attention before organization.','j1'],
  ['یک فکر کوچک: متن فارسی با English words و عدد ۱۲۳.\nKeep the original text and native selection.','j2'],
  ['Send Mina the two paragraphs from yesterday.','j1','todo'],
  ['Evening note / یادداشت عصر\nامروز میان نوشتن و مرتب‌کردن، نوشتن را انتخاب کردم.',null],
  ['A short line with a final newline.\n',null],
  ['',null],
];
const makeBlocks=(rows,page_id,prefix)=>rows.map(([content,parent_id,task_status],position)=>({id:`${prefix}${position}`,page_id,parent_id,position,content,task_status:task_status??null}));
const denseRows=Array.from({length:30},(_,i)=>[
  ['Writing surface · implementation notes','Keep native input and selection ownership in the block.','Focus must not change the width, line height or wrapping.','یک یادداشت فنی: API و English باید خوانا بمانند.','Review [[Small observations]] before adding more chrome.','Pending is not an acknowledgement.'][i%6],
  i%6===0?null:`d${i-i%6+(i%6>2?1:0)}`,i%6===4?'todo':null,
]);
const stores=new Map(entries.map(({graph_id})=>[graph_id,new Map([
  [journal.id,makeBlocks(journalText,journal.id,'j').map(b=>graph_id==='B'?{...b,content:`B only · ${b.content}`}:b)],
  [dense.id,makeBlocks(denseRows,dense.id,'d')],
  [target.id,makeBlocks([['A linked page, not a different editor.',null]],target.id,'t')],
])]));
const undo=new Map(),redo=new Map(),revisions=new Map();
let graph='A', release=null, reject=null;
const fixture=window.writeP1=window.polish={ready:false,error:null,calls:[],hold:false,fail:false,failRecovery:false,snapshots:[],release:()=>{const fn=release;release=null;fn?.();},reject:()=>{const fn=reject;reject=null;fn?.(Error('WRITE-P1 synthetic save failure'));}};
Object.defineProperty(fixture,'pending',{get:()=>release!==null});
const copy=value=>structuredClone(value);
const key=(session,pageId)=>`${session}:${pageId}`;
const rows=(session,pageId)=>stores.get(session).get(pageId);
const revision=(session,id)=>revisions.get(`${session}:${id}`)??0;
const outline=(session,pageId)=>({blocks:copy(rows(session,pageId)),can_undo:!!undo.get(key(session,pageId))?.length,can_redo:!!redo.get(key(session,pageId))?.length,revisions:Object.fromEntries(rows(session,pageId).map(b=>[b.id,revision(session,b.id)]))});
function result(session,pageId,focus_id,removed=[]){return {...outline(session,pageId),changed:copy(rows(session,pageId)),removed,focus_id};}
function subtree(blocks,id){
  const ids=new Set([id]);let previous=0;
  while(previous!==ids.size){previous=ids.size;for(const b of blocks)if(ids.has(b.parent_id))ids.add(b.id);}
  return ids;
}
function apply(args){
  const {session,pageId,action,group}=args, k=key(session,pageId), blocks=rows(session,pageId), old=blocks.find(b=>b.id===action.id);
  const before=copy(blocks);
  if(action.kind==='save_text'){
    if(old.content!==action.expected||revision(session,old.id)!==action.revision)throw Error('fixture revision conflict');
    old.content=action.content;revisions.set(`${session}:${old.id}`,action.revision+1);
  } else if(action.kind==='task'){if(old.task_status!==action.expected)throw Error('fixture task conflict');old.task_status=action.status;}
  else if(action.kind==='split'){
    const child={...old,id:'split-block',position:old.position+.5,content:old.content.slice(action.end)};
    old.content=old.content.slice(0,action.start);blocks.push(child);
  } else if(action.kind==='indent')old.parent_id=blocks.filter(b=>b.parent_id===old.parent_id&&b.position<old.position).at(-1)?.id??null;
  else if(action.kind==='outdent')old.parent_id=blocks.find(b=>b.id===old.parent_id)?.parent_id??null;
  else if(action.kind==='reorder'){
    const siblings=blocks.filter(b=>b.parent_id===old.parent_id).sort((a,b)=>a.position-b.position),i=siblings.indexOf(old),neighbor=siblings[i+action.direction];
    if(!neighbor)throw Error('fixture reorder boundary');
    [old.position,neighbor.position]=[neighbor.position,old.position];
  } else if(action.kind==='delete'){
    if(action.token!==`delete:${session}:${pageId}:${action.id}`)throw Error('fixture deletion token mismatch');
    const ids=subtree(blocks,action.id);stores.get(session).set(pageId,blocks.filter(b=>!ids.has(b.id)));
  }
  else throw Error('Unexpected fixture edit '+action.kind);
  const stack=undo.get(k)??[];
  if(!group||stack.at(-1)?.group!==group)stack.push({blocks:before,group});
  undo.set(k,stack);redo.set(k,[]);
  return result(session,pageId,action.kind==='split'?'split-block':action.kind==='delete'?rows(session,pageId)[0]?.id??null:old.id,
    action.kind==='delete'?before.filter(b=>!rows(session,pageId).some(v=>v.id===b.id)).map(b=>b.id):[]);
}
mockWindows('main'); window.isTauri=true;
mockIPC((cmd,args)=>{
  fixture.calls.push({cmd,args:copy(args)});
  switch(cmd){
    case 'preferences_load':return {preferences:{language:'en',calendar:'gregorian',theme:'light',search_mode:'original',habit_timezone:null},warning:false};
    case 'preferences_save':return null;
    case 'graph_first_run':return {fresh:true,demo:entries[0],registry,warning:false};
    case 'graph_prepare':return {...entries.find(e=>e.path===args.path),ticket:entries.find(e=>e.path===args.path).graph_id};
    case 'graph_activate':graph=args.ticket;return {...entries.find(e=>e.graph_id===graph),token:graph,pages:[journal,dense,target]};
    case 'graph_registry_record':return registry;
    case 'extension_state':return {graph_id:graph,extensions:[]};
    case 'editor_journal':case 'editor_find_journal':return !fixture.realDates||args.date===journal.journal_date?journal:null;
    case 'editor_rename_page':{const page=[journal,dense,target].find(p=>p.id===args.pageId);page.title=args.title;return copy(page);}
    case 'editor_page':if(fixture.failRead)throw Error('Fixture read unavailable');return outline(args.session,args.pageId);
    case 'editor_links':return {references:rows(args.session,args.pageId).filter(b=>b.content.includes('[[Small observations]]')).map(b=>({source_block_id:b.id,title_key:'small observations',label:'Small observations',target_page_id:target.id,target_title:target.title})),backlinks:[]};
    case 'editor_apply':if(fixture.fail)throw Error('WRITE-P1 synthetic save failure');
      if(fixture.hold)return new Promise((resolve,rejecter)=>{release=()=>resolve(apply(args));reject=rejecter;});
      return apply(args);
    case 'editor_prepare_delete':{
      const count=subtree(rows(args.session,args.pageId),args.id).size;
      return {token:`delete:${args.session}:${args.pageId}:${args.id}`,count,requires_confirmation:count>1};
    }
    case 'editor_history':{
      const k=key(args.session,args.pageId),from=(args.redo?redo:undo).get(k)??[],to=(args.redo?undo:redo).get(k)??[];
      const state=from.pop();if(!state)throw Error('fixture history exhausted');
      const previous=rows(args.session,args.pageId);to.push({blocks:copy(previous),group:null});(args.redo?undo:redo).set(k,to);
      stores.get(args.session).set(args.pageId,state.blocks);
      return result(args.session,args.pageId,state.blocks[0].id,previous.filter(b=>!state.blocks.some(v=>v.id===b.id)).map(b=>b.id));
    }
    case 'recovery_inventory':return fixture.snapshots.length;
    case 'recovery_list':return copy(fixture.snapshots.filter(d=>d.graph_id===args.session));
    case 'recovery_notes':case 'editor_tasks':case 'editor_search':return [];
    case 'recovery_put':if(fixture.failRecovery)throw Error('fixture recovery unavailable');return {id:'captured',graph_id:args.session,page_id:args.pageId,block_id:args.blockId,base:args.base,content:args.content,revision:args.revision,updated_at:1};
    case 'recovery_clear':if(fixture.failCleanup)throw Error('fixture cleanup unavailable');fixture.snapshots=fixture.snapshots.filter(d=>!(d.graph_id===args.session&&d.block_id===args.blockId&&d.generation!=null&&d.generation<=args.generation));return null;
    case 'recovery_remove':{
      fixture.snapshots=fixture.snapshots.filter(d=>!(d.graph_id===args.session&&d.block_id===args.blockId&&args.ids.includes(d.id)));return null;
    }
    default:if(cmd.startsWith('plugin:'))return null;throw Error('Unexpected fixture IPC '+cmd);
  }
},{shouldMockEvents:true});
fixture.appearance=(language,theme,calendar='gregorian')=>preferences.update(p=>({...p,language,theme,calendar}));
fixture.stored=(session='A',pageId='journal')=>copy(rows(session,pageId));
fixture.fields=calendarFields;
fixture.externalEdit=(id,content)=>{const block=rows('A','target').find(b=>b.id===id);block.content=content;revisions.set(`A:${id}`,revision('A',id)+1);};
fixture.seedRecovery=()=>fixture.snapshots.push({id:'older-copy',graph_id:'A',page_id:'journal',block_id:'j0',base:'Older base',revision:0,content:'Older retained recovery text · نسخهٔ قبلی',updated_at:Math.floor(Date.now()/1000)});
window.addEventListener('error',event=>fixture.error=event.message);
window.addEventListener('unhandledrejection',event=>fixture.error=String(event.reason));
if (location.pathname === '/__recovery-components') {
  const content='this is test for recovery mode'; rows('A','journal')[0].content=content;
  fixture.snapshots=['this is','this is test','this','this is test for recovery',content].map((value,i)=>({id:`copy-${i}`,graph_id:'A',page_id:'journal',block_id:'j0',base:content,revision:0,content:value,updated_at:Math.floor(Date.now()/1000)-i}));
}
mount(App,{target:document.body});
for(let n=0;n<250;n++){await tick();if(document.querySelectorAll('.block-row').length===8){fixture.ready=true;break;}await new Promise(resolve=>setTimeout(resolve,20));}
if(!fixture.ready)fixture.error='WRITE-P1 full App initialization timeout';
