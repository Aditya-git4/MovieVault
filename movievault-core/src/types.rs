#[derive(Debug, Clone)]
pub struct Subtitle {
    pub lang: String,
    pub url: String,
}

#[derive(Debug, Clone)]
pub struct StreamInfo {
    pub stream_url: String,
    pub stream_type: String,
    pub cookies: String,
    pub headers: std::collections::HashMap<String, String>,
    pub subtitles: Vec<Subtitle>,
    pub expires_at: i64,
}

#[derive(Debug, Clone)]
pub struct MovieSummary {
    pub id: String,
    pub title: String,
    pub year: String,
    pub poster_url: String,
}

#[derive(Debug, thiserror::Error)]
pub enum ResolveError {
    #[error("network error: {0}")]
    Network(String),
    #[error("not found")]
    NotFound,
    #[error("auth expired")]
    AuthExpired,
    #[error("parse error: {0}")]
    Parse(String),
    #[error("unknown: {0}")]
    Unknown(String),
}