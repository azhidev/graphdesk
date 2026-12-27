use super::*;

const ID: &str = "graphdesk.habits";

#[test]
fn civil_conversion_scoped_read_ipc_and_acl() {
    let dir = tempfile::tempdir().unwrap();
    let app = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    let main = tauri::WebviewWindowBuilder::new(&app,"main",Default::default()).build().unwrap();
    let opened = invoke(&main,"editor_open",json!({"path":dir.path().join("time.db"),"create":true})).unwrap();
    let token = &opened["token"];
    let civil = json!({"op":"time","timezone":"America/New_York","input":{"kind":"civil","local":"2024-03-10T02:30:17"}});
    assert!(invoke(&main,"habits_request",args(token,civil.clone())).is_err());
    invoke(&main,"extension_configure",json!({"session":token,"extensionId":ID,"enabled":true})).unwrap();
    let result = invoke(&main,"habits_request",args(token,civil.clone())).unwrap();
    assert_eq!(result["type"], "time"); assert_eq!(result["data"]["local"], "2024-03-10T03:30:17");
    assert_eq!(result["data"]["resolution"], "gap");
    assert_eq!(invoke(&main,"habits_request",args(token,json!({"op":"list","limit":10}))).unwrap()["data"], json!([]));
    let later = json!({"op":"time","timezone":"America/New_York","input":{"kind":"instant","instant":1730615417_i64}});
    assert_eq!(invoke(&main,"habits_request",args(token,later)).unwrap()["data"]["instant"], 1730615417_i64);
    let untrusted = tauri::WebviewWindowBuilder::new(&app,"untrusted",Default::default()).build().unwrap();
    for (window,url) in [(&untrusted,"tauri://localhost"),(&main,"https://example.invalid")] {
        assert!(invoke_from(window,"habits_request",args(token,civil.clone()),url).is_err());
    }
    for (key,value) in [("extensionId",json!("graphdesk.tally")),("apiVersion",json!(2))] {
        let mut a = args(token,civil.clone()); a[key] = value;
        assert!(invoke(&main,"habits_request",a).is_err());
    }
    invoke(&main,"extension_configure",json!({"session":token,"extensionId":ID,"enabled":false})).unwrap();
    assert!(invoke(&main,"habits_request",args(token,civil.clone())).is_err());
    invoke(&main,"editor_open",json!({"path":dir.path().join("other-time.db"),"create":true})).unwrap();
    assert_eq!(invoke(&main,"habits_request",args(token,civil)).unwrap_err()["code"], "stale_session");
}

