use super::*;
use http::{Http, Pace};
use serde::Deserialize;
use std::time::Duration;

/// Public Search API, scoped to the Indonesian storefront. No promotional assets.
pub(super) struct Itunes {
    http: Http,
    pace: Pace,
}

impl Itunes {
    pub fn new(http: Http) -> Self {
        Self {
            http,
            pace: Pace::new(Duration::from_millis(3_200)),
        }
    }

    async fn get(&self, endpoint: &str, key: &str, value: &str) -> Result<Vec<Song>, MusicError> {
        let mut url = Url::parse("https://itunes.apple.com/")
            .map_err(|_| MusicError::Runtime)?
            .join(endpoint)
            .map_err(|_| MusicError::Runtime)?;
        url.query_pairs_mut().extend_pairs([
            ("country", "ID"),
            ("media", "music"),
            ("entity", "song"),
            ("limit", "10"),
            (key, value),
        ]);
        let response: Response = self.http.json(url, &self.pace).await?;
        Ok(response
            .results
            .into_iter()
            .filter(Song::is_store_track)
            .collect())
    }
}

#[async_trait]
impl MusicProvider for Itunes {
    fn capabilities(&self) -> ProviderCapabilities {
        ProviderCapabilities {
            provider: ProviderId::Itunes,
            artist_details: false,
            album_details: false,
            search_pagination: false,
            trending: false,
            new_releases: false,
            direct_audio: false,
            background_playback: false,
            external_listing: true,
        }
    }

    async fn search(&self, query: String, offset: u32) -> Result<SearchPage, MusicError> {
        if offset != 0 {
            return Err(MusicError::Unsupported);
        }
        Ok(SearchPage {
            tracks: self
                .get("search", "term", &query)
                .await?
                .into_iter()
                .filter_map(Song::normalize)
                .collect(),
            next: None,
        })
    }

    async fn track(&self, id: SourceId) -> Result<Track, MusicError> {
        let id: u64 = identifier(&id.value)?
            .parse()
            .map_err(|_| MusicError::InvalidInput)?;
        self.get("lookup", "id", &id.to_string())
            .await?
            .into_iter()
            .find(|song| song.track_id == Some(id))
            .and_then(Song::normalize)
            .ok_or(MusicError::NotFound)
    }

    async fn resolve_playback(&self, id: SourceId) -> Result<PlaybackSource, MusicError> {
        Ok(match self.track(id).await?.attribution_url {
            Some(url) => PlaybackSource::ExternalListing { url },
            None => PlaybackSource::Unavailable,
        })
    }
}

#[derive(Deserialize)]
struct Response {
    results: Vec<Song>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Song {
    wrapper_type: Option<String>,
    kind: Option<String>,
    country: Option<String>,
    track_id: Option<u64>,
    track_name: Option<String>,
    artist_id: Option<u64>,
    artist_name: Option<String>,
    collection_id: Option<u64>,
    collection_name: Option<String>,
    track_view_url: Option<String>,
    track_time_millis: Option<u64>,
    release_date: Option<String>,
}

impl Song {
    fn is_store_track(&self) -> bool {
        self.wrapper_type.as_deref() == Some("track")
            && self.kind.as_deref() == Some("song")
            && self.country.as_deref() == Some("IDN")
    }

    fn normalize(self) -> Option<Track> {
        let link = self
            .track_view_url
            .as_deref()
            .and_then(https_url)
            .filter(|url| {
                matches!(url.host_str(), Some("music.apple.com" | "itunes.apple.com"))
                    && url.path().starts_with("/id/")
            })
            .map(|url| url.to_string());
        Some(Track {
            id: store_id(self.track_id?),
            title: self.track_name?,
            artist: self.artist_name.map(|name| Artist {
                id: self.artist_id.map(store_id),
                name,
            }),
            album: self.collection_name.map(|title| Album {
                id: self.collection_id.map(store_id),
                title,
                artist: None,
                release_date: None,
            }),
            artwork: None,
            release_date: self.release_date,
            duration_ms: self.track_time_millis,
            availability: if link.is_some() {
                PlaybackAvailability::ExternalListing
            } else {
                PlaybackAvailability::Unavailable
            },
            attribution_url: link,
            license: None,
        })
    }
}

fn store_id(id: u64) -> SourceId {
    SourceId {
        provider: ProviderId::Itunes,
        value: id.to_string(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn storefront_data_does_not_expose_previews_or_artwork() {
        let song: Song = serde_json::from_str(r#"{
            "wrapperType":"track","kind":"song","country":"IDN","trackId":123,
            "trackName":"Fixture","trackViewUrl":"https://music.apple.com/id/album/fixture/120?i=123",
            "previewUrl":"https://example.invalid/preview","artworkUrl100":"https://example.invalid/art"
        }"#).unwrap();
        assert!(song.is_store_track());
        let track = song.normalize().unwrap();
        assert_eq!(track.id.provider, ProviderId::Itunes);
        assert_eq!(track.availability, PlaybackAvailability::ExternalListing);
        assert!(track.artwork.is_none() && track.album.is_none() && track.duration_ms.is_none());
    }
}
