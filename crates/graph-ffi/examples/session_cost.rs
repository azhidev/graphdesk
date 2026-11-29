// Run with the documented low-resource Cargo flags; uses only disposable graphs.
use graph_ffi::GraphSession;
use std::hint::black_box;
use std::time::{Duration, Instant};

fn measure(mut operation: impl FnMut()) -> Duration {
    const ITERATIONS: u32 = 100;
    for _ in 0..5 {
        operation();
    }
    let start = Instant::now();
    for _ in 0..ITERATIONS {
        operation();
    }
    start.elapsed() / ITERATIONS
}

fn main() {
    let fixture = tempfile::tempdir().unwrap();
    let path = fixture.path().to_str().unwrap().to_owned();
    let open = || GraphSession::open(path.clone()).unwrap();

    for _ in 0..3 {
        let per_call = measure(|| {
            let graph = open();
            black_box(graph.read_note().unwrap());
            graph.close_session();
        });
        let graph = open();
        let persistent = measure(|| {
            black_box(graph.read_note().unwrap());
        });
        graph.close_session();
        println!("per-call {per_call:?}; persistent {persistent:?} (mean per read)");
    }
}