#[test]
fn timezone_defaults_retries_updates_and_graph_independence() {
    use tauri::Manager;
    let dir = tempfile::tempdir().unwrap();
    let app = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    app.state::<crate::preferences::PreferencesState>().0.lock().unwrap().replace(dir.path().join("config"));
    let window = tauri::WebviewWindowBuilder::new(&app,"main",Default::default()).build().unwrap();
    let set_zone = |zone: &str| invoke(&window,"preferences_save",json!({"preferences":{
        "language":"en","calendar":"gregorian","search_mode":"original","habit_timezone":zone
    }})).unwrap();
    set_zone("Asia/Tehran");
    // Introspection does not require or modify an open graph.
    assert_eq!(invoke(&window,"habits_timezone",json!({})).unwrap()["resolved"], "Asia/Tehran");
    let path = dir.path().join("zones.db");
    let opened = invoke(&window,"editor_open",json!({"path":path,"create":true})).unwrap();
    let token = &opened["token"];
    invoke(&window,"extension_configure",json!({"session":token,"extensionId":ID,"enabled":true})).unwrap();
    let request = |r:Value| invoke(&window,"habits_request",args(token,r));
    let id = Uuid::new_v4();
    let definition = json!({"name":"Walk","kind":"positive","schedule":{"anchor":0,"every":1,"unit":"days","mode":"fixed"}});
    let create = json!({"op":"create","input":{"id":id,"definition":definition}});
    let created = request(create.clone()).unwrap();
    assert_eq!(created["data"]["definition"]["schedule"]["timezone"], "Asia/Tehran");
    set_zone("America/New_York");
    assert_eq!(request(create.clone()).unwrap(), created);
    let preserved = request(json!({"op":"update","id":id,"expected_revision":0,"definition":definition})).unwrap();
    assert_eq!(preserved["data"]["definition"]["schedule"]["timezone"], "Asia/Tehran");
    let mut explicit = definition.clone();
    explicit["schedule"]["timezone"] = json!("Europe/Berlin");
    let changed = request(json!({"op":"update","id":id,"expected_revision":1,"definition":explicit})).unwrap();
    assert_eq!(changed["data"]["definition"]["schedule"]["timezone"], "Europe/Berlin");
    let next_create = json!({"op":"create","input":{"id":Uuid::new_v4(),"definition":definition}});
    let next = request(next_create.clone()).unwrap();
    assert_eq!(next["data"]["definition"]["schedule"]["timezone"], "America/New_York");
    // Explicit creates do not require readable preferences or system detection.
    std::fs::write(dir.path().join("config/preferences.json"), "invalid").unwrap();
    assert_eq!(request(next_create).unwrap(), next);
    assert_eq!(invoke(&window,"habits_timezone",json!({})).unwrap()["resolved"], Value::Null);
    assert!(request(json!({"op":"create","input":{"id":Uuid::new_v4(),"definition":explicit}})).is_ok());
    assert!(request(json!({"op":"create","input":{"id":Uuid::new_v4(),"definition":definition}})).is_err());
    let reopened = invoke(&window,"editor_open",json!({"path":path,"create":false})).unwrap();
    let retained = invoke(&window,"habits_request",args(&reopened["token"],json!({"op":"get","id":id}))).unwrap();
    assert_eq!(retained, changed);
    let second = invoke(&window,"editor_open",json!({"path":dir.path().join("other.db"),"create":true})).unwrap();
    invoke(&window,"extension_configure",json!({"session":second["token"],"extensionId":ID,"enabled":true})).unwrap();
    assert_eq!(invoke(&window,"habits_request",args(&second["token"],json!({"op":"list","limit":10}))).unwrap()["data"], json!([]));
    let untrusted = tauri::WebviewWindowBuilder::new(&app,"untrusted",Default::default()).build().unwrap();
    assert!(invoke_from(&untrusted,"habits_timezone",json!({}),"tauri://localhost").is_err());
}

fn args(token: &Value, request: Value) -> Value {
    json!({"session":token,"extensionId":ID,"apiVersion":1,"request":request})
}

