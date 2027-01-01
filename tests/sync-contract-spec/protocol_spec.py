"""Synthetic executable contract checks; NOT production GraphDesk, crypto or relay."""
import json
import sqlite3
from contextlib import contextmanager
from dataclasses import dataclass

@dataclass(frozen=True)
class Change:
    graph: str
    event_id: str
    device: str
    entity: str
    parents: tuple[str, ...]
    kind: str
    value: str | None

    def wire(self):
        if not all(isinstance(x, str) and x for x in (self.graph, self.event_id, self.device, self.entity)):
            raise ValueError("identity")
        if self.parents != tuple(sorted(set(self.parents))) or self.event_id in self.parents:
            raise ValueError("parents")
        if self.kind not in ("write", "delete") or (self.kind == "write" and not isinstance(self.value, str)) or (self.kind == "delete" and self.value is not None):
            raise ValueError("payload")
        return json.dumps({"graph": self.graph, "id": self.event_id, "device": self.device, "entity": self.entity,
                           "parents": list(self.parents), "kind": self.kind, "value": self.value},
                          ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")

    @staticmethod
    def from_wire(wire):
        x = json.loads(wire)
        e = Change(x["graph"], x["id"], x["device"], x["entity"], tuple(x["parents"]), x["kind"], x["value"])
        if e.wire() != wire:
            raise ValueError("noncanonical test envelope")
        return e

@contextmanager
def immediate(db):
    db.execute("BEGIN IMMEDIATE")
    try:
        yield
        db.commit()
    except BaseException:
        db.rollback()
        raise

class Replica:
    def __init__(self, path, graph, device):
        self.graph, self.device = graph, device
        self.db = sqlite3.connect(path, isolation_level=None)
        self.db.executescript("""
            PRAGMA foreign_keys=ON;
            CREATE TABLE IF NOT EXISTS identity(graph TEXT NOT NULL, device TEXT NOT NULL, singleton INTEGER PRIMARY KEY CHECK(singleton=1));
            CREATE TABLE IF NOT EXISTS events(id TEXT PRIMARY KEY, entity TEXT NOT NULL, wire BLOB NOT NULL,
                state TEXT NOT NULL CHECK(state IN ('pending','applied','invalid')));
            CREATE TABLE IF NOT EXISTS outbox(id TEXT PRIMARY KEY REFERENCES events(id));
        """)
        identity = self.db.execute("SELECT graph,device FROM identity WHERE singleton=1").fetchone()
        if identity is None:
            self.db.execute("INSERT INTO identity VALUES(?,?,1)", (graph,device))
        elif identity != (graph,device):
            self.db.close()
            raise ValueError("replica identity mismatch")

    def close(self):
        self.db.close()

    def heads(self, entity):
        events = {x[0]: Change.from_wire(x[1]) for x in self.db.execute(
            "SELECT id,wire FROM events WHERE entity=? AND state='applied'", (entity,))}
        superseded = {p for e in events.values() for p in e.parents}
        return {i: (e.kind,e.value) for i,e in sorted(events.items()) if i not in superseded}

    def state(self, event_id):
        row = self.db.execute("SELECT state FROM events WHERE id=?", (event_id,)).fetchone()
        return row[0] if row else None

    def _insert(self, e):
        wire = e.wire()
        if e.graph != self.graph:
            raise ValueError("wrong graph")
        row = self.db.execute("SELECT wire FROM events WHERE id=?", (e.event_id,)).fetchone()
        if row:
            if row[0] != wire:
                raise ValueError("same ID different payload")
            return False
        self.db.execute("INSERT INTO events VALUES(?,?,?,'pending')", (e.event_id,e.entity,wire))
        return True

    def _drain_pending(self):
        # Small deterministic spec, not a production indexing strategy.
        while True:
            progress = False
            pending = list(self.db.execute("SELECT id,wire FROM events WHERE state='pending' ORDER BY id"))
            for event_id, wire in pending:
                e = Change.from_wire(wire)
                parents = [self.db.execute("SELECT entity,state FROM events WHERE id=?", (p,)).fetchone()
                           for p in e.parents]
                invalid = any(p is not None and (p[0] != e.entity or p[1] == "invalid") for p in parents)
                if invalid:
                    self.db.execute("UPDATE events SET state='invalid' WHERE id=?", (event_id,))
                    progress = True
                elif all(p is not None and p[1] == "applied" for p in parents):
                    self.db.execute("UPDATE events SET state='applied' WHERE id=?", (event_id,))
                    progress = True
            if not progress:
                return

    def receive(self, wire):
        e = Change.from_wire(wire)
        with immediate(self.db):
            self._insert(e)
            self._drain_pending()

    def local(self, event_id, entity, kind, value, expected_heads, fail_before_outbox=False):
        e = Change(self.graph,event_id,self.device,entity,tuple(sorted(expected_heads)),kind,value)
        with immediate(self.db):
            existing = self.db.execute("SELECT wire FROM events WHERE id=?", (event_id,)).fetchone()
            if existing:
                if existing[0] != e.wire():
                    raise ValueError("same ID different payload")
                return e
            if set(self.heads(entity)) != set(expected_heads):
                raise ValueError("stale head set; review again")
            self._insert(e)
            self._drain_pending()
            if self.state(event_id) != "applied":
                raise ValueError("local dependency failure")
            if fail_before_outbox:
                raise RuntimeError("simulated interruption before outbox insert")
            self.db.execute("INSERT INTO outbox VALUES(?)", (event_id,))
        return e

    def pending_uploads(self):
        return list(self.db.execute("SELECT id,wire FROM outbox JOIN events USING(id) ORDER BY id"))

    def acknowledge(self, event_id, exact_wire):
        with immediate(self.db):
            row = self.db.execute("SELECT wire FROM events WHERE id=?", (event_id,)).fetchone()
            if row is None or row[0] != exact_wire:
                raise ValueError("unexpected receipt identity")
            self.db.execute("DELETE FROM outbox WHERE id=?", (event_id,))

class FakeRelay:
    """Stores exact bytes without applying graph semantics. Synthetic plaintext only."""
    def __init__(self, path):
        self.db = sqlite3.connect(path, isolation_level=None)
        self.db.execute("""CREATE TABLE IF NOT EXISTS batches(
            seq INTEGER PRIMARY KEY, graph TEXT NOT NULL, id TEXT NOT NULL, wire BLOB NOT NULL,
            UNIQUE(graph,id))""")
    def append(self, graph, event_id, wire):
        with immediate(self.db):
            row = self.db.execute("SELECT seq,wire FROM batches WHERE graph=? AND id=?", (graph,event_id)).fetchone()
            if row:
                if row[1] != wire:
                    raise ValueError("relay ID reuse")
                return row[0]
            return self.db.execute("INSERT INTO batches(graph,id,wire) VALUES(?,?,?)",
                                   (graph,event_id,wire)).lastrowid
    def pull(self, graph, after=0):
        return list(self.db.execute("SELECT seq,id,wire FROM batches WHERE graph=? AND seq>? ORDER BY seq",(graph,after)))
    def close(self):
        self.db.close()
