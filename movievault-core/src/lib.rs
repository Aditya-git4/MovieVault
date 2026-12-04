uniffi::include_scaffolding!("movievault");

mod provider;
mod types;

pub use types::{MovieSummary, StreamInfo, Subtitle, ResolveError};
use std::sync::Mutex;

pub struct Resolver {
    inner: Mutex<provider::MovieBoxProvider>,
}

impl Resolver {
    pub fn new() -> Result<Self, ResolveError> {
        #[cfg(target_os = "android")]
        android_logger::init_once(
            android_logger::Config::default()
                .with_max_level(log::LevelFilter::Info)
                .with_tag("MovieVaultCore"),
        );

        let p = provider::MovieBoxProvider::new()
            .map_err(|e| ResolveError::Unknown(e.to_string()))?;
        Ok(Self { inner: Mutex::new(p) })
    }

    pub fn search(&self, query: String) -> Result<Vec<MovieSummary>, ResolveError> {
        self.inner
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .search(&query)
    }

    pub fn resolve(
        &self,
        subject_id: String,
        quality: String,
        episode: String,
    ) -> Result<StreamInfo, ResolveError> {
        self.inner
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .resolve(&subject_id, &quality, Some(episode.as_str()))
    }
}