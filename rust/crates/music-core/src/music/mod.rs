//! Provider-scoped catalog data and playback policy.

mod audius;
mod http;
mod itunes;

use crate::{Core, CoreError, diagnostics::SessionTask};
use async_trait::async_trait;
use reqwest::Url;
use serde::{Deserialize, Serialize};
use std::sync::OnceLock;
use thiserror::Error;

#[derive(Clone, Copy, Debug, Deserialize, Eq, PartialEq, Serialize)]
pub enum ProviderId {
    Audius,
    Itunes,
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub struct SourceId {
    pub provider: ProviderId,
    pub value: String,
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub struct Artist {
    pub id: Option<SourceId>,
    pub name: String,
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub struct Album {
    pub id: Option<SourceId>,
    pub title: String,
    pub artist: Option<Artist>,
    pub release_date: Option<String>,
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub struct Track {
    pub id: SourceId,
    pub title: String,
    pub artist: Option<Artist>,
    pub album: Option<Album>,
    pub artwork: Option<String>,
    pub release_date: Option<String>,
    pub duration_ms: Option<u64>,
    pub attribution_url: Option<String>,
    pub license: Option<String>,
    pub availability: PlaybackAvailability,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum PlaybackAvailability {
    DirectEligible,
    ExternalListing,
    Restricted,
    Unavailable,
}

// Do not derive Debug: URLs from a playback resolution may be sensitive.
pub enum PlaybackSource {
    DirectAudio {
        url: String,
        background_allowed: bool,
    },
    ExternalListing {
        url: String,
    },
    Restricted,
    Unavailable,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
pub struct SearchCursor {
    provider: ProviderId,
    query: String,
    offset: u32,
}

impl SearchCursor {
    pub fn encode(&self) -> Result<String, MusicError> {
        serde_json::to_string(self).map_err(|_| MusicError::Runtime)
    }

    pub fn decode(token: &str) -> Result<Self, MusicError> {
        if token.len() > 2048 {
            return Err(MusicError::InvalidInput);
        }
        serde_json::from_str(token).map_err(|_| MusicError::InvalidInput)
    }
}

pub struct SearchPage {
    pub tracks: Vec<Track>,
    pub next: Option<SearchCursor>,
}

pub struct ProviderCapabilities {
    pub provider: ProviderId,
    pub artist_details: bool,
    pub album_details: bool,
    pub search_pagination: bool,
    pub trending: bool,
    pub new_releases: bool,
    pub direct_audio: bool,
    pub background_playback: bool,
    pub external_listing: bool,
}

#[derive(Clone, Debug, Eq, Error, PartialEq)]
pub enum MusicError {
    #[error("Invalid catalog request.")]
    InvalidInput,
    #[error("This provider does not support the requested operation.")]
    Unsupported,
    #[error("The catalog item was not found.")]
    NotFound,
    #[error("The provider denied access.")]
    AccessDenied,
    #[error("The provider is rate limiting requests.")]
    RateLimited { retry_after_seconds: Option<u64> },
    #[error("Could not establish or maintain a secure network connection.")]
    Network,
    #[error("The provider request timed out.")]
    Timeout,
    #[error("The provider returned HTTP {status}.")]
    Http { status: u16 },
    #[error("The provider returned invalid or oversized data.")]
    InvalidResponse,
    #[error("The provider session is closed.")]
    Closed,
    #[error("The provider request was cancelled.")]
    Cancelled,
    #[error("The provider runtime could not complete the request.")]
    Runtime,
}

impl From<CoreError> for MusicError {
    fn from(error: CoreError) -> Self {
        match error {
            CoreError::Closed => Self::Closed,
            CoreError::Cancelled => Self::Cancelled,
            _ => Self::Runtime,
        }
    }
}

#[async_trait]
trait MusicProvider: Send + Sync {
    fn capabilities(&self) -> ProviderCapabilities;
    async fn search(&self, query: String, offset: u32) -> Result<SearchPage, MusicError>;
    async fn track(&self, id: SourceId) -> Result<Track, MusicError>;
    async fn resolve_playback(&self, id: SourceId) -> Result<PlaybackSource, MusicError>;

    async fn artist(&self, _id: SourceId) -> Result<Artist, MusicError> {
        Err(MusicError::Unsupported)
    }
    async fn album(&self, _id: SourceId) -> Result<Album, MusicError> {
        Err(MusicError::Unsupported)
    }
    async fn trending(&self) -> Result<Vec<Track>, MusicError> {
        Err(MusicError::Unsupported)
    }
    async fn new_releases(&self) -> Result<Vec<Album>, MusicError> {
        Err(MusicError::Unsupported)
    }
}

struct ProviderRegistry {
    http: http::Http,
    audius: audius::Audius,
    itunes: itunes::Itunes,
}

impl ProviderRegistry {
    fn get() -> Result<&'static Self, MusicError> {
        static REGISTRY: OnceLock<Result<ProviderRegistry, MusicError>> = OnceLock::new();
        REGISTRY
            .get_or_init(|| {
                let http = http::Http::new(http::Timeouts::default())?;
                Ok(Self {
                    audius: audius::Audius::new(http.clone()),
                    itunes: itunes::Itunes::new(http.clone()),
                    http,
                })
            })
            .as_ref()
            .map_err(Clone::clone)
    }

    fn provider(&self, id: ProviderId) -> &dyn MusicProvider {
        match id {
            ProviderId::Audius => &self.audius,
            ProviderId::Itunes => &self.itunes,
        }
    }
}

pub struct CatalogRequest {
    task: SessionTask,
}

impl CatalogRequest {
    pub fn new(core: &Core) -> Result<Self, MusicError> {
        Ok(Self {
            task: core.session_task()?,
        })
    }

    pub fn cancel(&self) {
        self.task.cancel();
    }

    pub async fn capabilities(&self) -> Result<Vec<ProviderCapabilities>, MusicError> {
        self.task
            .run(async {
                let registry = ProviderRegistry::get()?;
                Ok([ProviderId::Audius, ProviderId::Itunes]
                    .map(|provider| registry.provider(provider).capabilities())
                    .into())
            })
            .await
    }

    pub async fn search(
        &self,
        provider: ProviderId,
        query: String,
        cursor: Option<SearchCursor>,
    ) -> Result<SearchPage, MusicError> {
        self.task
            .run(async move {
                let query = query.trim().to_owned();
                if query.is_empty() || query.len() > 240 || query.chars().any(char::is_control) {
                    return Err(MusicError::InvalidInput);
                }
                let offset = search_offset(provider, &query, cursor)?;
                ProviderRegistry::get()?
                    .provider(provider)
                    .search(query, offset)
                    .await
            })
            .await
    }

    pub async fn track(&self, id: SourceId) -> Result<Track, MusicError> {
        self.task
            .run(async move {
                ProviderRegistry::get()?
                    .provider(id.provider)
                    .track(id)
                    .await
            })
            .await
    }

    pub async fn artist(&self, id: SourceId) -> Result<Artist, MusicError> {
        self.task
            .run(async move {
                ProviderRegistry::get()?
                    .provider(id.provider)
                    .artist(id)
                    .await
            })
            .await
    }

    pub async fn album(&self, id: SourceId) -> Result<Album, MusicError> {
        self.task
            .run(async move {
                ProviderRegistry::get()?
                    .provider(id.provider)
                    .album(id)
                    .await
            })
            .await
    }

    pub async fn trending(&self, provider: ProviderId) -> Result<Vec<Track>, MusicError> {
        self.task
            .run(async move { ProviderRegistry::get()?.provider(provider).trending().await })
            .await
    }

    pub async fn new_releases(&self, provider: ProviderId) -> Result<Vec<Album>, MusicError> {
        self.task
            .run(async move {
                ProviderRegistry::get()?
                    .provider(provider)
                    .new_releases()
                    .await
            })
            .await
    }

    pub async fn resolve_playback(&self, id: SourceId) -> Result<PlaybackSource, MusicError> {
        self.task
            .run(async move {
                ProviderRegistry::get()?
                    .provider(id.provider)
                    .resolve_playback(id)
                    .await
            })
            .await
    }

    pub async fn artwork(&self, url: String) -> Result<Vec<u8>, MusicError> {
        self.task
            .run(async move {
                let url = audius::approved_asset(&url).ok_or(MusicError::InvalidInput)?;
                ProviderRegistry::get()?.http.image(url).await
            })
            .await
    }
}

fn search_offset(
    provider: ProviderId,
    query: &str,
    cursor: Option<SearchCursor>,
) -> Result<u32, MusicError> {
    match cursor {
        None => Ok(0),
        Some(cursor) if cursor.provider == provider && cursor.query == query => Ok(cursor.offset),
        Some(_) => Err(MusicError::InvalidInput),
    }
}

fn identifier(id: &str) -> Result<&str, MusicError> {
    if !id.is_empty() && id.len() <= 64 && id.bytes().all(|byte| byte.is_ascii_alphanumeric()) {
        return Ok(id);
    }
    Err(MusicError::InvalidInput)
}

fn https_url(value: &str) -> Option<Url> {
    let url = Url::parse(value).ok()?;
    (url.scheme() == "https"
        && url.port().is_none()
        && url.host_str().is_some()
        && url.username().is_empty()
        && url.password().is_none())
    .then_some(url)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn provider_ids_and_cursors_cannot_be_interchanged() {
        let id = |provider| SourceId {
            provider,
            value: "123".into(),
        };
        assert_ne!(id(ProviderId::Audius), id(ProviderId::Itunes));
        let cursor = SearchCursor {
            provider: ProviderId::Audius,
            query: "Gold".into(),
            offset: 8,
        };
        assert_eq!(
            search_offset(ProviderId::Audius, "Gold", Some(cursor.clone())),
            Ok(8)
        );
        assert_eq!(
            search_offset(ProviderId::Audius, "Other", Some(cursor.clone())),
            Err(MusicError::InvalidInput)
        );
        assert_eq!(
            search_offset(ProviderId::Itunes, "Gold", Some(cursor)),
            Err(MusicError::InvalidInput)
        );
        let core = Core::open().unwrap();
        let request = CatalogRequest::new(&core).unwrap();
        let capabilities = request.capabilities().await.unwrap();
        assert!(capabilities[0].search_pagination);
        assert!(capabilities[0].direct_audio);
        assert!(!capabilities[0].background_playback);
        assert!(!capabilities[1].direct_audio);
        assert!(!capabilities[1].background_playback);
        assert_eq!(
            request.trending(ProviderId::Itunes).await,
            Err(MusicError::Unsupported)
        );
        request.cancel();
        assert!(matches!(
            request.capabilities().await,
            Err(MusicError::Cancelled)
        ));
        core.shutdown();
        assert!(matches!(
            CatalogRequest::new(&core),
            Err(MusicError::Closed)
        ));
    }
}
