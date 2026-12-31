// Restricted YAML parser; shared acceptance corpus also exercises advanced.mjs.
#[derive(Debug, PartialEq)]
pub struct QueryConfig {
    pub candidates_per_request: usize,
    pub auto_scan_requests: usize,
    pub results_per_page: usize,
}
pub fn parse(text: &str) -> Result<QueryConfig, &'static str> {
    let error = "config/advanced.yml: expected habits.query with unique required integer keys; candidates 1..90, requests 1..5, results 1..100 and results <= candidates";
    let mut lines = text.lines().map(|line| {
        let comment = line.char_indices().find(|&(i, c)| c == '#' && (i == 0 || line[..i].ends_with(' ') || line[..i].ends_with('\t'))).map(|(i, _)| i).unwrap_or(line.len());
        line[..comment].trim_end_matches([' ', '\t'])
    }).filter(|l| !l.is_empty());
    if lines.next() != Some("habits:") || lines.next() != Some("  query:") { return Err(error); }
    let mut values = [None; 3];
    for line in lines {
        let (key, value) = line.strip_prefix("    ").and_then(|l| l.split_once(": ")).ok_or(error)?;
        let (index, max) = match key {
            "candidates_per_request" => (0, 90), "auto_scan_requests" => (1, 5), "results_per_page" => (2, 100), _ => return Err(error),
        };
        if value.is_empty() || !value.bytes().all(|b| b.is_ascii_digit()) || values[index].is_some() { return Err(error); }
        let value = value.parse::<usize>().map_err(|_| error)?;
        if value == 0 || value > max { return Err(error); }
        values[index] = Some(value);
    }
    let [Some(candidates_per_request), Some(auto_scan_requests), Some(results_per_page)] = values else { return Err(error); };
    if results_per_page > candidates_per_request { return Err(error); }
    Ok(QueryConfig { candidates_per_request, auto_scan_requests, results_per_page })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn shared_yaml_corpus() {
        let cases: serde_json::Value = serde_json::from_str(include_str!("test-cases.json")).unwrap();
        for case in cases.as_array().unwrap() {
            let mut text = include_str!("advanced.yml").to_string();
            if let Some(replacements) = case["replace"].as_array() {
                for pair in replacements { text = text.replacen(pair[0].as_str().unwrap(), pair[1].as_str().unwrap(), 1); }
            }
            text.push_str(case["append"].as_str().unwrap_or(""));
            let result = parse(&text);
            if let Some(expected) = case["expected"].as_array() {
                let config = result.unwrap();
                assert_eq!([config.candidates_per_request, config.auto_scan_requests, config.results_per_page],
                    [expected[0].as_u64().unwrap() as usize, expected[1].as_u64().unwrap() as usize, expected[2].as_u64().unwrap() as usize], "{}", case["name"]);
            } else { assert!(result.is_err(), "{}", case["name"]); }
        }
    }
}
