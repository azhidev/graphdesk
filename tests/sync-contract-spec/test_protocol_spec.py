"""Run: python3 -m unittest -v test_protocol_spec.py in this directory."""
from pathlib import Path
import tempfile
import unittest
import itertools
from protocol_spec import Change, Replica, FakeRelay

class ContractTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.a = Replica(self.root/"a.sqlite","g","A")
        self.b = Replica(self.root/"b.sqlite","g","B")
        self.relay = FakeRelay(self.root/"relay.sqlite")

    def tearDown(self):
        self.a.close(); self.b.close(); self.relay.close(); self.tmp.cleanup()

    def seed(self):
        e = self.a.local("A0","block","write","initial",[])
        self.b.receive(e.wire())
        return e

    def test_offline_concurrent_text_and_resolution(self):
        self.seed()
        a = self.a.local("A1","block","write","صبح‌به‌خیر",["A0"])
        b = self.b.local("B1","block","write","Hello",["A0"])
        self.a.receive(b.wire()); self.b.receive(a.wire())
        self.assertEqual(self.a.heads("block"), self.b.heads("block"))
        self.assertEqual(set(self.a.heads("block")), {"A1","B1"})
        resolved = self.a.local("A2","block","write","صبح‌به‌خیر Hello",["A1","B1"])
        self.b.receive(resolved.wire())
        self.assertEqual(self.a.heads("block"), {"A2":("write","صبح‌به‌خیر Hello")})
        self.assertEqual(self.b.heads("block"),self.a.heads("block"))
        self.assertEqual(self.b.state("B1"),"applied")

    def test_reordered_duplicate_deliveries_all_permutations(self):
        entries = [
            Change("g","A0","A","block",(),"write","initial"),
            Change("g","A1","A","block",("A0",),"write","one"),
            Change("g","B1","B","block",("A0",),"write","two"),
            Change("g","A2","A","block",("A1","B1"),"write","merged"),
        ]
        for i, order in enumerate(itertools.permutations(entries)):
            r = Replica(self.root/f"perm{i}.sqlite","g",f"r{i}")
            try:
                for e in order:
                    r.receive(e.wire()); r.receive(e.wire())
                self.assertEqual(r.heads("block"), {"A2":("write","merged")})
                self.assertEqual(r.pending_uploads(),[])
            finally: r.close()

    def test_missing_parent_survives_restart(self):
        parent = Change("g","A0","A","block",(),"write","seed")
        child = Change("g","A1","A","block",("A0",),"write","after")
        self.b.receive(child.wire())
        self.assertEqual(self.b.state("A1"),"pending")
        self.assertEqual(self.b.heads("block"),{})
        self.b.close(); self.b = Replica(self.root/"b.sqlite","g","B")
        self.b.receive(parent.wire())
        self.assertEqual(self.b.heads("block"),{"A1":("write","after")})

    def test_delete_edit_conflict_preserves_both(self):
        self.seed()
        a = self.a.local("A1","block","delete",None,["A0"])
        b = self.b.local("B1","block","write","keep this",["A0"])
        self.a.receive(b.wire()); self.b.receive(a.wire())
        self.assertEqual(self.a.heads("block"),{"A1":("delete",None),"B1":("write","keep this")})
        self.assertEqual(self.a.heads("block"),self.b.heads("block"))

    def test_identical_id_different_bytes_rejected(self):
        e = self.seed()
        identical = self.a.local("A0","block","write","initial",[])
        self.assertEqual(identical.wire(),e.wire())
        with self.assertRaisesRegex(ValueError,"same ID"):
            self.b.receive(Change("g","A0","A","block",(),"write","tamper").wire())
        self.assertEqual(self.b.heads("block"),{"A0":("write","initial")})

    def test_stale_resolution_cannot_overwrite_unreviewed_head(self):
        self.seed()
        self.a.local("A1","block","write","local",["A0"])
        incoming = self.b.local("B1","block","write","remote",["A0"])
        self.a.receive(incoming.wire())
        with self.assertRaisesRegex(ValueError,"stale head"):
            self.a.local("A2","block","write","must not hide remote",["A1"])
        self.assertEqual(set(self.a.heads("block")),{"A1","B1"})
        self.assertIsNone(self.a.state("A2"))

    def test_atomic_domain_and_outbox_rollback(self):
        with self.assertRaises(RuntimeError):
            self.a.local("A0","block","write","synthetic",[],fail_before_outbox=True)
        self.a.close(); self.a = Replica(self.root/"a.sqlite","g","A")
        self.assertEqual(self.a.heads("block"),{})
        self.assertEqual(self.a.pending_uploads(),[])
        self.a.local("A0","block","write","synthetic",[])
        self.assertEqual(len(self.a.pending_uploads()),1)

    def test_lost_ack_exact_retry_and_relay_restart(self):
        e = self.a.local("A0","block","write","test",[])
        receipt = self.relay.append("g",e.event_id,e.wire())
        self.relay.close(); self.relay = FakeRelay(self.root/"relay.sqlite")
        self.a.close(); self.a = Replica(self.root/"a.sqlite","g","A")
        self.assertEqual(self.a.pending_uploads(),[("A0",e.wire())])
        self.assertEqual(receipt,self.relay.append("g",e.event_id,e.wire()))
        self.assertEqual(len(self.relay.pull("g")),1)
        with self.assertRaisesRegex(ValueError,"relay ID"):
            self.relay.append("g",e.event_id,b"different")
        self.b.receive(self.relay.pull("g")[0][2])
        self.b.receive(e.wire())
        self.assertEqual(self.b.pending_uploads(),[])
        with self.assertRaisesRegex(ValueError,"receipt"):
            self.a.acknowledge("A0",b"different")
        self.a.acknowledge("A0",e.wire())
        self.assertEqual(self.a.pending_uploads(),[])

    def test_graph_identity_and_cross_entity_dependency_guards(self):
        e = Change("other","X0","X","block",(),"write","synthetic")
        with self.assertRaisesRegex(ValueError,"wrong graph"):
            self.a.receive(e.wire())
        self.relay.append("other","X0",e.wire())
        self.assertEqual(self.relay.pull("g"),[])
        self.a.local("A0","one","write","first",[])
        self.a.receive(Change("g","X1","X","two",("A0",),"write","wrong parent").wire())
        self.assertEqual(self.a.state("X1"),"invalid")
        self.assertEqual(self.a.heads("two"),{})
        with self.assertRaisesRegex(ValueError,"identity"):
            Replica(self.root/"a.sqlite","other","A")

if __name__ == "__main__":
    unittest.main()