#[test]
fn native_notification_scope_and_unavailable_sink_do_not_claim() {
    use tauri::Manager;
    let dir = tempfile::tempdir().unwrap();
    let app = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    app.state::<crate::preferences::PreferencesState>().0.lock().unwrap().replace(dir.path().join("config"));
    let main = tauri::WebviewWindowBuilder::new(&app,"main",Default::default()).build().unwrap();
    let path = dir.path().join("notify.db");
    let opened = invoke(&main,"editor_open",json!({"path":path,"create":true})).unwrap();
    let token = &opened["token"];
    let read = json!({"op":"native_reminders","after":null,"now":10});
    let request = |r| invoke(&main,"habits_request",args(token,r));
    assert!(request(read.clone()).is_err());
    invoke(&main,"extension_configure",json!({"session":token,"extensionId":ID,"enabled":true})).unwrap();
    let id = Uuid::new_v4();
    request(json!({"op":"create","input":{"id":id,"definition":{
        "name":"Private label","kind":"positive","native_notifications":true,
        "schedule":{"anchor":0,"every":1,"unit":"days","timezone":"UTC","mode":"after_completion"}
    }}})).unwrap();
    let before = request(read.clone()).unwrap();
    assert_eq!(before, json!({"type":"native_reminders","data":{"active_count":1,"next_transition":null,"after":id,"exhausted":true,
        "has_opportunities":true}}));
    let send = json!({"op":"dispatch_native","grouped":true});
    // The mock runtime intentionally has no OS plugin registered. A known
    // unavailable sink must leave the candidate eligible on the next scan.
    assert_eq!(request(send.clone()).unwrap(), json!({"type":"native_dispatch","data":"unavailable"}));
    assert_eq!(request(read).unwrap(), before);
    let profile = dir.path().join("config");
    let prefs = invoke(&main,"preferences_load",json!({})).unwrap();
    assert_eq!(prefs["preferences"]["habit_notification_policy"], "always");
    assert_eq!(prefs["preferences"]["habit_notification_names"], false);
    let mut changed = prefs["preferences"].clone();
    changed["habit_notification_policy"] = json!("unfocused");
    changed["habit_notification_names"] = json!(true);
    invoke(&main,"preferences_save",json!({"preferences":changed})).unwrap();
    let restarted = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    restarted.state::<crate::preferences::PreferencesState>().0.lock().unwrap().replace(profile.clone());
    let other_main = tauri::WebviewWindowBuilder::new(&restarted,"main",Default::default()).build().unwrap();
    assert_eq!(invoke(&other_main,"preferences_load",json!({})).unwrap()["preferences"], changed);
    std::fs::write(profile.join("preferences.json"), "invalid JSON").unwrap();
    assert_eq!(invoke(&other_main,"preferences_load",json!({})).unwrap(), json!({"warning":true,"preferences":prefs["preferences"]}));
    assert!(crate::preferences::notification_preferences(restarted.handle(), &restarted.state()).is_none());
    assert!(invoke_from(&main,"habits_request",args(token,send.clone()),"https://example.invalid").is_err());
    invoke(&main,"extension_configure",json!({"session":token,"extensionId":ID,"enabled":false})).unwrap();
    assert!(request(send.clone()).is_err());
    invoke(&main,"editor_open",json!({"path":dir.path().join("other.db"),"create":true})).unwrap();
    assert_eq!(request(send).unwrap_err()["code"], "stale_session");
}

#[test]
fn snooze_ipc_reopen_capability_and_active_summary_contract() {
    let dir = tempfile::tempdir().unwrap();
    let app = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    let main = tauri::WebviewWindowBuilder::new(&app, "main", Default::default()).build().unwrap();
    let path = dir.path().join("snooze.db");
    let opened = invoke(&main, "editor_open", json!({"path":path,"create":true})).unwrap();
    let token = &opened["token"];
    let request = |r: Value| invoke(&main, "habits_request", args(token, r));
    let enable = |enabled| invoke(&main,"extension_configure",json!({"session":token,"extensionId":ID,"enabled":enabled})).unwrap();
    let id = Uuid::new_v4();
    let guard = json!({"habit_id":id,"expected_revision":0,"generation":0,"occurrence":0});
    let choice = json!({"kind":"duration","seconds":900});
    let preview = json!({"op":"snooze_preview","guard":guard,"choice":choice});
    assert!(request(preview.clone()).is_err());
    enable(true);
    request(json!({"op":"create","input":{"id":id,"definition":{
        "name":"Walk","kind":"positive","schedule":{"anchor":0,"every":1,"unit":"days","mode":"after_completion","timezone":"UTC"}
    }}})).unwrap();
    let result = request(preview.clone()).unwrap();
    assert_eq!(result["type"], "snooze_preview");
    let until = result["data"]["effective_until"].as_i64().unwrap();
    let mutate = json!({"op":"snooze","id":Uuid::new_v4(),"guard":guard,"choice":choice,"preview":result["data"]});
    let untrusted = tauri::WebviewWindowBuilder::new(&app,"untrusted",Default::default()).build().unwrap();
    assert!(invoke_from(&untrusted,"habits_request",args(token,mutate.clone()),"tauri://localhost").is_err());
    let mut invalid = preview;
    invalid["choice"]["now"] = json!(0);
    assert!(request(invalid).is_err());
    assert_eq!(request(mutate.clone()).unwrap(), json!({"type":"snooze","data":{"generation":1}}));
    let active = json!({"op":"active_reminders","after":null,"now":until-1});
    let expected = json!({"type":"active_reminders","data":{"active_count":0,"next_transition":until,"after":id,"exhausted":true}});
    assert_eq!(request(active.clone()).unwrap(), expected);
    assert_eq!(request(json!({"op":"reminders","after":null,"now":until-1})).unwrap()["data"]["due_count"], 1);
    enable(false);
    assert!(request(active.clone()).is_err());
    assert!(request(mutate.clone()).is_err());
    enable(true);
    let reopened = invoke(&main, "editor_open", json!({"path":path,"create":false})).unwrap();
    assert_eq!(request(mutate.clone()).unwrap_err()["code"], "stale_session");
    let read = |r| invoke(&main,"habits_request",args(&reopened["token"],r)).unwrap();
    assert_eq!(read(mutate)["data"]["generation"], 1);
    assert_eq!(read(active), expected);
    assert_eq!(read(json!({"op":"active_reminders","after":null,"now":until}))["data"]["active_count"], 1);
}

