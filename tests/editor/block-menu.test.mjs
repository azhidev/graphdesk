import test from 'node:test';
import assert from 'node:assert/strict';
import { blockMenuPosition, blockSubmenuPosition, blockMenuShortcut } from '../../src/lib/editor/blockMenu.ts';

test('desktop menu prefers the outer structural margin, not writing text', () => {
  const anchor={left:500,right:528,top:200},menu={width:224,height:300},viewport={width:1300,height:1000};
  assert.deepEqual(blockMenuPosition(anchor,menu,viewport,false),{left:268,top:200});
  assert.deepEqual(blockMenuPosition(anchor,menu,viewport,true),{left:536,top:200});
});
test('positions clamp at all viewport edges; narrow menu is a centered bottom sheet', () => {
  for(const width of [320,420,760,761,1300]) for(const height of [360,1000]) for(const rtl of [false,true]) {
    const menu={width:Math.min(width-16,224),height:Math.min(height-16,300)};
    for(const x of [-10,0,200,width,width+200]) for(const y of [-100,0,height,height+100]) {
      const p=blockMenuPosition({left:x,right:x+28,top:y},menu,{width,height},rtl);
      assert.ok(p.left>=8&&p.top>=8&&p.left+menu.width<=width-8&&p.top+menu.height<=height-8);
      if(width<=760)assert.deepEqual(p,{left:(width-menu.width)/2,top:height-menu.height-8});
    }
  }
});
test('desktop parent clamps inside editor rather than entering either sidebar', () => {
  const menu={width:216,height:210},viewport={width:1300,height:1000};
  assert.deepEqual(blockMenuPosition({left:461,right:489,top:309,bottom:337},menu,viewport,false,{left:254,right:1300}),{left:262,top:345});
  assert.deepEqual(blockMenuPosition({left:811,right:839,top:309,bottom:337},menu,viewport,true,{left:0,right:1046}),{left:822,top:345});
});
test('task submenu flips inside editor bounds and clamps vertically in LTR/RTL', () => {
  const menu={width:216,height:150},viewport={width:1300,height:1000};
  assert.deepEqual(blockSubmenuPosition({left:262,right:478},200,menu,viewport,false,{left:254,right:1300}),{left:482,top:200});
  assert.deepEqual(blockSubmenuPosition({left:1060,right:1276},950,menu,viewport,false,{left:254,right:1300}),{left:840,top:842});
  assert.deepEqual(blockSubmenuPosition({left:8,right:224},-10,menu,viewport,true,{left:0,right:1046}),{left:228,top:8});
});
test('Ctrl/Cmd+period is isolated from composition, typing and native shortcuts', () => {
  const base={key:'.',code:'Period',ctrlKey:true,metaKey:false,altKey:false,shiftKey:false,isComposing:false};
  assert.equal(blockMenuShortcut(base),true);
  assert.equal(blockMenuShortcut({...base,ctrlKey:false,metaKey:true}),true);
  assert.equal(blockMenuShortcut({...base,key:'و'}),true,'physical shortcut works under Persian layout');
  for(const extra of [{isComposing:true},{keyCode:229},{altKey:true},{shiftKey:true},{ctrlKey:false},{key:'z',code:'KeyZ'}])
    assert.equal(blockMenuShortcut({...base,...extra}),false);
});
