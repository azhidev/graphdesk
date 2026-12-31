# GraphDesk agent instructions

Follow [CONTRIBUTING.md](CONTRIBUTING.md) for project conventions and
[docs/testing.md](docs/testing.md) for verification boundaries.

## Task completion and documentation synchronization

After **every task**, reconcile the relevant roadmap, existing TODO lists,
task registries, milestone status, dependencies and acceptance criteria with
the implementation. Record actual validation scope/results and outstanding
limitations, preserving history. Distinguish planned, in progress, implemented,
automatically verified, manually verified and completed; never close a task
with required checks outstanding. Update affected user and architecture docs.
Keep [the Android roadmap](docs/android/roadmap.md) authoritative for Android;
link rather than duplicate trackers. Include these updates with implementation
in the same commit when practical and authorized. This grants no Git approval.

## Human/manual acceptance workflow

- Consult [the canonical registry](docs/manual-acceptance.md) before requesting
  manual testing. Keep status there; link detailed procedures rather than copying
  status tables into other documents.
- Select relevant outstanding checks by change impact, severity, dependencies and
  available environment: data safety/blocking regressions first, affected core
  workflows next, presentation refinements last. Do not make everything top priority.
- Request a small numbered batch, normally 1–3 stable test IDs, with setup,
  actions, expected results and safety constraints. Mark only actually requested
  IDs **Awaiting feedback** and record the requested revision/environment/scope.
- After explicit owner feedback, append results/evidence and update those IDs.
  Map “all good” only to a clearly identified requested batch; clarify ambiguous
  or partial feedback instead of inferring passes.
- Never equate synthetic/automated success with native/manual acceptance. Keep
  deterministic checks automated; identify scriptable host checks separately.
- Do not repeat passed checks without a concrete impact-based reason. Mark
  affected checks **Retest required**, explaining the change/dependency; do not
  invalidate unrelated acceptance. A documentation-only revision is not itself
  a reason to retest an unchanged binary.
- Preserve previous results, source/build, environment, dates and evidence when
  recording failures, retests or new tested revisions. Never overwrite history
  with the latest status or turn a recommendation into a pending request.