#[test]
fn reminders_ipc_is_graph_scoped_and_rederived_on_reopen() {
    let dir = tempfile::tempdir().unwrap();
    let app = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    let main = tauri::WebviewWindowBuilder::new(&app, "main", Default::default()).build().unwrap();
    let path = dir.path().join("reminders.db");
    let first = invoke(&main, "editor_open", json!({"path":path,"create":true})).unwrap();
    let token = &first["token"];
    let summary = json!({"op":"reminders","after":null,"now":10});
    let read = |token| invoke(&main, "habits_request", args(token, summary.clone()));
    let enable = |token, enabled| invoke(&main, "extension_configure", json!({"session":token,"extensionId":ID,"enabled":enabled})).unwrap();
    assert!(read(token).is_err());
    enable(token, true);
    let id = Uuid::from_u128(1);
    invoke(&main, "habits_request", args(token, json!({"op":"create","input":{"id":id,"definition":{
        "name":"Walk","kind":"positive","schedule":{"anchor":0,"every":1,"unit":"days","timezone":"UTC"}
    }}}))).unwrap();
    let due = json!({"type":"reminders","data":{"due_count":1,"next_transition":86400,"after":id,"exhausted":true}});
    assert_eq!(read(token).unwrap(), due);
    enable(token, false);
    assert!(read(token).is_err());
    enable(token, true);
    let other = invoke(&main, "editor_open", json!({"path":dir.path().join("other-reminders.db"),"create":true})).unwrap();
    assert_eq!(read(token).unwrap_err()["code"], "stale_session");
    enable(&other["token"], true);
    assert_eq!(read(&other["token"]).unwrap(), json!({"type":"reminders","data":{"due_count":0,"next_transition":null,"after":null,"exhausted":true}}));
    let reopened = invoke(&main, "editor_open", json!({"path":path,"create":false})).unwrap();
    assert_eq!(read(&reopened["token"]).unwrap(), due);
}

