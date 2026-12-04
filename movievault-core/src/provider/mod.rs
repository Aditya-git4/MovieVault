pub mod crypto;
pub mod session;

use crate::types::{MovieSummary, ResolveError, StreamInfo, Subtitle};
use base64::Engine;
use crypto::{build_signed_headers, generate_client_info_and_ua, random_spoofed_ip};
use reqwest::Response;
use serde_json::{json, Value};
use session::MovieBoxSession;
use std::collections::{HashMap, HashSet};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, RwLock};

const STREAM_REFERER: &str = "https://sportslive.wine";

const HOST_POOL: &[&str] = &[
    "https://api.moviebox.ph",
    "https://api6.aoneroom.com",
    "https://api5.aoneroom.com",
    "https://api4.aoneroom.com",
    "https://api4sg.aoneroom.com",
    "https://api3.aoneroom.com",
    "https://api6sg.aoneroom.com",
    "https://api.inmoviebox.com",
];

const RETRY_STATUS_CODES: &[u16] = &[403, 406, 407, 429, 500, 502, 503, 504];

#[derive(Debug, Clone)]
pub struct AudioTrackOption {
    pub subject_id: String,
    pub language: String,
    pub label: String,
}

#[derive(Debug, Clone)]
pub struct SeasonMeta {
    pub season_number: usize,
    pub episode_count: usize,
}

#[derive(Debug, Clone)]
pub struct SubjectMetadata {
    pub subject_id: String,
    pub title: String,
    pub is_series: bool,
    pub seasons: Vec<SeasonMeta>,
    pub dubs: Vec<AudioTrackOption>,
}

