//! Canonical journal-day parsing and Persian/Jalali calendar conversion.
//!
//! Date labels are presentation syntax; storage identity remains the
//! Gregorian ISO civil day used by `journals.date`. Conversion follows the
//! Borkowski algorithm (as implemented by `jalaali-js`) inside the Gregorian
//! display range 1800-01-01..=2256-12-31, where it agrees with ICU.

use chrono::{Datelike, NaiveDate, Weekday};
use unicode_normalization::UnicodeNormalization;

const MIN_JALAALI_YEAR: i64 = -61;
const MAX_JALAALI_YEAR: i64 = 3177;
const BREAKS: [i64; 20] = [
    -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181,
    1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178,
];
const MIN_LABEL_DATE: &str = "1800-01-01";
const MAX_LABEL_DATE: &str = "2256-12-31";

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum JournalDateLabel {
    /// A valid supported date label, resolved to canonical Gregorian ISO.
    Date(String),
    /// A date-looking label that is invalid, out of range, or ambiguous.
    /// Callers must not fall back to ordinary page-title resolution.
    InvalidDateLike,
    /// Not date syntax; ordinary page-title resolution remains available.
    NotDate,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum CalendarKind {
    Gregorian,
    Jalali,
}

fn div(a: i64, b: i64) -> i64 { a / b }

// Matches the JS `a - trunc(a / b) * b` helper used by jalaali-js.
fn rem(a: i64, b: i64) -> i64 { a - div(a, b) * b }

struct JalCalCore {
    gy: i64,
    march: i64,
    jump: i64,
    n: i64,
}

fn jal_cal_core(jy: i64) -> Option<JalCalCore> {
    if !(MIN_JALAALI_YEAR..=MAX_JALAALI_YEAR).contains(&jy) { return None; }
    let gy = jy + 621;
    let mut leap_j = -14_i64;
    let mut jp = BREAKS[0];
    let mut jump = 0_i64;
    for &jm in BREAKS.iter().skip(1) {
        jump = jm - jp;
        if jy < jm { break; }
        leap_j += div(jump, 33) * 8 + div(rem(jump, 33), 4);
        jp = jm;
    }
    let n = jy - jp;
    leap_j += div(n, 33) * 8 + div(rem(n, 33) + 3, 4);
    if rem(jump, 33) == 4 && jump - n == 4 { leap_j += 1; }
    let leap_g = div(gy, 4) - div((div(gy, 100) + 1) * 3, 4) - 150;
    let march = 20 + leap_j - leap_g;
    Some(JalCalCore { gy, march, jump, n })
}

fn leap_from_cycle(jump: i64, n: i64) -> i64 {
    let mut adjusted = n;
    if jump - n < 6 { adjusted = n - jump + div(jump + 4, 33) * 33; }
    let mut leap = rem(rem(adjusted + 1, 33) - 1, 4);
    if leap == -1 { leap = 4; }
    leap
}

fn jal_cal_leap(jy: i64) -> Option<i64> {
    if !(MIN_JALAALI_YEAR..=MAX_JALAALI_YEAR).contains(&jy) { return None; }
    let mut jp = BREAKS[0];
    let mut jump = 0_i64;
    for &jm in BREAKS.iter().skip(1) {
        jump = jm - jp;
        if jy < jm { break; }
        jp = jm;
    }
    Some(leap_from_cycle(jump, jy - jp))
}

pub fn is_leap_jalali_year(jy: i32) -> Option<bool> {
    Some(jal_cal_leap(jy as i64)? == 0)
}

pub fn jalali_month_length(jy: i32, jm: u8) -> Option<u8> {
    if !(1..=12).contains(&jm) { return None; }
    let leap = is_leap_jalali_year(jy)?;
    Some(if jm <= 6 { 31 } else if jm <= 11 { 30 } else if leap { 30 } else { 29 })
}

pub fn is_valid_jalali_date(jy: i32, jm: u8, jd: u8) -> bool {
    (MIN_JALAALI_YEAR..=MAX_JALAALI_YEAR).contains(&(jy as i64))
        && jalali_month_length(jy, jm).is_some_and(|len| jd >= 1 && jd <= len)
}

fn g2d(gy: i64, gm: i64, gd: i64) -> i64 {
    let mut d = div((gy + div(gm - 8, 6) + 100100) * 1461, 4)
        + div(153 * rem(gm + 9, 12) + 2, 5)
        + gd - 34840408;
    d = d - div(div(gy + 100100 + div(gm - 8, 6), 100) * 3, 4) + 752;
    d
}

fn d2g(jdn: i64) -> (i64, i64, i64) {
    let mut j = 4 * jdn + 139361631;
    j += div(div(4 * jdn + 183187720, 146097) * 3, 4) * 4 - 3908;
    let i = div(rem(j, 1461), 4) * 5 + 308;
    let gd = div(rem(i, 153), 5) + 1;
    let gm = rem(div(i, 153), 12) + 1;
    let gy = div(j, 1461) - 100100 + div(8 - gm, 6);
    (gy, gm, gd)
}

fn j2d(jy: i64, jm: i64, jd: i64) -> Option<i64> {
    let r = jal_cal_core(jy)?;
    Some(g2d(r.gy, 3, r.march) + (jm - 1) * 31 - div(jm, 7) * (jm - 7) + jd - 1)
}

fn d2j(jdn: i64) -> Option<(i64, i64, i64)> {
    let first = j2d(MIN_JALAALI_YEAR, 1, 1)?;
    let last_len = jalali_month_length(MAX_JALAALI_YEAR as i32, 12)? as i64;
    let last = j2d(MAX_JALAALI_YEAR, 12, last_len)?;
    if jdn < first || jdn > last { return None; }
    let gy = d2g(jdn).0;
    let mut jy = (gy - 621).min(MAX_JALAALI_YEAR);
    let r = jal_cal_core(jy)?;
    let leap = leap_from_cycle(r.jump, r.n);
    let jdn1f = g2d(r.gy, 3, r.march);
    let mut k = jdn - jdn1f;
    let (jm, jd);
    if k >= 0 {
        if k <= 185 {
            jm = 1 + div(k, 31);
            jd = rem(k, 31) + 1;
        } else {
            k -= 186;
            jm = 7 + div(k, 30);
            jd = rem(k, 30) + 1;
        }
    } else {
        jy -= 1;
        k += 179;
        if leap == 1 { k += 1; }
        jm = 7 + div(k, 30);
        jd = rem(k, 30) + 1;
    }
    Some((jy, jm, jd))
}

/// Convert a proleptic Gregorian date to Jalali using the Borkowski algorithm.
/// Returns `None` outside the supported converter range or for invalid dates.
pub fn gregorian_to_jalali(gy: i32, gm: u8, gd: u8) -> Option<(i32, u8, u8)> {
    NaiveDate::from_ymd_opt(gy, gm as u32, gd as u32)?;
    let (jy, jm, jd) = d2j(g2d(gy as i64, gm as i64, gd as i64))?;
    Some((jy as i32, jm as u8, jd as u8))
}

/// Convert a valid Jalali date to proleptic Gregorian through Julian Day arithmetic.
pub fn jalali_to_gregorian(jy: i32, jm: u8, jd: u8) -> Option<(i32, u8, u8)> {
    if !is_valid_jalali_date(jy, jm, jd) { return None; }
    let jdn = j2d(jy as i64, jm as i64, jd as i64)?;
    let (gy, gm, gd) = d2g(jdn);
    Some((gy as i32, gm as u8, gd as u8))
}

fn is_combining_mark(ch: char) -> bool {
    matches!(ch as u32,
        0x0300..=0x036F | 0x0610..=0x061A | 0x064B..=0x065F | 0x0670
        | 0x06D6..=0x06ED | 0x08D3..=0x08FF)
}

fn normalize_label_char(ch: char) -> Option<char> {
    let mapped = match ch {
        '\u{06F0}'..='\u{06F9}' => char::from_u32('0' as u32 + ch as u32 - 0x06F0),
        '\u{0660}'..='\u{0669}' => char::from_u32('0' as u32 + ch as u32 - 0x0660),
        'ي' | 'ى' => Some('ی'),
        'ك' => Some('ک'),
        '،' | '؛' => Some(','),
        '\u{200C}' | '\u{200D}' | '\u{0640}' => None,
        c if is_combining_mark(c) => None,
        c => Some(c),
    }?;
    Some(mapped)
}

fn normalized_label(input: &str) -> String {
    input.nfc().filter_map(normalize_label_char).collect()
}

fn tokenize(normalized: &str) -> Vec<String> {
    normalized
        .split(|ch: char| ch.is_whitespace() || ch == ',' || ch == ';')
        .map(|token| token.trim_matches(|ch: char| matches!(ch, '.' | ':' | '_')).to_lowercase())
        .filter(|token| !token.is_empty())
        .collect()
}

fn ascii_digits(token: &str) -> Option<&str> {
    if token.is_empty() || !token.bytes().all(|b| b.is_ascii_digit()) { return None; }
    Some(token)
}

fn is_iso_shape_ascii(text: &str) -> bool {
    let bytes = text.as_bytes();
    bytes.len() == 10
        && bytes[0..4].iter().all(u8::is_ascii_digit)
        && bytes[4] == b'-'
        && bytes[5..7].iter().all(u8::is_ascii_digit)
        && bytes[7] == b'-'
        && bytes[8..10].iter().all(u8::is_ascii_digit)
}

fn parse_iso_strict(text: &str) -> Option<String> {
    if !is_iso_shape_ascii(text) { return None; }
    let year: i32 = text[0..4].parse().ok()?;
    let month: u32 = text[5..7].parse().ok()?;
    let day: u32 = text[8..10].parse().ok()?;
    let date = NaiveDate::from_ymd_opt(year, month, day)?;
    let iso = date.format("%Y-%m-%d").to_string();
    (iso == text && (MIN_LABEL_DATE..=MAX_LABEL_DATE).contains(&iso.as_str())).then_some(iso)
}

fn weekday_from_token(token: &str) -> Option<Weekday> {
    match token {
        "sunday" | "sun" => Some(Weekday::Sun),
        "monday" | "mon" => Some(Weekday::Mon),
        "tuesday" | "tue" | "tues" => Some(Weekday::Tue),
        "wednesday" | "wed" => Some(Weekday::Wed),
        "thursday" | "thu" | "thur" | "thurs" => Some(Weekday::Thu),
        "friday" | "fri" => Some(Weekday::Fri),
        "saturday" | "sat" => Some(Weekday::Sat),
        "یکشنبه" => Some(Weekday::Sun),
        "دوشنبه" => Some(Weekday::Mon),
        "سهشنبه" => Some(Weekday::Tue),
        "چهارشنبه" => Some(Weekday::Wed),
        "پنجشنبه" => Some(Weekday::Thu),
        "جمعه" => Some(Weekday::Fri),
        "شنبه" => Some(Weekday::Sat),
        _ => None,
    }
}

fn is_jalali_era(token: &str) -> bool {
    let cleaned: String = token.chars().filter(|ch| *ch != '.').collect();
    matches!(cleaned.as_str(), "ap" | "هش")
}

fn month_from_token(token: &str) -> Option<(CalendarKind, u8)> {
    use CalendarKind::*;
    let result = match token {
        // English Jalali month names and common unambiguous abbreviations.
        "farvardin" | "far" | "farv" => (Jalali, 1),
        "ordibehesht" | "ord" | "ordi" => (Jalali, 2),
        "khordad" | "kho" | "khord" => (Jalali, 3),
        "tir" => (Jalali, 4),
        "mordad" | "mor" => (Jalali, 5),
        "shahrivar" | "sha" => (Jalali, 6),
        "mehr" | "meh" => (Jalali, 7),
        "aban" | "aba" => (Jalali, 8),
        "azar" | "aza" => (Jalali, 9),
        "dey" => (Jalali, 10),
        "bahman" | "bah" => (Jalali, 11),
        "esfand" | "esf" => (Jalali, 12),
        // Persian Jalali month names.
        "فروردین" => (Jalali, 1),
        "اردیبهشت" => (Jalali, 2),
        "خرداد" => (Jalali, 3),
        "تیر" => (Jalali, 4),
        "مرداد" => (Jalali, 5),
        "شهریور" => (Jalali, 6),
        "مهر" => (Jalali, 7),
        "آبان" => (Jalali, 8),
        "آذر" => (Jalali, 9),
        "دی" => (Jalali, 10),
        "بهمن" => (Jalali, 11),
        "اسفند" => (Jalali, 12),
        // English Gregorian month names and abbreviations.
        "january" | "jan" => (Gregorian, 1),
        "february" | "feb" => (Gregorian, 2),
        "march" | "mar" => (Gregorian, 3),
        "april" | "apr" => (Gregorian, 4),
        "may" => (Gregorian, 5),
        "june" | "jun" => (Gregorian, 6),
        "july" | "jul" => (Gregorian, 7),
        "august" | "aug" => (Gregorian, 8),
        "september" | "sep" | "sept" => (Gregorian, 9),
        "october" | "oct" => (Gregorian, 10),
        "november" | "nov" => (Gregorian, 11),
        "december" | "dec" => (Gregorian, 12),
        // Persian Gregorian month names used by ICU (combining hamza removed).
        "ژانویه" => (Gregorian, 1),
        "فوریه" => (Gregorian, 2),
        "مارس" => (Gregorian, 3),
        "آوریل" => (Gregorian, 4),
        "مه" | "می" => (Gregorian, 5),
        "ژوئن" => (Gregorian, 6),
        "ژوئیه" | "جولای" => (Gregorian, 7),
        "اوت" | "آگوست" => (Gregorian, 8),
        "سپتامبر" => (Gregorian, 9),
        "اکتبر" => (Gregorian, 10),
        "نوامبر" => (Gregorian, 11),
        "دسامبر" => (Gregorian, 12),
        _ => return None,
    };
    Some(result)
}

#[derive(Clone, Copy)]
enum NamedSlot { Month, Day, Year }

fn parse_named_tokens(tokens: &[String]) -> Option<String> {
    let mut slots: Vec<NamedSlot> = Vec::new();
    let mut month: Option<(CalendarKind, u8)> = None;
    let mut weekday: Option<Weekday> = None;
    let mut era = false;
    let mut day: Option<u8> = None;
    let mut year: Option<i32> = None;

    for token in tokens {
        if let Some(found) = weekday_from_token(token) {
            if weekday.replace(found).is_some() { return None; }
            continue;
        }
        if is_jalali_era(token) {
            if era { return None; }
            era = true;
            continue;
        }
        if let Some(found) = month_from_token(token) {
            if month.replace(found).is_some() { return None; }
            slots.push(NamedSlot::Month);
            continue;
        }
        let digits = ascii_digits(token)?;
        if digits.len() > 4 { return None; }
        if digits.len() <= 2 {
            if day.is_some() { return None; }
            day = Some(digits.parse().ok()?);
            slots.push(NamedSlot::Day);
        } else if digits.len() == 3 || digits.len() == 4 {
            if year.is_some() { return None; }
            year = Some(digits.parse().ok()?);
            slots.push(NamedSlot::Year);
        } else {
            return None;
        }
    }

    let (kind, month) = month?;
    let day = day?;
    let year = year?;
    if era && kind != CalendarKind::Jalali { return None; }
    let valid_order = matches!(
        slots.as_slice(),
        [NamedSlot::Month, NamedSlot::Day, NamedSlot::Year]
            | [NamedSlot::Day, NamedSlot::Month, NamedSlot::Year]
            | [NamedSlot::Year, NamedSlot::Month, NamedSlot::Day]
    );
    if !valid_order { return None; }

    let date = match kind {
        CalendarKind::Gregorian => NaiveDate::from_ymd_opt(year, month as u32, day as u32)?,
        CalendarKind::Jalali => {
            let (gy, gm, gd) = jalali_to_gregorian(year, month, day)?;
            NaiveDate::from_ymd_opt(gy, gm as u32, gd as u32)?
        }
    };
    let iso = date.format("%Y-%m-%d").to_string();
    if iso.as_str() < MIN_LABEL_DATE || iso.as_str() > MAX_LABEL_DATE { return None; }
    if let Some(expected) = weekday {
        if date.weekday() != expected { return None; }
    }
    Some(iso)
}

fn numeric_date_like(normalized: &str) -> bool {
    let text = normalized.trim();
    let mut groups: Vec<&str> = Vec::new();
    let mut separators: Vec<char> = Vec::new();
    let mut start = 0usize;
    let mut end = 0usize;
    let bytes = text.as_bytes();
    let mut cursor = 0usize;
    while groups.len() < 3 {
        let group_start = cursor;
        while cursor < bytes.len() && bytes[cursor].is_ascii_digit() { cursor += 1; }
        if cursor == group_start || cursor - group_start > 4 { return false; }
        groups.push(&text[group_start..cursor]);
        if groups.len() == 3 {
            start = 0;
            end = cursor;
            break;
        }
        if cursor >= bytes.len() || !matches!(bytes[cursor], b'-' | b'/' | b'.') {
            return false;
        }
        separators.push(bytes[cursor] as char);
        cursor += 1;
    }
    if groups[0].is_empty() { return false; }
    let after = &text[end..];
    let suffix_dateish = after.is_empty()
        || after.starts_with(|ch: char| ch.is_whitespace() || ch == 'T' || ch == 't');
    if !suffix_dateish { return false; }
    let first = groups[0].len();
    let second = groups[1].len();
    let third = groups[2].len();
    let year_present = first == 4 || third == 4 || first == 3 || third == 3;
    let slash_triplet = separators.contains(&'/') && (first >= 2 || third >= 2) && second <= 2;
    let two_digit_triplet = separators.len() == 2 && first == 2 && second == 2 && third == 2;
    let _ = start;
    year_present || slash_triplet || two_digit_triplet
}

pub fn classify_journal_date_label(label: &str) -> JournalDateLabel {
    let trimmed = label.trim();
    if trimmed.is_empty() { return JournalDateLabel::NotDate; }
    if is_iso_shape_ascii(trimmed) {
        return match parse_iso_strict(trimmed) {
            Some(iso) => JournalDateLabel::Date(iso),
            None => JournalDateLabel::InvalidDateLike,
        };
    }
    let normalized = normalized_label(trimmed);
    if numeric_date_like(&normalized) { return JournalDateLabel::InvalidDateLike; }
    let tokens = tokenize(&normalized);
    if tokens.is_empty() { return JournalDateLabel::NotDate; }
    if let Some(iso) = parse_named_tokens(&tokens) {
        return JournalDateLabel::Date(iso);
    }
    let month = tokens.iter().any(|token| month_from_token(token).is_some());
    let weekday = tokens.iter().any(|token| weekday_from_token(token).is_some());
    let era = tokens.iter().any(|token| is_jalali_era(token));
    let digit = tokens.iter().any(|token| token.bytes().any(|b| b.is_ascii_digit()));
    if digit && (month || weekday || era) {
        JournalDateLabel::InvalidDateLike
    } else {
        JournalDateLabel::NotDate
    }
}

/// Return canonical Gregorian ISO for a valid supported localized date label.
pub fn parse_journal_date_label(label: &str) -> Option<String> {
    match classify_journal_date_label(label) {
        JournalDateLabel::Date(date) => Some(date),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn conversion_matches_jalaali_vectors_and_leaps() {
        assert_eq!(gregorian_to_jalali(2026, 12, 27), Some((1405, 10, 6)));
        assert_eq!(jalali_to_gregorian(1405, 10, 3), Some((2026, 12, 24)));
        assert_eq!(gregorian_to_jalali(2024, 3, 20), Some((1403, 1, 1)));
        assert_eq!(gregorian_to_jalali(2025, 3, 20), Some((1403, 12, 30)));
        assert_eq!(gregorian_to_jalali(2025, 3, 21), Some((1404, 1, 1)));
        assert_eq!(gregorian_to_jalali(2026, 3, 20), Some((1404, 12, 29)));
        assert_eq!(gregorian_to_jalali(2026, 3, 21), Some((1405, 1, 1)));
        assert_eq!(gregorian_to_jalali(2024, 2, 29), Some((1402, 12, 10)));
        assert_eq!(is_leap_jalali_year(1402), Some(false));
        assert_eq!(is_leap_jalali_year(1403), Some(true));
        assert_eq!(is_leap_jalali_year(1404), Some(false));
        assert_eq!(is_leap_jalali_year(1405), Some(false));
        assert_eq!(jalali_to_gregorian(1402, 12, 30), None);
        assert_eq!(jalali_to_gregorian(1403, 12, 30), Some((2025, 3, 20)));
        assert_eq!(gregorian_to_jalali(1800, 1, 1), Some((1178, 10, 11)));
        assert_eq!(gregorian_to_jalali(2256, 12, 30), Some((1635, 10, 10)));
    }

    #[test]
    fn accepts_iso_and_localized_labels_and_validates_weekdays_and_eras() {
        for (label, expected) in [
            ("2026-12-27", "2026-12-27"),
            ("Dey 6, 1405 AP", "2026-12-27"),
            ("Dey 3, 1405", "2026-12-24"),
            ("Esfand 30, 1403", "2025-03-20"),
            ("Sunday, Dey 6, 1405 AP", "2026-12-27"),
            ("Sunday, December 27, 2026", "2026-12-27"),
            ("27 December 2026", "2026-12-27"),
            ("Dec 27, 2026", "2026-12-27"),
            ("۶ دی ۱۴۰۵", "2026-12-27"),
            ("۱۴۰۵ دی ۶, یکشنبه", "2026-12-27"),
            ("یکشنبه ۲۷ دسامبر ۲۰۲۶", "2026-12-27"),
            ("۲۷ دسامبر ۲۰۲۶", "2026-12-27"),
            ("۲۷ ژانویهٔ ۲۰۲۶", "2026-01-27"),
            ("۶ دی ۱۴۰۵ ه.ش", "2026-12-27"),
            ("Dey 6, 1405", "2026-12-27"),
        ] {
            assert_eq!(parse_journal_date_label(label).as_deref(), Some(expected), "{label}");
        }
    }

    #[test]
    fn rejects_invalid_or_ambiguous_dates_without_ordinary_fallback() {
        for label in [
            "2023-02-29", "2026-2-9", "2026/12/27", "27/12/2026", "2026-13-01",
            "۲۰۲۶-۱۲-۲۷", "Dey 32, 1405", "Dey 6, 1405 AP extra", "Monday, Dey 6, 1405 AP",
            "Dey 6, 1405 AD", "December 27, 2026 AP", "Dey 6", "2026-12-27T00:00:00Z",
            "1799-12-31", "2257-01-01", "1402/12/30", "Dey 6, 1405 BC",
        ] {
            assert_eq!(classify_journal_date_label(label), JournalDateLabel::InvalidDateLike, "{label}");
        }
        for label in ["Dey", "December", "Planning", "GraphDesk", "2026 notes"] {
            assert_eq!(classify_journal_date_label(label), JournalDateLabel::NotDate, "{label}");
        }
    }
}