#[test]
fn m10_4_analytics_ipc_uses_explicit_time_and_graph_scope() {
    let dir = tempfile::tempdir().unwrap();
    let app = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    let main = tauri::WebviewWindowBuilder::new(&app, "main", Default::default()).build().unwrap();
    let path = dir.path().join("analytics.db");
    let opened = invoke(&main, "editor_open", json!({"path":path,"create":true})).unwrap();
    let token = &opened["token"];
    let request = |r| invoke(&main, "habits_request", args(token, r));
    let enable = |token, enabled| invoke(&main, "extension_configure", json!({"session":token,"extensionId":ID,"enabled":enabled})).unwrap();

    let start = 1_704_067_200_i64; // 2024-01-01T00:00:00Z
    let lapse_at = start + 86_400;
    let now = lapse_at + 1;
    let period = json!({"kind":"custom","start":"2024-01-01","end":"2024-01-02"});
    let insights = json!({"op":"insights","after":null,"period":period,"now":now});
    assert!(request(insights.clone()).is_err());
    enable(token, true);

    let positive = Uuid::from_u128(1);
    let negative = Uuid::from_u128(2);
    let completion = Uuid::from_u128(3);
    let lapse = Uuid::from_u128(4);
    let anchor = crate::habits::server_now().unwrap();
    request(json!({"op":"create","input":{"id":positive,"definition":{
        "name":"Walk","kind":"positive","schedule":{"anchor":anchor,"every":1,"unit":"days","timezone":"UTC","mode":"fixed"}
    }}})).unwrap();
    request(json!({"op":"create","input":{"id":negative,"definition":{
        "name":"Avoid","kind":"negative","schedule":null,"negative_timezone":"America/New_York"
    }}})).unwrap();
    let recorded = request(json!({"op":"record","input":{
        "id":completion,"habit_id":positive,"kind":"completion","occurred_at":crate::habits::server_now().unwrap()
    }})).unwrap();
    request(json!({"op":"record","input":{"id":lapse,"habit_id":negative,"occurred_at":lapse_at}})).unwrap();

    let positive_read = json!({"op":"positive_analytics","id":positive,"period":period,"now":now});
    let positive_result = request(positive_read.clone()).unwrap();
    assert_eq!(positive_result["type"], "positive_analytics");
    assert_eq!(positive_result["data"]["state"], "complete");
    let data = &positive_result["data"]["data"];
    assert_eq!(data["habit_id"], json!(positive));
    assert_eq!(data["name"], "Walk");
    assert_eq!(data["archived"], false);
    assert_eq!(data["mixed_modes"], false);
    assert_eq!(data["today"], "2024-01-02");
    assert_eq!(data["open_date"], Value::Null);
    assert_eq!(data["window"], json!({"timezone":"UTC","start_date":"2024-01-01","end_date":"2024-01-02",
        "start":start,"end":start+2*86_400,"evaluated_at":now}));
    assert_eq!(data["fixed"], Value::Null); // This evaluation predates the definition.
    let positive_now = recorded["data"]["recorded_at"].as_i64().unwrap() + 86_400;
    let finalized = request(json!({"op":"positive_analytics","id":positive,"period":{"kind":"rolling_7"},"now":positive_now})).unwrap();
    assert_eq!(finalized["data"]["data"]["fixed"]["completed"], 1);

    let mut negative_read = json!({"op":"negative_analytics","id":negative,"period":period,"now":lapse_at-1});
    let before = request(negative_read.clone()).unwrap();
    assert_eq!(before["data"]["data"]["last_lapse"], json!({"status":"no_lapse_recorded"}));
    negative_read["now"] = json!(now);
    let negative_result = request(negative_read).unwrap();
    let default_period = request(json!({"op":"negative_analytics","id":negative,"now":now})).unwrap();
    let rolling_30 = request(json!({"op":"negative_analytics","id":negative,"period":{"kind":"rolling_30"},"now":now})).unwrap();
    assert_eq!(default_period, rolling_30);
    assert_eq!(negative_result["type"], "negative_analytics");
    assert_eq!(negative_result["data"]["state"], "complete");
    let data = &negative_result["data"]["data"];
    assert_eq!(data["name"], "Avoid");
    assert_eq!(data["lapses"], json!([{ "event_id": lapse, "occurred_at": lapse_at }]));
    assert_eq!(data["window"]["timezone"], "America/New_York");
    assert_eq!(data["last_lapse"], json!({"status":"recorded","event_id":lapse,"occurred_at":lapse_at,"elapsed_seconds":1}));
    assert!(data["timeline"].as_array().unwrap().contains(&json!({"date":"2024-01-01","count":1})));

    let overview = request(insights.clone()).unwrap();
    assert_eq!(overview["type"], "insights");
    assert_eq!(overview["data"]["exhausted"], true);
    assert_eq!(overview["data"]["items"][0]["analytics"]["kind"], "positive");
    assert_eq!(overview["data"]["items"][1]["analytics"]["kind"], "negative");
    let after = request(json!({"op":"insights","after":positive,"period":period,"now":now})).unwrap();
    let items = after["data"]["items"].as_array().unwrap();
    assert_eq!(items.len(), 1);
    assert_eq!(items[0]["habit_id"], json!(negative));
    assert_eq!(request(json!({"op":"events","habit_id":positive,"limit":10})).unwrap()["data"], json!([recorded["data"]]));

    let mut invalid_period = positive_read.clone();
    invalid_period["period"]["start"] = json!("2024-02-30");
    assert_eq!(request(invalid_period).unwrap_err()["code"], "invalid");
    enable(token, false);
    assert!(request(insights.clone()).is_err());
    assert!(request(positive_read.clone()).is_err());
    enable(token, true);
    let other = invoke(&main, "editor_open", json!({"path":dir.path().join("other-analytics.db"),"create":true})).unwrap();
    assert_eq!(request(insights.clone()).unwrap_err()["code"], "stale_session");
    enable(&other["token"], true);
    assert_eq!(invoke(&main, "habits_request", args(&other["token"], insights.clone())).unwrap()["data"]["items"], json!([]));
    let reopened = invoke(&main, "editor_open", json!({"path":path,"create":false})).unwrap();
    assert_eq!(invoke(&main, "habits_request", args(&reopened["token"], insights)).unwrap(), overview);
}

