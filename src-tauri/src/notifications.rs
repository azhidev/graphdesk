//! Rust-only notification boundary. The WebView cannot supply OS payloads or
//! invoke the plugin directly. "Queued" is only local plugin acknowledgement.
use graph_core::Error;
use serde::Serialize;
use std::sync::atomic::{AtomicU8, Ordering::Relaxed};
use tauri::{Emitter, Manager, Runtime};
use tauri_plugin_notification::{NotificationExt, PermissionState};
use uuid::Uuid;
use crate::{AppState, editor::{EditorError, with_session}, habits::server_now, preferences::{HabitNotificationPolicy, Language, PreferencesState, notification_preferences}};

#[derive(Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub(crate) enum Dispatch { Ineligible, Deferred, Unavailable, Queued, Failed }

/// Native event snapshot for the last-moment focus veto. Do not synchronously
/// call back into the window runtime while holding the graph/SQLite locks.
#[derive(Default)]
pub(crate) struct MainFocus(AtomicU8);
impl MainFocus {
    pub(crate) fn record(&self, event: &tauri::WindowEvent) {
        match event {
            tauri::WindowEvent::Focused(focused) => self.0.store(if *focused { 2 } else { 1 }, Relaxed),
            tauri::WindowEvent::Destroyed => self.0.store(3, Relaxed),
            _ => (),
        }
    }
    fn allows(&self, policy: HabitNotificationPolicy, initial: Option<bool>) -> bool {
        match self.0.load(Relaxed) {
            1 => !defer(policy, Some(false)),
            2 => !defer(policy, Some(true)),
            3 => false,
            _ => !defer(policy, initial),
        }
    }
}

#[cfg(target_os = "linux")]
fn service_available() -> bool {
    use std::time::Duration;
    // The official desktop permission API always returns Granted. Check only
    // the current service owner; don't activate a service or prompt at startup.
    let Ok(connection) = zbus::blocking::connection::Builder::session().and_then(|b| b.method_timeout(Duration::from_secs(2)).build()) else { return false; };
    let Ok(proxy) = zbus::blocking::fdo::DBusProxy::new(&connection) else { return false; };
    proxy.name_has_owner(zbus::names::BusName::from_static_str("org.freedesktop.Notifications").expect("constant bus name")).unwrap_or(false)
}

#[cfg(not(target_os = "linux"))]
fn service_available() -> bool { true }

fn content(language: Language, grouped: bool, count: usize, name: Option<&str>) -> (&'static str, String) {
    let (title, individual, group) = match language {
        Language::En => ("Habit reminder", "A habit is due.", "You have habits due."),
        Language::Fa => ("یادآور عادت", "موعد یک عادت رسیده است.", "موعد چند عادت رسیده است."),
    };
    if count > 1 { return (title, group.into()); }
    // Linux notification bodies can support markup. Never interpret habit text
    // as XML, links or notification options. Grouped catch-up stays generic.
    let body = if let Some(name) = name.filter(|_| !grouped) {
        #[cfg(any(target_os = "linux", target_os = "freebsd", target_os = "dragonfly", target_os = "openbsd", target_os = "netbsd"))]
        let name = name.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;");
        format!("{individual}\n{name}")
    } else { individual.into() };
    (title, body)
}

fn defer(policy: HabitNotificationPolicy, focused: Option<bool>) -> bool {
    policy == HabitNotificationPolicy::Unfocused && focused != Some(false)
}

pub(crate) fn connect_actions<R: Runtime>(app: &tauri::AppHandle<R>) -> tauri_plugin_notification::Result<()> {
    let handle = app.clone();
    app.notification().on_action(move |action| {
        if action.action_id() != "tap" { return; }
        let Some(session) = action.notification().and_then(|notice| notice.extra().get("habitsSession"))
            .and_then(|value| value.as_str()).and_then(|value| Uuid::parse_str(value).ok()) else { return; };
        let handle = handle.clone();
        tauri::async_runtime::spawn_blocking(move || {
            if with_session(&handle.state::<AppState>(), session, |g| {
                if g.editor.graph().extension_states()?.iter().any(|e| e.id == "graphdesk.habits" && e.enabled) { Ok(()) }
                else { Err(Error::Invalid("extension is disabled".into())) }
            }).is_err() { return; }
            if let Some(window) = handle.get_webview_window("main") {
                let _ = window.show();
                let _ = window.unminimize();
                let _ = window.set_focus();
                let _ = window.emit("habits-native-open", session);
            }
        });
    })
}