#[derive(thiserror::Error, Debug)]
enum ScraperError {
    #[error("Reqwest error: {0}")]
    Reqwest(#[from] reqwest::Error),
    #[error("API error status: {0}")]
    ApiStatus(u16),
    #[error("All hosts exhausted")]
    HostsExhausted,
    #[error("JSON error: {0}")]
    Json(#[from] serde_json::Error),
    #[error("Missing expected token")]
    MissingToken,
}

impl From<ScraperError> for ResolveError {
    fn from(err: ScraperError) -> Self {
        match err {
            ScraperError::Reqwest(e) => ResolveError::Network(e.to_string()),
            ScraperError::ApiStatus(401 | 403) => ResolveError::AuthExpired,
            ScraperError::ApiStatus(404) => ResolveError::NotFound,
            ScraperError::ApiStatus(s) => ResolveError::Network(format!("HTTP status {s}")),
            ScraperError::HostsExhausted => {
                ResolveError::Network("All upstream hosts exhausted".to_string())
            }
            ScraperError::Json(e) => ResolveError::Parse(e.to_string()),
            ScraperError::MissingToken => ResolveError::AuthExpired,
        }
    }
}

pub struct MovieBoxProvider {
    runtime: tokio::runtime::Runtime,
    client: reqwest::Client,
    session: Arc<RwLock<Option<MovieBoxSession>>>,
    init_lock: Arc<tokio::sync::Mutex<()>>,
    active_base_idx: Arc<AtomicUsize>,
    user_agent: String,
    client_info: String,
    spoofed_ip: String,
}

impl MovieBoxProvider {
    pub fn new() -> anyhow::Result<Self> {
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .enable_all()
            .build()?;

        let client = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(12))
            .connect_timeout(std::time::Duration::from_secs(3))
            .tcp_keepalive(std::time::Duration::from_secs(30))
            .pool_idle_timeout(std::time::Duration::from_secs(90))
            .pool_max_idle_per_host(4)
            .build()?;

        let (user_agent, client_info) = generate_client_info_and_ua();
        let spoofed_ip = random_spoofed_ip();

        Ok(Self {
            runtime,
            client,
            session: Arc::new(RwLock::new(None)),
            init_lock: Arc::new(tokio::sync::Mutex::new(())),
            active_base_idx: Arc::new(AtomicUsize::new(0)),
            user_agent,
            client_info,
            spoofed_ip,
        })
    }

    pub fn search(&self, query: &str) -> Result<Vec<MovieSummary>, ResolveError> {
        self.runtime.block_on(self.search_async(query))
    }

    pub fn resolve(
        &self,
        subject_id: &str,
        quality: &str,
        episode: Option<&str>,
    ) -> Result<StreamInfo, ResolveError> {
        self.runtime
            .block_on(self.resolve_async(subject_id, quality, episode))
    }

    async fn search_async(&self, query: &str) -> Result<Vec<MovieSummary>, ResolveError> {
        let payload = json!({
            "keyword": query,
            "page": 1,
            "perPage": 15,
            "subjectType": 0
        });
        log::info!("search_async: query='{}'", query);
        let val = self
            .post("/wefeed-mobile-bff/subject-api/search/v2", &payload)
            .await
            .map_err(|e| {
                log::error!("search_async request failed: {e}");
                ResolveError::from(e)
            })?;

        parse_search_results(&val).map_err(|e| {
            log::error!("search_async parse failed: {e}");
            e
        })
    }

    pub fn fetch_subject_metadata(
        &self,
        subject_id: &str,
    ) -> Result<SubjectMetadata, ResolveError> {
        self.runtime
            .block_on(self.fetch_subject_metadata_async(subject_id))
    }

    async fn fetch_subject_metadata_async(
        &self,
        subject_id: &str,
    ) -> Result<SubjectMetadata, ResolveError> {
        let path = format!("/wefeed-mobile-bff/subject-api/get?subjectId={subject_id}");
        let val = self.get(&path).await.map_err(ResolveError::from)?;
        Ok(parse_subject_metadata(subject_id, &val))
    }

    async fn resolve_async(
        &self,
        subject_id: &str,
        quality: &str,
        episode: Option<&str>,
    ) -> Result<StreamInfo, ResolveError> {
        let (se, ep) = parse_season_episode(episode);
        let play_info_path = if se == 0 && ep == 0 {
            format!("/wefeed-mobile-bff/subject-api/play-info/v2?subjectId={subject_id}&isVip=true")
        } else {
            format!(
                "/wefeed-mobile-bff/subject-api/play-info/v2?subjectId={subject_id}&se={se}&ep={ep}&isVip=true"
            )
        };

        let val = self
            .get(&play_info_path)
            .await
            .map_err(ResolveError::from)?;

        let mut info = parse_stream_info(&val, quality, &self.user_agent);

        // If play-info/v2 returned a 15-min preview cap or failed, inspect /subject-api/get resourceDetectors for direct full-length CDN MP4 streams.
        let is_preview_limited = val
            .get("limited")
            .and_then(|v| v.as_bool())
            .unwrap_or(false)
            || val
                .get("data")
                .and_then(|d| d.get("limited"))
                .and_then(|v| v.as_bool())
                .unwrap_or(false);

        if info.is_none() || is_preview_limited {
            let get_path = format!("/wefeed-mobile-bff/subject-api/get?subjectId={subject_id}");
            if let Ok(detail_val) = self.get(&get_path).await {
                if let Some(detector_stream) =
                    parse_resource_detector_stream(&detail_val, quality, &self.user_agent)
                {
                    info = Some(detector_stream);
                }
            }
        }

        let info = info.ok_or(ResolveError::NotFound)?;
        println!("RUST DEBUG: Resolved URL: {}", info.stream_url);
        println!("RUST DEBUG: Cookies: {}", info.cookies);
        log::info!(
            "resolve_async: url='{}', type='{}', has_cookies={}, headers={:?}",
            info.stream_url,
            info.stream_type,
            !info.cookies.is_empty(),
            info.headers.keys().collect::<Vec<_>>()
        );
        Ok(info)
    }

    async fn ensure_session(&self) -> Result<String, ScraperError> {
        if let Some(session) = self
            .session
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .as_ref()
        {
            if session.is_valid() {
                return Ok(session.token.clone());
            }
        }

        let _guard = self.init_lock.lock().await;

        if let Some(session) = self
            .session
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .as_ref()
        {
            if session.is_valid() {
                return Ok(session.token.clone());
            }
        }

        let session = self.fetch_fresh_session().await?;
        let token = session.token.clone();

        let mut write_guard = self.session.write().unwrap_or_else(|e| e.into_inner());
        *write_guard = Some(session);

        Ok(token)
    }

    async fn fetch_fresh_session(&self) -> Result<MovieBoxSession, ScraperError> {
        let path = "/wefeed-mobile-bff/user-api/visitor-login";
        let body_str = "{}";
        let val = self
            .request_hosts("POST", path, Some(body_str), None)
            .await?;

        let token = val
            .get("token")
            .and_then(|t| t.as_str())
            .filter(|t| !t.trim().is_empty())
            .ok_or(ScraperError::MissingToken)?;

        let explicit_uid = val.get("uid").or_else(|| val.get("userId")).and_then(|v| {
            v.as_str()
                .map(|s| s.to_string())
                .or_else(|| v.as_i64().map(|n| n.to_string()))
        });

        Ok(MovieBoxSession::from_token_and_payload(
            token.to_string(),
            explicit_uid,
        ))
    }

    fn invalidate_session(&self) {
        let mut write_guard = self.session.write().unwrap_or_else(|e| e.into_inner());
        *write_guard = None;
    }

    async fn absorb_x_user(&self, headers: &reqwest::header::HeaderMap) {
        let Some(x_user_val) = headers.get("x-user") else {
            return;
        };
        let Ok(x_user_str) = x_user_val.to_str() else {
            return;
        };
        let Ok(json): Result<Value, _> = serde_json::from_str(x_user_str) else {
            return;
        };
        let Some(token) = json.get("token").and_then(|t| t.as_str()) else {
            return;
        };
        if !token.is_empty() {
            let uid = json
                .get("uid")
                .or_else(|| json.get("userId"))
                .and_then(|v| {
                    v.as_str()
                        .map(|s| s.to_string())
                        .or_else(|| v.as_i64().map(|n| n.to_string()))
                });
            let session = MovieBoxSession::from_token_and_payload(token.to_string(), uid);
            let mut write_guard = self.session.write().unwrap_or_else(|e| e.into_inner());
            *write_guard = Some(session);
        }
    }

    async fn get(&self, path_and_query: &str) -> Result<Value, ScraperError> {
        self.request("GET", path_and_query, None).await
    }

    async fn post(&self, path_and_query: &str, body: &Value) -> Result<Value, ScraperError> {
        let body_str = serde_json::to_string(body)?;
        self.request("POST", path_and_query, Some(&body_str)).await
    }

    async fn request(
        &self,
        method: &str,
        path_and_query: &str,
        body: Option<&str>,
    ) -> Result<Value, ScraperError> {
        let token = self.ensure_session().await?;

        match self
            .request_hosts(method, path_and_query, body, Some(&token))
            .await
        {
            Err(ScraperError::ApiStatus(401 | 403)) => {
                self.invalidate_session();
                let fresh_token = self.ensure_session().await?;
                self.request_hosts(method, path_and_query, body, Some(&fresh_token))
                    .await
            }
            Err(ScraperError::HostsExhausted) => {
                self.invalidate_session();
                let fresh_token = self.ensure_session().await?;
                self.request_hosts(method, path_and_query, body, Some(&fresh_token))
                    .await
            }
            result => result,
        }
    }

    async fn request_hosts(
        &self,
        method: &str,
        path_and_query: &str,
        body: Option<&str>,
        auth_token: Option<&str>,
    ) -> Result<Value, ScraperError> {
        let start_idx = self.active_base_idx.load(Ordering::Relaxed);
        let mut backoff_ms: u64 = 50;

        for i in 0..HOST_POOL.len() {
            if i > 0 {
                tokio::time::sleep(std::time::Duration::from_millis(backoff_ms)).await;
                backoff_ms = 50;
            }
            let idx = (start_idx + i) % HOST_POOL.len();
            let base = HOST_POOL[idx];
            let url = format!("{}{}", base, path_and_query);
            log::info!("request_hosts: {} {}", method, url);

            let headers = build_signed_headers(
                method,
                &url,
                body,
                auth_token,
                &self.user_agent,
                &self.client_info,
                &self.spoofed_ip,
            );

            let mut builder = match method {
                "POST" => self.client.post(&url),
                _ => self.client.get(&url),
            };

            builder = builder.headers(headers);
            if let Some(b) = body {
                builder = builder.body(b.to_string());
            }

            match builder.send().await {
                Ok(resp) => {
                    self.absorb_x_user(resp.headers()).await;
                    let status = resp.status().as_u16();

                    if RETRY_STATUS_CODES.contains(&status) {
                        log::error!("request_hosts: {} returned retryable status {}", url, status);
                        self.active_base_idx
                            .store((idx + 1) % HOST_POOL.len(), Ordering::Relaxed);
                        if status == 429 {
                            backoff_ms = resp
                                .headers()
                                .get(reqwest::header::RETRY_AFTER)
                                .and_then(|v| v.to_str().ok())
                                .and_then(|v| v.parse::<u64>().ok())
                                .map(|secs| secs.saturating_mul(1000).min(3000))
                                .unwrap_or(400);
                        }
                        continue;
                    }

                    self.active_base_idx.store(idx, Ordering::Relaxed);

                    match self.parse_response(resp).await {
                        Ok(val) => return Ok(val),
                        Err(e) => {
                            log::error!("request_hosts: {} parse_response error: {}", url, e);
                            continue;
                        }
                    }
                }
                Err(e) => {
                    log::error!("request_hosts: {} transport error: {}", url, e);
                    self.active_base_idx
                        .store((idx + 1) % HOST_POOL.len(), Ordering::Relaxed);
                    continue;
                }
            }
        }

        Err(ScraperError::HostsExhausted)
    }

    async fn parse_response(&self, resp: Response) -> Result<Value, ScraperError> {
        let status = resp.status();
        let raw_text = resp.text().await?;
        log::info!("HTTP {} response body: {}", status.as_u16(), raw_text);

        if !status.is_success() {
            return Err(ScraperError::ApiStatus(status.as_u16()));
        }

        let body_val: Value = serde_json::from_str(&raw_text)?;

        if let Some(data) = body_val.get("data") {
            Ok(data.clone())
        } else {
            Ok(body_val)
        }
    }
}

fn parse_season_episode(episode: Option<&str>) -> (usize, usize) {
    let Some(raw) = episode.map(str::trim).filter(|s| !s.is_empty()) else {
        return (0, 0);
    };
    if let Some((s, e)) = raw.split_once('x').or_else(|| raw.split_once(':')) {
        let se = s.trim().parse::<usize>().unwrap_or(1);
        let ep = e.trim().parse::<usize>().unwrap_or(1);
        return (se, ep);
    }
    if let Ok(ep) = raw.parse::<usize>() {
        return (1, ep);
    }
    (0, 0)
}

fn parse_search_results(payload: &Value) -> Result<Vec<MovieSummary>, ResolveError> {
    let results_arr = payload
        .get("data")
        .and_then(|d| d.get("results"))
        .or_else(|| payload.get("results"))
        .and_then(|r| r.as_array());

    if let Some(arr) = results_arr {
        if arr.is_empty() {
            return Ok(Vec::new());
        }
    }

    let subjects = results_arr
        .and_then(|arr| arr.first())
        .and_then(|first| first.get("subjects"))
        .and_then(|s| s.as_array())
        .or_else(|| {
            payload
                .get("data")
                .and_then(|d| d.get("list"))
                .or_else(|| payload.get("list"))
                .and_then(|l| l.as_array())
        });

    let Some(list) = subjects else {
        return Err(ResolveError::Parse(
            "Unexpected search response: missing results/list".to_string(),
        ));
    };

    let mut seen_ids = HashSet::new();
    Ok(list
        .iter()
        .filter_map(|s| {
            let id = s.get("subjectId").or_else(|| s.get("id")).and_then(|v| {
                v.as_i64()
                    .map(|n| n.to_string())
                    .or_else(|| v.as_str().map(|st| st.to_string()))
            })?;
            if id.is_empty() || !seen_ids.insert(id.clone()) {
                return None;
            }
            let title = s
                .get("title")
                .or_else(|| s.get("name"))
                .and_then(|t| t.as_str())
                .unwrap_or("Unknown")
                .to_string();
            let year = s
                .get("releaseDate")
                .or_else(|| s.get("year"))
                .or_else(|| s.get("releaseInfo"))
                .and_then(|y| y.as_str())
                .map(|raw| raw.chars().take(4).collect::<String>())
                .unwrap_or_default();
            let poster_url = s
                .get("cover")
                .and_then(|c| c.get("url"))
                .or_else(|| s.get("coverUrl"))
                .or_else(|| s.get("poster"))
                .or_else(|| s.get("pic"))
                .and_then(|u| u.as_str())
                .unwrap_or("")
                .to_string();
            Some(MovieSummary {
                id,
                title,
                year,
                poster_url,
            })
        })
        .collect())
}

pub fn parse_subject_metadata(subject_id: &str, payload: &Value) -> SubjectMetadata {
    let data = payload.get("data").unwrap_or(payload);
    let subject = data.get("subject").unwrap_or(data);

    let title = subject
        .get("title")
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();

    let subject_type = subject
        .get("subjectType")
        .and_then(|v| v.as_i64())
        .unwrap_or(1);

    let seasons = parse_seasons(data);
    let is_series = subject_type == 2 || seasons.iter().any(|s| s.episode_count > 0);
    let dubs = parse_dubs(subject_id, data);

    SubjectMetadata {
        subject_id: subject_id.to_string(),
        title,
        is_series,
        seasons,
        dubs,
    }
}

pub fn parse_dubs(default_subject_id: &str, data: &Value) -> Vec<AudioTrackOption> {
    let mut options = Vec::new();
    let mut seen_ids = HashSet::new();

    let dub_arrays = [
        data.get("dubs").and_then(|v| v.as_array()),
        data.get("subject")
            .and_then(|s| s.get("dubs"))
            .and_then(|v| v.as_array()),
        data.get("resource")
            .and_then(|r| r.get("dubs"))
            .and_then(|v| v.as_array()),
    ];

    for arr in dub_arrays.into_iter().flatten() {
        for item in arr {
            let sid = item
                .get("subjectId")
                .or_else(|| item.get("id"))
                .and_then(|v| {
                    v.as_str()
                        .map(|s| s.to_string())
                        .or_else(|| v.as_i64().map(|n| n.to_string()))
                })
                .unwrap_or_default();
            if sid.is_empty() || !seen_ids.insert(sid.clone()) {
                continue;
            }
            let lan_name = item
                .get("lanName")
                .or_else(|| item.get("language"))
                .or_else(|| item.get("name"))
                .and_then(|v| v.as_str())
                .unwrap_or("Original")
                .trim()
                .to_string();
            let lan_code = item
                .get("lanCode")
                .or_else(|| item.get("lan"))
                .and_then(|v| v.as_str())
                .unwrap_or(&lan_name)
                .trim()
                .to_string();

            options.push(AudioTrackOption {
                subject_id: sid,
                language: if lan_code.is_empty() {
                    lan_name.clone()
                } else {
                    lan_code
                },
                label: if lan_name.is_empty() {
                    "Original Audio".to_string()
                } else {
                    lan_name
                },
            });
        }
    }

    if !default_subject_id.is_empty() && seen_ids.insert(default_subject_id.to_string()) {
        options.insert(
            0,
            AudioTrackOption {
                subject_id: default_subject_id.to_string(),
                language: "orig".to_string(),
                label: "Original Audio".to_string(),
            },
        );
    }

    options
}

pub fn parse_seasons(data: &Value) -> Vec<SeasonMeta> {
    let seasons_arr = data
        .get("resource")
        .and_then(|r| r.get("seasons"))
        .and_then(|s| s.as_array())
        .or_else(|| data.get("seasons").and_then(|s| s.as_array()));

    let Some(arr) = seasons_arr else {
        return Vec::new();
    };

    arr.iter()
        .filter_map(|item| {
            let se = item
                .get("se")
                .or_else(|| item.get("season"))
                .and_then(|v| v.as_u64())
                .unwrap_or(0) as usize;
            if se == 0 {
                return None;
            }
            let max_ep = item
                .get("maxEp")
                .or_else(|| item.get("epCount"))
                .or_else(|| item.get("totalEp"))
                .and_then(|v| v.as_u64())
                .unwrap_or(0) as usize;
            let all_ep_count = item
                .get("allEp")
                .and_then(|v| v.as_str())
                .map(|s| {
                    s.split(',')
                        .filter_map(|p| p.trim().parse::<usize>().ok())
                        .max()
                        .unwrap_or(0)
                })
                .unwrap_or(0);
            let ep_count = max_ep.max(all_ep_count);
            if ep_count == 0 {
                return None;
            }
            Some(SeasonMeta {
                season_number: se,
                episode_count: ep_count,
            })
        })
        .collect()
}

fn parse_resource_detector_stream(
    payload: &Value,
    requested_quality: &str,
    user_agent: &str,
) -> Option<StreamInfo> {
    let data = payload.get("data").unwrap_or(payload);
    let detectors = data
        .get("resourceDetectors")
        .or_else(|| data.get("resource").and_then(|r| r.get("resourceDetectors")))
        .and_then(|v| v.as_array())?;

    let target_res = requested_quality
        .trim()
        .trim_end_matches(|c: char| !c.is_ascii_digit())
        .to_string();

    let mut fallback: Option<StreamInfo> = None;
    for det in detectors {
        let url = det
            .get("url")
            .or_else(|| det.get("playUrl"))
            .or_else(|| det.get("downloadUrl"))
            .and_then(|u| u.as_str())
            .unwrap_or("");
        if !url.starts_with("http") || is_deprecation_notice_url(url) {
            continue;
        }
        let mut headers = HashMap::new();
        headers.insert("Referer".to_string(), STREAM_REFERER.to_string());
        headers.insert("User-Agent".to_string(), user_agent.to_string());
        let stream_type = detect_stream_type(
            url,
            det.get("format").and_then(|f| f.as_str()).unwrap_or("mp4"),
        );
        let info = StreamInfo {
            stream_url: url.to_string(),
            stream_type,
            cookies: String::new(),
            headers,
            subtitles: parse_subtitles(data),
            expires_at: 0,
        };
        let res_str = det
            .get("resolution")
            .or_else(|| det.get("resolutions"))
            .and_then(|r| {
                r.as_str()
                    .map(|s| s.to_string())
                    .or_else(|| r.as_i64().map(|n| n.to_string()))
            })
            .unwrap_or_default();
        if !target_res.is_empty() && res_str.contains(&target_res) {
            return Some(info);
        }
        if fallback.is_none() {
            fallback = Some(info);
        }
    }
    fallback
}

fn parse_stream_info(payload: &Value, requested_quality: &str, user_agent: &str) -> Option<StreamInfo> {
    let data = payload.get("data").unwrap_or(payload);
    let streams = data.get("streams").and_then(|s| s.as_array())?;

    let target_res = requested_quality
        .trim()
        .trim_end_matches(|c: char| !c.is_ascii_digit())
        .to_string();

    let subtitles = parse_subtitles(data);

    let mut fallback: Option<StreamInfo> = None;

    for stream in streams {
        let sign_cookie = stream
            .get("signCookie")
            .and_then(|c| c.as_str())
            .unwrap_or("");
        let stream_cookie = stream
            .get("cookie")
            .or_else(|| stream.get("cookies"))
            .and_then(|c| c.as_str())
            .unwrap_or("");
        let data_sign_cookie = data
            .get("signCookie")
            .and_then(|c| c.as_str())
            .unwrap_or("");
        let raw_url = stream.get("url").and_then(|u| u.as_str()).unwrap_or("");

        let clean_cookie = normalize_cookie_header(&[sign_cookie, stream_cookie, data_sign_cookie]);

        let playable_url = resolve_dash_manifest_from_policy(&clean_cookie)
            .or_else(|| resolve_dash_manifest_from_policy(sign_cookie))
            .or_else(|| {
                if is_deprecation_notice_url(raw_url) || !raw_url.starts_with("http") {
                    None
                } else {
                    Some(raw_url.to_string())
                }
            });

        let Some(stream_url) = playable_url else {
            continue;
        };

        let mut headers = HashMap::new();
        headers.insert("Referer".to_string(), STREAM_REFERER.to_string());
        headers.insert("User-Agent".to_string(), user_agent.to_string());

        let stream_type = detect_stream_type(
            &stream_url,
            stream.get("format").and_then(|f| f.as_str()).unwrap_or(""),
        );

        let info = StreamInfo {
            stream_url,
            stream_type,
            cookies: clean_cookie,
            headers,
            subtitles: subtitles.clone(),
            expires_at: 0,
        };

        let resolutions = stream
            .get("resolutions")
            .or_else(|| data.get("displayResolutions"))
            .and_then(|r| r.as_str())
            .unwrap_or("");

        if !target_res.is_empty()
            && resolutions
                .split(',')
                .any(|r| r.trim() == target_res.as_str())
        {
            return Some(info);
        }

        if fallback.is_none() {
            fallback = Some(info);
        }
    }

    fallback
}

fn normalize_cookie_header(sources: &[&str]) -> String {
    let mut seen = HashSet::new();
    let mut parts = Vec::new();
    for source in sources {
        for raw_part in source.split([';', '\n']) {
            let trimmed = raw_part.trim();
            if trimmed.is_empty() {
                continue;
            }
            if seen.insert(trimmed.to_string()) {
                parts.push(trimmed.to_string());
            }
        }
    }
    parts.join("; ")
}

fn parse_subtitles(data: &Value) -> Vec<Subtitle> {
    let Some(captions) = data
        .get("extCaptions")
        .or_else(|| data.get("data").and_then(|d| d.get("extCaptions")))
        .and_then(|c| c.as_array())
    else {
        return Vec::new();
    };

    let mut seen_urls = HashSet::new();
    captions
        .iter()
        .filter_map(|cap| {
            let url = cap.get("url").and_then(|u| u.as_str())?;
            if url.is_empty() || url.contains("aa348f2541d13ffe") {
                return None;
            }
            if !seen_urls.insert(url.to_string()) {
                return None;
            }
            let lang = cap
                .get("lanName")
                .and_then(|n| n.as_str())
                .filter(|s| !s.trim().is_empty())
                .or_else(|| cap.get("lan").and_then(|l| l.as_str()))
                .unwrap_or("Unknown")
                .to_string();
            Some(Subtitle {
                lang,
                url: url.to_string(),
            })
        })
        .collect()
}

fn detect_stream_type(url: &str, format_hint: &str) -> String {
    let lower_url = url.to_ascii_lowercase();
    let lower_fmt = format_hint.to_ascii_lowercase();
    if lower_url.contains(".mpd") || lower_url.contains("/dash/") || lower_fmt.contains("dash") {
        "dash".to_string()
    } else if lower_url.contains(".m3u8") || lower_url.contains("/hls/") || lower_fmt.contains("hls") {
        "hls".to_string()
    } else {
        "mp4".to_string()
    }
}

fn is_deprecation_notice_url(url: &str) -> bool {
    let lower = url.to_ascii_lowercase();
    lower.contains("1c7de0bd3393702d9191801f15f88f8d")
        || lower.contains("9a0461bc39da389663bf3dbb17091d3f")
        || lower.contains("b164fbfb4347792950bdfbfb563d39d9")
        || lower.contains("/notice.mp4")
        || (lower.contains("macdn.aoneroom.com") && lower.contains("/other/"))
}

fn to_dash_mpd(url_str: &str) -> Option<String> {
    let base = url_str.trim_end_matches('*').trim_end_matches('/');
    if !base.is_empty()
        && (base.starts_with("http://") || base.starts_with("https://"))
        && base.contains("/dash/")
    {
        Some(format!("{base}/index.mpd"))
    } else {
        None
    }
}

fn decode_b64_padded(mut s: String) -> Option<Vec<u8>> {
    let padding = (4 - s.len() % 4) % 4;
    if padding > 0 {
        s.push_str(&"=".repeat(padding));
    }
    base64::engine::general_purpose::STANDARD
        .decode(s.as_bytes())
        .ok()
}

fn resolve_dash_manifest_from_policy(sign_cookie: &str) -> Option<String> {
    for part in sign_cookie.split(';') {
        let trimmed = part.trim();
        if let Some(idx) = trimmed.find("urlprefix=") {
            let prefix_part = &trimmed[idx + "urlprefix=".len()..];
            let b64_token = prefix_part.split(':').next().unwrap_or(prefix_part).trim();
            let normalized: String = b64_token
                .chars()
                .map(|c| match c {
                    '-' => '+',
                    '_' => '/',
                    other => other,
                })
                .collect();
            if let Some(decoded_bytes) = decode_b64_padded(normalized) {
                if let Ok(url_str) = String::from_utf8(decoded_bytes) {
                    if let Some(mpd) = to_dash_mpd(&url_str) {
                        return Some(mpd);
                    }
                }
            }
        }
        if let Some(policy_raw) = trimmed.strip_prefix("CloudFront-Policy=") {
            let policy_clean = policy_raw.trim();
            let normalized: String = policy_clean
                .chars()
                .map(|c| match c {
                    '-' => '+',
                    '_' => '=',
                    '~' => '/',
                    other => other,
                })
                .collect();

            let Some(decoded_bytes) = decode_b64_padded(normalized) else {
                continue;
            };

            let Ok(json) = serde_json::from_slice::<Value>(&decoded_bytes) else {
                continue;
            };

            let Some(resource) = json
                .get("Statement")
                .and_then(|s| s.as_array())
                .and_then(|arr| arr.first())
                .and_then(|st| st.get("Resource"))
                .and_then(|r| r.as_str())
            else {
                continue;
            };

            if let Some(mpd) = to_dash_mpd(resource) {
                return Some(mpd);
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_moviebox_resolution() {
        let policy_json = r#"{"Statement":[{"Resource":"https://cdn.example.com/dash/98765/*"}]}"#;
        let cf_b64 = base64::engine::general_purpose::STANDARD
            .encode(policy_json.as_bytes())
            .replace('+', "-")
            .replace('=', "_")
            .replace('/', "~");

        let sign_cookie = format!(
            "CloudFront-Policy={cf_b64}; CloudFront-Signature=sig123; CloudFront-Key-Pair-Id=KP456;"
        );

        let mock_payload = json!({
            "data": {
                "title": "Test Movie",
                "streams": [
                    {
                        "id": "1",
                        "format": "DASH",
                        "resolutions": "1080,720",
                        "url": "https://cdn.example.com/fallback.mp4",
                        "signCookie": sign_cookie
                    }
                ],
                "extCaptions": [
                    {
                        "lanName": "English",
                        "url": "https://cdn.example.com/subs/en.vtt"
                    }
                ]
            }
        });

        let info = parse_stream_info(&mock_payload, "1080p", "TestUserAgent/1.0")
            .expect("Expected StreamInfo to resolve");

        assert_eq!(info.stream_url, "https://cdn.example.com/dash/98765/index.mpd");
        assert_eq!(info.stream_type, "dash");
        assert!(!info.cookies.is_empty());
        assert!(info.cookies.contains("CloudFront-Policy="));
        assert!(info.cookies.contains("CloudFront-Signature=sig123"));
        assert!(info.cookies.contains("CloudFront-Key-Pair-Id=KP456"));
        assert_eq!(
            info.headers.get("Referer").map(String::as_str),
            Some(STREAM_REFERER)
        );
        assert_eq!(
            info.headers.get("User-Agent").map(String::as_str),
            Some("TestUserAgent/1.0")
        );
        assert_eq!(info.subtitles.len(), 1);
    }
}
