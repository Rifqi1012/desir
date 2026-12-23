use music_core::music as core;
use thiserror::Error;

#[derive(Clone, Copy, uniffi::Enum)]
pub enum MusicProviderId {
    Audius,
    Itunes,
}

impl From<MusicProviderId> for core::ProviderId {
    fn from(value: MusicProviderId) -> Self {
        match value {
            MusicProviderId::Audius => Self::Audius,
            MusicProviderId::Itunes => Self::Itunes,
        }
    }
}

impl From<core::ProviderId> for MusicProviderId {
    fn from(value: core::ProviderId) -> Self {
        match value {
            core::ProviderId::Audius => Self::Audius,
            core::ProviderId::Itunes => Self::Itunes,
        }
    }
}

#[derive(uniffi::Record)]
pub struct MusicSourceId {
    pub provider: MusicProviderId,
    pub value: String,
}

impl From<MusicSourceId> for core::SourceId {
    fn from(id: MusicSourceId) -> Self {
        Self {
            provider: id.provider.into(),
            value: id.value,
        }
    }
}

impl From<core::SourceId> for MusicSourceId {
    fn from(id: core::SourceId) -> Self {
        Self {
            provider: id.provider.into(),
            value: id.value,
        }
    }
}

#[derive(uniffi::Record)]
pub struct MusicArtist {
    pub id: Option<MusicSourceId>,
    pub name: String,
}

impl From<core::Artist> for MusicArtist {
    fn from(artist: core::Artist) -> Self {
        Self {
            id: artist.id.map(Into::into),
            name: artist.name,
        }
    }
}

#[derive(uniffi::Record)]
pub struct MusicAlbum {
    pub id: Option<MusicSourceId>,
    pub title: String,
    pub artist: Option<MusicArtist>,
    pub release_date: Option<String>,
}

impl From<core::Album> for MusicAlbum {
    fn from(album: core::Album) -> Self {
        Self {
            id: album.id.map(Into::into),
            title: album.title,
            artist: album.artist.map(Into::into),
            release_date: album.release_date,
        }
    }
}

#[derive(uniffi::Enum)]
pub enum MusicPlaybackAvailability {
    DirectEligible,
    ExternalListing,
    Restricted,
    Unavailable,
}

#[derive(uniffi::Record)]
pub struct MusicTrack {
    pub id: MusicSourceId,
    pub title: String,
    pub artist: Option<MusicArtist>,
    pub album: Option<MusicAlbum>,
    pub artwork: Option<String>,
    pub release_date: Option<String>,
    pub duration_ms: Option<u64>,
    pub attribution_url: Option<String>,
    pub license: Option<String>,
    pub availability: MusicPlaybackAvailability,
}

impl From<core::Track> for MusicTrack {
    fn from(track: core::Track) -> Self {
        Self {
            id: track.id.into(),
            title: track.title,
            artist: track.artist.map(Into::into),
            album: track.album.map(Into::into),
            artwork: track.artwork,
            release_date: track.release_date,
            duration_ms: track.duration_ms,
            attribution_url: track.attribution_url,
            license: track.license,
            availability: match track.availability {
                core::PlaybackAvailability::DirectEligible => {
                    MusicPlaybackAvailability::DirectEligible
                }
                core::PlaybackAvailability::ExternalListing => {
                    MusicPlaybackAvailability::ExternalListing
                }
                core::PlaybackAvailability::Restricted => MusicPlaybackAvailability::Restricted,
                core::PlaybackAvailability::Unavailable => MusicPlaybackAvailability::Unavailable,
            },
        }
    }
}

