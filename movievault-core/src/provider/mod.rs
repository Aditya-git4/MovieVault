use crate::types::{MovieSummary, ResolveError, StreamInfo};
use std::collections::HashMap;

pub struct MovieBoxProvider {
    // http client, session JWT, base URLs — ported from MovieBox-Tui in Phase 5
}

impl MovieBoxProvider {
    pub fn new() -> anyhow::Result<Self> {
        // TODO Phase 5: init reqwest::Client, load session
        Ok(Self {})
    }

    pub fn search(&self, _query: &str) -> Result<Vec<MovieSummary>, ResolveError> {
        // TODO Phase 5: port from MovieBox-Tui search
        Ok(vec![])
    }

    pub fn resolve(
        &self,
        _subject_id: &str,
        _quality: &str,
        _episode: Option<&str>,
    ) -> Result<StreamInfo, ResolveError> {
        Ok(StreamInfo {
            stream_url: "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4".to_string(),
            stream_type: "mp4".to_string(),
            cookies: "test_cookie=123".to_string(),
            headers: HashMap::new(),
            subtitles: vec![],
            expires_at: 0,
        })
    }
}