#[test]
fn m10_4_timeliness_ipc_receipt_guards_and_persistence() {
    let dir = tempfile::tempdir().unwrap();
    let app = app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    let main = tauri::WebviewWindowBuilder::new(&app, "main", Default::default()).build().unwrap();
    let path = dir.path().join("timeliness.db");
    let opened = invoke(&main, "editor_open", json!({"path":path,"create":true})).unwrap();
    let token = &opened["token"];
    let request = |r| invoke(&main, "habits_request", args(token, r));
    let enable = |enabled| invoke(&main, "extension_configure", json!({"session":token,"extensionId":ID,"enabled":enabled})).unwrap();
    let habit = Uuid::from_u128(1);
    let event = Uuid::from_u128(2);
    let read = json!({"op":"timeliness","event_id":event});
    let set = |event_revision, revision, answer| json!({"op":"set_timeliness","input":{
        "event_id":event,"expected_event_revision":event_revision,"expected_revision":revision,"answer":answer
    }});
    assert!(request(read.clone()).is_err());
    enable(true);
    let created = request(json!({"op":"create","input":{"id":habit,"definition":{
        "name":"Walk","kind":"positive","due_clock":"08:00",
        "schedule":{"anchor":0,"every":1,"unit":"days","timezone":"UTC","mode":"after_completion"}
    }}})).unwrap();
    assert_eq!(created["data"]["definition"]["due_clock"], "08:00:00");
    let recorded = request(json!({"op":"record","input":{
        "id":event,"habit_id":habit,"kind":"completion","occurred_at":100
    }})).unwrap();
    assert!(recorded["data"]["recorded_at"].as_i64().unwrap() > 100);
    let status = |event_revision, eligible, revision, answer| json!({"type":"timeliness","data":{
        "event_id":event,"event_revision":event_revision,"eligible":eligible,"revision":revision,"answer":answer
    }});
    assert_eq!(request(read.clone()).unwrap(), status(0, true, 0, "unknown"));

    let untrusted = tauri::WebviewWindowBuilder::new(&app, "untrusted", Default::default()).build().unwrap();
    for (window, url) in [(&untrusted, "tauri://localhost"), (&main, "https://example.invalid")] {
        let error = invoke_from(window, "habits_request", args(token, set(0, 0, "on_time")), url).unwrap_err();
        assert!(error.as_str().unwrap().contains("not allowed"), "{error}");
    }
    let mut wrong_api = args(token, set(0, 0, "on_time"));
    wrong_api["apiVersion"] = json!(2);
    assert_eq!(invoke(&main, "habits_request", wrong_api).unwrap_err()["code"], "invalid");
    assert_eq!(request(set(0, 0, "on_time")).unwrap(), json!({"type":"set_timeliness","data":{
        "event_id":event,"revision":1,"answer":"on_time"
    }}));
    assert_eq!(request(set(0, 0, "late")).unwrap_err()["code"], "conflict");
    assert_eq!(request(read.clone()).unwrap(), status(0, true, 1, "on_time"));
    let events = request(json!({"op":"events","habit_id":habit,"limit":10})).unwrap();
    assert_eq!(events["data"], json!([recorded["data"]]));

    request(json!({"op":"correct","event_id":event,"expected_revision":0,"voided":true})).unwrap();
    assert_eq!(request(set(0, 1, "late")).unwrap_err()["code"], "conflict");
    assert_eq!(request(set(1, 1, "late")).unwrap_err()["code"], "invalid");
    assert_eq!(request(read.clone()).unwrap(), status(1, false, 1, "on_time"));
    enable(false);
    assert!(request(read.clone()).is_err());
    assert!(request(set(1, 1, "late")).is_err());
    enable(true);
    let reopened = invoke(&main, "editor_open", json!({"path":path,"create":false})).unwrap();
    assert_eq!(request(set(1, 1, "late")).unwrap_err()["code"], "stale_session");
    assert_eq!(invoke(&main, "habits_request", args(&reopened["token"], read)).unwrap(), status(1, false, 1, "on_time"));
}

