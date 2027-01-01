use super::*;
use std::{sync::mpsc::sync_channel, thread};
use SyntheticDelivery::*;

// Park one delivery outside SQLite, commit the competing operation, then
// release it. No sleeps, scheduler assumptions or locks held across a barrier.
fn interleave(
    replica: &SyntheticReplica,
    c: &SyntheticChange,
    wire: &[u8],
    after_check: bool,
    competing: impl FnOnce() -> Result<SyntheticDelivery>,
) -> (Result<SyntheticDelivery>, Result<SyntheticDelivery>) {
    // Zero-capacity channels form a two-way barrier. A worker exiting
    // before reaching it disconnects the channel instead of hanging CI.
    let (arrive, arrived) = sync_channel(0);
    let (release, released) = sync_channel(0);
    let pause = move || {
        arrive.send(()).unwrap();
        released.recv().unwrap();
    };
    thread::scope(move |scope| {
        let delayed = scope.spawn(move || {
            replica.receive_text(
                c,
                wire,
                false,
                || {
                    if !after_check {
                        pause()
                    }
                },
                || {
                    if after_check {
                        pause()
                    }
                },
            )
        });
        arrived.recv().unwrap();
        let first = competing();
        release.send(()).unwrap();
        (first, delayed.join().unwrap())
    })
}

#[test]
fn concurrent_exact_text_is_duplicate_at_both_handoffs() {
    for after_check in [false, true] {
        let pair = SyntheticPair::create().unwrap();
        let b = &pair.b;
        let c = pair.a.change("once").unwrap();
        let wire = b"same sealed text";
        let (winner, delayed) = interleave(b, &c, wire, after_check, || {
            b.receive_authenticated(&c, wire, false)
        });
        assert_eq!(winner.unwrap(), Applied);
        assert_eq!(delayed.unwrap(), Duplicate);
        assert_eq!(b.revision().unwrap(), 1);
        assert_eq!(b.text().unwrap(), c.after);
        assert_eq!(b.event(c.id).unwrap().as_deref(), Some(wire.as_slice()));
        assert_eq!(b.inbox(c.id).unwrap(), None);
        assert_eq!(b.head().unwrap(), Some(c.id));
        assert!(b.pending().unwrap().is_empty());
        assert!(b
            .receive_authenticated(&c, b"changed bytes", false)
            .is_err());
    }
}

#[test]
fn concurrent_create_turns_distinct_stale_text_into_durable_conflict() {
    let pair = SyntheticPair::create().unwrap();
    let b = &pair.b;
    let c = pair.a.change("stale").unwrap();
    let wire = b"stale sealed text";
    let create = pair.a.page_change("Winner", "root").unwrap();
    let page = AuthenticatedPage::open(b"page", |_| {
        Ok((
            *create.graph.as_bytes(),
            *create.id.as_bytes(),
            create.encode()?,
        ))
    })
    .unwrap();
    let (winner, delayed) = interleave(b, &c, wire, true, || {
        b.receive_page_authenticated(&page, false)
    });
    assert_eq!(winner.unwrap(), Applied);
    assert_eq!(delayed.unwrap(), Conflict);
    assert_eq!(b.receive_authenticated(&c, wire, false).unwrap(), Conflict);
    assert!(b.receive_authenticated(&c, b"substituted", false).is_err());
    assert_eq!(
        b.inbox(c.id).unwrap(),
        Some((wire.to_vec(), "conflict".into()))
    );
    assert_eq!(b.event(c.id).unwrap(), None);
    assert_eq!(b.text().unwrap(), c.before);
    assert_eq!(b.revision().unwrap(), 0);
    assert_eq!(b.head().unwrap(), Some(create.id));
    assert!(b.has_page_root(&create).unwrap());
    assert!(b.pending().unwrap().is_empty());
}

#[test]
fn exact_text_receipt_wins_after_a_later_create_advances_head() {
    let pair = SyntheticPair::create().unwrap();
    let b = &pair.b;
    let c = pair.a.change("parent").unwrap();
    let wire = b"parent text";
    pair.a.save_sealed(&c, wire, false).unwrap();
    let create = pair.a.page_change("Successor", "root").unwrap();
    let page = AuthenticatedPage::open(b"successor", |_| {
        Ok((
            *create.graph.as_bytes(),
            *create.id.as_bytes(),
            create.encode()?,
        ))
    })
    .unwrap();
    let (winner, delayed) = interleave(b, &c, wire, true, || {
        assert_eq!(b.receive_authenticated(&c, wire, false)?, Applied);
        b.receive_page_authenticated(&page, false)
    });
    assert_eq!(winner.unwrap(), Applied);
    assert_eq!(delayed.unwrap(), Duplicate);
    assert_eq!(b.inbox(c.id).unwrap(), None);
    assert_eq!(b.inbox(create.id).unwrap(), None);
    assert_eq!(b.head().unwrap(), Some(create.id));
    assert!(b.has_page_root(&create).unwrap());
    assert_eq!(b.text().unwrap(), c.after);
    assert_eq!(b.revision().unwrap(), 1);
    assert!(b.pending().unwrap().is_empty());
}

#[test]
fn missing_or_replaced_inbox_cannot_become_a_receipt_or_conflict() {
    for (sql, expected) in [
        ("DELETE FROM e2e_probe_inbox WHERE id=?1", None),
        (
            "UPDATE e2e_probe_inbox SET wire=x'42' WHERE id=?1",
            Some((b"B".to_vec(), "pending".into())),
        ),
    ] {
        let pair = SyntheticPair::create().unwrap();
        let b = &pair.b;
        let c = pair.a.change("must not land").unwrap();
        let result = b.receive_text(
            &c,
            b"original",
            false,
            || {},
            || {
                let db = connection(&b.path).unwrap();
                assert_eq!(db.execute(sql, [c.id.to_string()]).unwrap(), 1);
            },
        );
        assert!(matches!(result, Err(Error::Conflict(_))));
        assert_eq!(b.event(c.id).unwrap(), None);
        assert_eq!(b.head().unwrap(), None);
        assert_eq!(b.text().unwrap(), c.before);
        assert_eq!(b.revision().unwrap(), 0);
        assert!(b.pending().unwrap().is_empty());
        assert_eq!(b.inbox(c.id).unwrap(), expected);
    }
}
