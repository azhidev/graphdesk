// One disposable source copy and unchanged caches for every stage. Only YAML
// changes after setup; expected query/controller behavior is independent of the
// production configuration readers and generated constants.
import test from 'node:test';
import assert from 'node:assert/strict';
import { cp, mkdir, mkdtemp, readFile, readdir, writeFile, symlink, rm } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { resolve } from 'node:path';

test('same-copy YAML rebuilds defaults → nondefault → invalid → defaults without cleaning', { timeout: 240000 }, async t => {
  await mkdir('test-artifacts', { recursive:true });
  const root = await mkdtemp(resolve('test-artifacts/advanced-incremental-'));
  const target = resolve(root,'target');
  let passed = false;
  const run = (command, args, timeout = 30000) => spawnSync(command,args,{
    cwd:root,encoding:'utf8',timeout,
    env:{ ...process.env,RUSTUP_AUTO_INSTALL:'0',RUSTUP_TOOLCHAIN:'1.99.1',CARGO_TARGET_DIR:target },
  });
  const succeeded = result => assert.equal(result.status,0,`${result.error ?? ''}\n${result.stdout}\n${result.stderr}`);
  const rejectedConfig = result => {
    assert.equal(result.error,undefined);
    assert.ok(result.status !== null && result.status !== 0);
    assert.match(result.stdout + result.stderr,/config\/advanced.yml/);
  };
  try {
    for (const path of ['Cargo.toml','Cargo.lock','rust-toolchain.toml','package.json','index.html','vite.config.ts','svelte.config.js','tsconfig.json','config','src','crates/graph-core','src-tauri']) {
      await cp(path,resolve(root,path),{ recursive:true,filter:p => !p.includes('/gen/') });
    }
    // Reuse installed dependencies, but keep Vite's .vite/.vite-temp caches
    // private to this copy. No install or cache/output cleaning between stages.
    await mkdir(resolve(root,'node_modules'));
    for (const name of await readdir('node_modules')) if (!name.startsWith('.vite')) {
      await symlink(resolve('node_modules',name),resolve(root,'node_modules',name));
    }
    const defaults = await readFile(resolve(root,'config/advanced.yml'),'utf8');
    await writeFile(resolve(root,'crates/graph-core/examples/advanced_incremental.rs'),`
use graph_core::{Graph, habits::*};
use uuid::Uuid;
fn main() {
    let args: Vec<usize> = std::env::args().skip(1).map(|s| s.parse().unwrap()).collect();
    let (candidates, results) = (args[0], args[1]);
    let mut graph = Graph::in_memory().unwrap();
    graph.extension_configure("graphdesk.habits", true).unwrap();
    for i in 1..=120 {
        graph.habit_create(HabitCreate { id: Uuid::from_u128(i), definition: HabitDefinition {
            name: format!("H{i}"), kind: HabitKind::Negative, schedule: None, archived: false, native_notifications: false,
            due_clock: None, negative_timezone: None
        }}).unwrap();
    }
    let all = graph.habit_query(HabitFilter::All,None,100,100).unwrap();
    assert_eq!(all.habits.len(),results); assert_eq!(all.after,Some(Uuid::from_u128(results as u128)));
    let next = graph.habit_query(HabitFilter::All,all.after,100,100).unwrap();
    assert_eq!(next.habits[0].id,Uuid::from_u128(results as u128 + 1));
    let empty = graph.habit_query(HabitFilter::Archived,None,100,100).unwrap();
    assert_eq!(empty.examined,candidates); assert_eq!(empty.after,Some(Uuid::from_u128(candidates as u128))); assert!(!empty.exhausted);
    assert!(graph.habit_query(HabitFilter::All,None,101,100).is_err());
    println!("compiled Rust: candidates={candidates}, results={results}");
}
`);
    // Fresh process per supported frontend build/SSR check: no test-only module
    // cache busting, overrides or replacement of the production Vite plugin.
    const controllerCheck = `
import assert from 'node:assert/strict';
import { createServer } from 'vite';
const [candidates,requests,results] = JSON.parse(process.argv[1]);
const vite = await createServer({ server:{ middlewareMode:true,hmr:false,watch:null },logLevel:'error' });
try {
  const { queryConfig } = await vite.ssrLoadModule('#habits-query-config');
  assert.deepEqual(queryConfig,{ candidates_per_request:candidates,auto_scan_requests:requests,results_per_page:results });
  const { HabitsController } = await vite.ssrLoadModule('/src/lib/habits/controller.ts');
  const calls = [];
  const model = new HabitsController({ request:async r => {
    calls.push(r);
    return { type:'page',data:{ habits:[],statuses:[],after:String(calls.length).padStart(3,'0'),exhausted:false,examined:candidates } };
  } });
  await model.load(); assert.equal(calls.length,requests);
  assert.deepEqual(calls.map(r => r.limit),Array(requests).fill(results)); assert.equal(model.more,true);
  console.log('frontend controller: ' + JSON.stringify({ candidates,requests,results }));
} finally { await vite.close(); }
`;
    const cargoArgs = ['build','--locked','-p','graph-core','--example','advanced_incremental'];
    const frontendArgs = ['run','build','--','--emptyOutDir','false'];
    async function validStage(label, expected) {
      succeeded(run('cargo',cargoArgs,150000)); // Standalone Cargo before frontend generation.
      const rust = run(resolve(target,'debug/examples/advanced_incremental'),[String(expected[0]),String(expected[2])]);
      succeeded(rust);
      succeeded(run('npm',frontendArgs));
      const controller = run(process.execPath,['--input-type=module','-e',controllerCheck,JSON.stringify(expected)]);
      succeeded(controller);
      const index = await readFile(resolve(root,'dist/index.html'),'utf8');
      const scripts = [...index.matchAll(/src="([^"]+\.js)"/g)];
      assert.ok(scripts.length);
      for (const [,path] of scripts) {
        const code = await readFile(resolve(root,'dist',path.replace(/^\//,'')),'utf8');
        assert.doesNotMatch(code,/readFileSync|node:fs|advanced\.yml/);
        // Check the currently referenced production bundle, not stale files
        // retained in dist by --emptyOutDir false.
        assert.match(code,new RegExp('candidates_per_request:' + expected[0] + ',auto_scan_requests:' + expected[1] + ',results_per_page:' + expected[2]));
      }
      t.diagnostic(`${label} PASS: ${rust.stdout.trim()}; ${controller.stdout.trim()}`);
    }
    await validStage('A default',[90,3,30]);
    await writeFile(resolve(root,'config/advanced.yml'),'habits:\n  query:\n    candidates_per_request: 60\n    auto_scan_requests: 2\n    results_per_page: 20\n');
    t.diagnostic('B PASS: changed only config/advanced.yml to 60/2/20');
    await validStage('C incremental nondefault',[60,2,20]);
    await writeFile(resolve(root,'config/advanced.yml'),'habits:\n  query:\n    candidates_per_request: 0\n    auto_scan_requests: 2\n    results_per_page: 20\n');
    rejectedConfig(run('cargo',cargoArgs));
    rejectedConfig(run('npm',frontendArgs));
    t.diagnostic('D invalid PASS: normal Cargo and npm build paths rejected config/advanced.yml');
    await writeFile(resolve(root,'config/advanced.yml'),defaults);
    await validStage('E restored defaults',[90,3,30]);
    t.diagnostic('Same source copy, Cargo target and frontend cache paths reused throughout: ' + root);
    passed = true;
  } finally {
    if (passed) await rm(root,{ recursive:true,force:true });
    else t.diagnostic('Retained failing source/cache evidence: ' + root);
  }
});