pub(crate) fn dispatch<R: Runtime>(app: &tauri::AppHandle<R>, state: &AppState, preferences: &PreferencesState, session: Uuid, grouped: bool) -> Result<Dispatch, EditorError> {
    // Reject revoked leases before checking the OS; recheck after probing it.
    with_session(state, session, |g| {
        if !g.editor.graph().extension_states()?.iter().any(|entry| entry.id == "graphdesk.habits" && entry.enabled) {
            return Err(Error::Invalid("extension is disabled".into()));
        }
        Ok(())
    })?;
    let Some(window) = app.get_webview_window("main") else { return Ok(Dispatch::Unavailable); };
    let foreground = |policy| policy == HabitNotificationPolicy::Unfocused && defer(policy, window.is_focused().ok());
    let Some(prefs) = notification_preferences(app, preferences) else { return Ok(Dispatch::Unavailable); };
    if foreground(prefs.habit_notification_policy) { return Ok(Dispatch::Deferred); }
    let Some(plugin) = app.try_state::<tauri_plugin_notification::Notification<R>>() else { return Ok(Dispatch::Unavailable); };
    if !matches!(plugin.permission_state(), Ok(PermissionState::Granted)) || !service_available() { return Ok(Dispatch::Unavailable); }
    let Some(prefs) = notification_preferences(app, preferences) else { return Ok(Dispatch::Unavailable); };
    let focused = if prefs.habit_notification_policy == HabitNotificationPolicy::Unfocused { window.is_focused().ok() } else { None };
    if defer(prefs.habit_notification_policy, focused) { return Ok(Dispatch::Deferred); }
    let focus = app.state::<MainFocus>();
    with_session(state, session, |g| {
        let grouped = grouped || prefs.habit_notification_policy == HabitNotificationPolicy::Unfocused;
        let attempt = Uuid::new_v4();
        let mut deferred = false;
        let (count, name) = g.editor.habit_claim_notifications(attempt, server_now()?, !grouped && prefs.habit_notification_names, || {
            deferred = !focus.allows(prefs.habit_notification_policy, focused);
            !deferred
        })?;
        if deferred { return Ok(Dispatch::Deferred); }
        if count == 0 { return Ok(Dispatch::Ineligible); }
        let (title, body) = content(prefs.language, grouped, count, name.as_deref());
        let queued = app.notification().builder().title(title).body(body).extra("habitsSession", session.to_string()).show().is_ok();
        // A crash/failure between these operations leaves an uncertain durable
        // attempt that will never be replayed. Don't downgrade the in-app count.
        let _ = g.editor.habit_notification_api_result(attempt, queued);
        Ok(if queued { Dispatch::Queued } else { Dispatch::Failed })
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn foreground_policy_only_defers_unfocused_mode() {
        for focus in [None, Some(true), Some(false)] { assert!(!defer(HabitNotificationPolicy::Always, focus)); }
        assert!(defer(HabitNotificationPolicy::Unfocused, Some(true)));
        assert!(defer(HabitNotificationPolicy::Unfocused, None));
        assert!(!defer(HabitNotificationPolicy::Unfocused, Some(false)));
        let focus = MainFocus::default();
        focus.record(&tauri::WindowEvent::Focused(true));
        assert!(!focus.allows(HabitNotificationPolicy::Unfocused, Some(false)));
        assert!(focus.allows(HabitNotificationPolicy::Always, Some(true)));
        focus.record(&tauri::WindowEvent::Destroyed);
        assert!(!focus.allows(HabitNotificationPolicy::Always, Some(true)));
    }
    #[test]
    fn notification_content_is_generic_unless_individually_opted_in() {
        let name = Some("PRIVATE <habit> & other");
        assert!(!content(Language::En, true, 1, name).1.contains("PRIVATE"));
        assert!(!content(Language::En, false, 2, name).1.contains("PRIVATE"));
        assert_eq!(content(Language::Fa, false, 1, None).1, "موعد یک عادت رسیده است.");
        assert!(content(Language::En, false, 1, name).1.contains("PRIVATE"));
        #[cfg(target_os = "linux")]
        assert!(content(Language::En, false, 1, name).1.contains("&lt;habit&gt; &amp;"));
    }
}
