#[path = "../../config/advanced.rs"]
mod advanced;
fn main() {
    println!("cargo:rerun-if-changed=../../config/advanced.yml");
    println!("cargo:rerun-if-changed=../../config/advanced.rs");
    let config = advanced::parse(include_str!("../../config/advanced.yml")).unwrap_or_else(|e| panic!("{e}"));
    let output = format!("pub const CANDIDATES_PER_REQUEST: usize = {};\npub const RESULTS_PER_PAGE: usize = {};\n", config.candidates_per_request, config.results_per_page);
    std::fs::write(std::path::PathBuf::from(std::env::var_os("OUT_DIR").unwrap()).join("habits_query_config.rs"), output).unwrap();
}