#[test]
fn m10_typed_habits_receipt_cas_reopen_and_editor_history() {
    let dir=tempfile::tempdir().unwrap(); let path=dir.path().join("habits.db");
    let app=app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    let window=tauri::WebviewWindowBuilder::new(&app,"main",Default::default()).build().unwrap();
    let opened=invoke(&window,"editor_open",json!({"path":path,"create":true})).unwrap(); let token=&opened["token"];
    let request=|r:Value|invoke(&window,"habits_request",args(token,r));
    assert!(request(json!({"op":"list","limit":10})).is_err());
    invoke(&window,"extension_configure",json!({"session":token,"extensionId":ID,"enabled":true})).unwrap();
    let page=invoke(&window,"editor_create_page",json!({"session":token,"title":"Keep history"})).unwrap();
    let edit=invoke(&window,"editor_apply",json!({"session":token,"pageId":page["id"],"action":{"kind":"append"}})).unwrap();
    let block=&edit["changed"][0]["id"];
    invoke(&window,"editor_apply",json!({"session":token,"pageId":page["id"],"action":{"kind":"save","id":block,"expected":"","content":"retained"}})).unwrap();
    let id=Uuid::new_v4(); let event_id=Uuid::new_v4();
    let definition=json!({"name":"Avoid","kind":"negative","schedule":null});
    let create=json!({"op":"create","input":{"id":id,"definition":definition}});
    let created=request(create.clone()).unwrap(); assert_eq!(created["type"],"habit");
    assert_eq!(request(create).unwrap(),created);
    let input=json!({"id":event_id,"habit_id":id,"occurred_at":10}); // default negative lapse
    let event=request(json!({"op":"record","input":input})).unwrap();
    assert_eq!(event["type"],"event"); assert_eq!(event["data"]["kind"],"lapse");
    assert!(event["data"]["recorded_at"].as_i64().unwrap()>10);
    assert_eq!(request(json!({"op":"record","input":input})).unwrap(),event);
    assert!(request(json!({"op":"record","input":{"id":Uuid::new_v4(),"habit_id":id,"occurred_at":10,"recorded_at":11}})).is_err());
    let corrected=request(json!({"op":"correct","event_id":event_id,"expected_revision":0,"voided":true})).unwrap();
    assert_eq!(request(json!({"op":"record","input":input})).unwrap(),corrected);
    assert_eq!(request(json!({"op":"correct","event_id":event_id,"expected_revision":0,"voided":false})).unwrap_err()["code"],"conflict");
    assert_eq!(request(json!({"op":"status","id":id,"now":100})).unwrap()["data"]["negative"]["last_lapse"],Value::Null);
    let archived=json!({"name":"Avoid","kind":"negative","schedule":null,"archived":true});
    request(json!({"op":"update","id":id,"expected_revision":0,"definition":archived})).unwrap();
    assert_eq!(request(json!({"op":"record","input":input})).unwrap(),corrected);
    let undone=invoke(&window,"editor_history",json!({"session":token,"pageId":page["id"],"redo":false})).unwrap();
    assert_eq!(undone["changed"][0]["content"],"");
    let reopened=invoke(&window,"editor_open",json!({"path":path,"create":false})).unwrap();
    assert_eq!(request(json!({"op":"list","limit":10})).unwrap_err()["code"],"stale_session");
    let history=invoke(&window,"habits_request",args(&reopened["token"],json!({"op":"events","habit_id":id,"limit":10}))).unwrap();
    assert_eq!(history["type"],"events"); assert_eq!(history["data"],json!([corrected["data"].clone()]));
}