#[derive(uniffi::Enum)]
pub enum MusicPlaybackSource {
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

#[derive(uniffi::Record)]
pub struct MusicSearchPage {
    pub tracks: Vec<MusicTrack>,
    pub next: Option<String>,
}

#[derive(uniffi::Record)]
pub struct MusicCapabilities {
    pub provider: MusicProviderId,
    pub artist_details: bool,
    pub album_details: bool,
    pub search_pagination: bool,
    pub trending: bool,
    pub new_releases: bool,
    pub direct_audio: bool,
    pub background_playback: bool,
    pub external_listing: bool,
}

#[derive(Debug, Error, uniffi::Error)]
pub enum MusicError {
    #[error("Invalid catalog request.")]
    InvalidInput,
    #[error("Unsupported provider operation.")]
    Unsupported,
    #[error("Item not found.")]
    NotFound,
    #[error("Provider denied access.")]
    AccessDenied,
    #[error("Provider rate limit.")]
    RateLimited { retry_after_seconds: Option<u64> },
    #[error("Secure network connection failed.")]
    Network,
    #[error("Request timed out.")]
    Timeout,
    #[error("Unexpected HTTP {status}.")]
    Http { status: u16 },
    #[error("Invalid provider response.")]
    InvalidResponse,
    #[error("Provider session closed.")]
    Closed,
    #[error("Request cancelled.")]
    Cancelled,
    #[error("Provider runtime unavailable.")]
    Runtime,
}

impl From<core::MusicError> for MusicError {
    fn from(error: core::MusicError) -> Self {
        use core::MusicError as NativeError;
        match error {
            NativeError::InvalidInput => Self::InvalidInput,
            NativeError::Unsupported => Self::Unsupported,
            NativeError::NotFound => Self::NotFound,
            NativeError::AccessDenied => Self::AccessDenied,
            NativeError::RateLimited {
                retry_after_seconds,
            } => Self::RateLimited {
                retry_after_seconds,
            },
            NativeError::Network => Self::Network,
            NativeError::Timeout => Self::Timeout,
            NativeError::Http { status } => Self::Http { status },
            NativeError::InvalidResponse => Self::InvalidResponse,
            NativeError::Closed => Self::Closed,
            NativeError::Cancelled => Self::Cancelled,
            NativeError::Runtime => Self::Runtime,
        }
    }
}

#[derive(uniffi::Object)]
pub struct MusicRequest {
    pub(crate) request: core::CatalogRequest,
}

#[uniffi::export]
impl MusicRequest {
    pub async fn capabilities(&self) -> Result<Vec<MusicCapabilities>, MusicError> {
        Ok(self
            .request
            .capabilities()
            .await?
            .into_iter()
            .map(|capabilities| MusicCapabilities {
                provider: capabilities.provider.into(),
                artist_details: capabilities.artist_details,
                album_details: capabilities.album_details,
                search_pagination: capabilities.search_pagination,
                trending: capabilities.trending,
                new_releases: capabilities.new_releases,
                direct_audio: capabilities.direct_audio,
                background_playback: capabilities.background_playback,
                external_listing: capabilities.external_listing,
            })
            .collect())
    }

    pub async fn search(
        &self,
        provider: MusicProviderId,
        query: String,
        cursor: Option<String>,
    ) -> Result<MusicSearchPage, MusicError> {
        let cursor = cursor
            .as_deref()
            .map(core::SearchCursor::decode)
            .transpose()?;
        let page = self.request.search(provider.into(), query, cursor).await?;
        Ok(MusicSearchPage {
            tracks: page.tracks.into_iter().map(Into::into).collect(),
            next: page
                .next
                .as_ref()
                .map(core::SearchCursor::encode)
                .transpose()?,
        })
    }

    pub async fn track(&self, id: MusicSourceId) -> Result<MusicTrack, MusicError> {
        Ok(self.request.track(id.into()).await?.into())
    }

    pub async fn artist(&self, id: MusicSourceId) -> Result<MusicArtist, MusicError> {
        Ok(self.request.artist(id.into()).await?.into())
    }

    pub async fn album(&self, id: MusicSourceId) -> Result<MusicAlbum, MusicError> {
        Ok(self.request.album(id.into()).await?.into())
    }

    pub async fn trending(&self, provider: MusicProviderId) -> Result<Vec<MusicTrack>, MusicError> {
        Ok(self
            .request
            .trending(provider.into())
            .await?
            .into_iter()
            .map(Into::into)
            .collect())
    }

    pub async fn new_releases(
        &self,
        provider: MusicProviderId,
    ) -> Result<Vec<MusicAlbum>, MusicError> {
        Ok(self
            .request
            .new_releases(provider.into())
            .await?
            .into_iter()
            .map(Into::into)
            .collect())
    }

    pub async fn artwork(&self, url: String) -> Result<Vec<u8>, MusicError> {
        Ok(self.request.artwork(url).await?)
    }

    pub async fn resolve_playback(
        &self,
        id: MusicSourceId,
    ) -> Result<MusicPlaybackSource, MusicError> {
        Ok(match self.request.resolve_playback(id.into()).await? {
            core::PlaybackSource::DirectAudio {
                url,
                background_allowed,
            } => MusicPlaybackSource::DirectAudio {
                url,
                background_allowed,
            },
            core::PlaybackSource::ExternalListing { url } => {
                MusicPlaybackSource::ExternalListing { url }
            }
            core::PlaybackSource::Restricted => MusicPlaybackSource::Restricted,
            core::PlaybackSource::Unavailable => MusicPlaybackSource::Unavailable,
        })
    }

    pub fn cancel(&self) {
        self.request.cancel();
    }
}
