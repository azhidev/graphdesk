// Browser-backed unit tests: native Unicode bidi, not a simulated Unicode parser.
import { textDirection, resolvedTextDirection } from '../../src/lib/textDirection';

export function run() {
  const checks=[];
  const host=document.createElement('div');host.style.cssText='position:fixed;inset:0 auto auto 0;width:300px;visibility:hidden';document.body.append(host);
  const samples=[
    ['English identifiers foo(bar), v2.4','ltr'],
    ['سلام دنیا','rtl'],['العربية مع English','rtl'],
    ['... (123) سلام، API(foo) نسخه ۲','rtl'],['... (۱۲۳) English + فارسی','ltr'],
    ['12345',null],['۱۲۳ ١٢٣ 123',null],['() [] -- + 12.3',null],['',null],
    ['API_name_2 / فنی','ltr'],['فارسی با English identifiers و punctuation (x)','rtl'],
    ['😀 — فارسی / English','rtl'],['e\u0301 + فارسی','ltr'],
  ];
  try {
    for(const inherited of ['ltr','rtl']) {
      host.dir=inherited;
      for(const [content,strong] of samples) for(const tag of ['button','textarea','input']) {
        const el=document.createElement(tag);Object.assign(el,textDirection());
        if(tag==='button')el.textContent=content;else el.value=content;
        host.append(el);
        const expected=strong??'ltr',actual=resolvedTextDirection(el);
        if(actual!==expected)throw Error(`${inherited}/${tag}/${JSON.stringify(content)}: ${actual} != ${expected}`);
        if((tag==='button'?el.textContent:el.value)!==content)throw Error('Direction policy rewrote content');
        checks.push(`${inherited}/${tag}: ${JSON.stringify(content)} → ${expected}`);
        for(const override of ['ltr','rtl']) {
          Object.assign(el,textDirection(override));
          if(resolvedTextDirection(el)!==override)throw Error('Explicit override ignored');
        }
        el.remove();
      }
    }
    const input=document.createElement('textarea');Object.assign(input,textDirection());host.append(input);
    for(const [content,expected] of [['English','ltr'],['فارسی','rtl'],['... العربية','rtl'],['123 English','ltr']]){
      input.value=content;if(resolvedTextDirection(input)!==expected)throw Error('Auto did not follow changed native input');
    }
    checks.push('Native auto follows input value changes; no UI-language inference');
    return checks;
  } finally {host.remove();}
}