#[test]
fn m10_session_registry_api_graph_isolation_and_acl() {
    let dir=tempfile::tempdir().unwrap();
    let app=app_builder(mock_builder()).build(tauri::generate_context!()).unwrap();
    let main=tauri::WebviewWindowBuilder::new(&app,"main",Default::default()).build().unwrap();
    let request=json!({"op":"list","limit":10});
    assert_eq!(invoke(&main,"habits_request",args(&json!(Uuid::new_v4()),request.clone())).unwrap_err()["code"],"stale_session");
    let first=invoke(&main,"editor_open",json!({"path":dir.path().join("one.db"),"create":true})).unwrap();
    invoke(&main,"extension_configure",json!({"session":first["token"],"extensionId":ID,"enabled":true})).unwrap();
    for extension in ["graphdesk.tally","other.extension","Graphdesk.habits"] {
        let mut a=args(&first["token"],request.clone()); a["extensionId"]=json!(extension);
        assert!(invoke(&main,"habits_request",a).is_err());
    }
    for version in [json!(0),json!(2),json!(-1),json!(1.5),json!("1")] {
        let mut a=args(&first["token"],request.clone()); a["apiVersion"]=version;
        assert!(invoke(&main,"habits_request",a).is_err());
    }
    let untrusted=tauri::WebviewWindowBuilder::new(&app,"untrusted",Default::default()).build().unwrap();
    for (window,url) in [(&untrusted,"tauri://localhost"),(&main,"https://example.invalid")] {
        let error=invoke_from(window,"habits_request",args(&first["token"],request.clone()),url).unwrap_err();
        assert!(error.as_str().unwrap().contains("not allowed"),"{error}");
    }
    let second=invoke(&main,"editor_open",json!({"path":dir.path().join("two.db"),"create":true})).unwrap();
    assert_eq!(invoke(&main,"habits_request",args(&first["token"],request.clone())).unwrap_err()["code"],"stale_session");
    assert!(invoke(&main,"habits_request",args(&second["token"],request.clone())).is_err());
    invoke(&main,"extension_configure",json!({"session":second["token"],"extensionId":ID,"enabled":true})).unwrap();
    assert_eq!(invoke(&main,"habits_request",args(&second["token"],request)).unwrap(),json!({"type":"habits","data":[]}));
}
