use super::*;
use http::{Http, Pace};
use serde::{Deserialize, Deserializer};
use std::time::Duration;

const PAGE_SIZE: u32 = 8;
const MAX_OFFSET: u32 = 400;

pub(super) struct Audius {
    http: Http,
    pace: Pace,
}

impl Audius {
    pub fn new(http: Http) -> Self {
        Self {
            http,
            pace: Pace::new(Duration::from_millis(350)),
        }
    }

    async fn get<T: serde::de::DeserializeOwned>(
        &self,
        path: &str,
        parameters: &[(&str, &str)],
    ) -> Result<T, MusicError> {
        let mut url = Url::parse("https://api.audius.co/v1/")
            .map_err(|_| MusicError::Runtime)?
            .join(path)
            .map_err(|_| MusicError::InvalidInput)?;
        if !parameters.is_empty() {
            url.query_pairs_mut().extend_pairs(parameters);
        }
        let response: Response<T> = self.http.json(url, &self.pace).await?;
        Ok(response.data)
    }

    async fn raw_track(&self, id: &SourceId) -> Result<RawTrack, MusicError> {
        let track: RawTrack = self
            .get(&format!("tracks/{}", identifier(&id.value)?), &[])
            .await?;
        if track.id != id.value {
            return Err(MusicError::InvalidResponse);
        }
        Ok(track)
    }
}

#[async_trait]
impl MusicProvider for Audius {
    fn capabilities(&self) -> ProviderCapabilities {
        ProviderCapabilities {
            provider: ProviderId::Audius,
            artist_details: true,
            album_details: true,
            search_pagination: true,
            trending: true,
            new_releases: true,
            direct_audio: true,
            background_playback: false,
            external_listing: false,
        }
    }

    async fn search(&self, query: String, offset: u32) -> Result<SearchPage, MusicError> {
        if offset > MAX_OFFSET || !offset.is_multiple_of(PAGE_SIZE) {
            return Err(MusicError::InvalidInput);
        }
        let tracks: Vec<RawTrack> = self
            .get(
                "tracks/search",
                &[
                    ("query", &query),
                    ("offset", &offset.to_string()),
                    ("limit", &PAGE_SIZE.to_string()),
                ],
            )
            .await?;
        let count = u32::try_from(tracks.len()).map_err(|_| MusicError::InvalidResponse)?;
        if count > PAGE_SIZE {
            return Err(MusicError::InvalidResponse);
        }
        let next = (count == PAGE_SIZE && offset + count <= MAX_OFFSET).then_some(SearchCursor {
            provider: ProviderId::Audius,
            query,
            offset: offset + count,
        });
        Ok(SearchPage {
            tracks: visible_tracks(tracks),
            next,
        })
    }

    async fn track(&self, id: SourceId) -> Result<Track, MusicError> {
        let raw = self.raw_track(&id).await?;
        if raw.hidden() {
            return Err(MusicError::NotFound);
        }
        Ok(raw.normalize())
    }

    async fn artist(&self, id: SourceId) -> Result<Artist, MusicError> {
        let user: User = self
            .get(&format!("users/{}", identifier(&id.value)?), &[])
            .await?;
        if user.id != id.value {
            return Err(MusicError::InvalidResponse);
        }
        Ok(user.into())
    }

    async fn album(&self, id: SourceId) -> Result<Album, MusicError> {
        let playlists: Vec<Playlist> = self
            .get(&format!("playlists/{}", identifier(&id.value)?), &[])
            .await?;
        playlists
            .into_iter()
            .find_map(Playlist::album)
            .ok_or(MusicError::NotFound)
    }

    async fn trending(&self) -> Result<Vec<Track>, MusicError> {
        let tracks = self
            .get("tracks/trending", &[("limit", &PAGE_SIZE.to_string())])
            .await?;
        Ok(visible_tracks(tracks))
    }

    async fn new_releases(&self) -> Result<Vec<Album>, MusicError> {
        let releases: Vec<Playlist> = self
            .get(
                "playlists/new-releases",
                &[("type", "album"), ("limit", &PAGE_SIZE.to_string())],
            )
            .await?;
        Ok(releases.into_iter().filter_map(Playlist::album).collect())
    }

    async fn resolve_playback(&self, id: SourceId) -> Result<PlaybackSource, MusicError> {
        let track = self.raw_track(&id).await?;
        match track.availability() {
            PlaybackAvailability::Restricted => return Ok(PlaybackSource::Restricted),
            PlaybackAvailability::DirectEligible => {}
            _ => return Ok(PlaybackSource::Unavailable),
        }
        let access_path = format!("tracks/{}/access-info", id.value);
        let access: AccessInfo = match self.get(&access_path, &[]).await {
            Err(MusicError::AccessDenied) => return Ok(PlaybackSource::Restricted),
            result => result?,
        };
        if access.is_stream_gated != Some(false)
            || !access.access.stream
            || access.stream_conditions.is_some()
        {
            return Ok(PlaybackSource::Restricted);
        }
        let stream_path = format!("tracks/{}/stream", id.value);
        let address: String = match self.get(&stream_path, &[("no_redirect", "true")]).await {
            Err(MusicError::AccessDenied) => return Ok(PlaybackSource::Restricted),
            Err(MusicError::NotFound) => return Ok(PlaybackSource::Unavailable),
            result => result?,
        };
        Ok(match approved_asset(&address) {
            Some(url) => PlaybackSource::DirectAudio {
                url: url.to_string(),
                background_allowed: false,
            },
            None => PlaybackSource::Unavailable,
        })
    }
}

#[derive(Deserialize)]
struct Response<T> {
    data: T,
}

#[derive(Deserialize)]
struct RawTrack {
    id: String,
    title: String,
    user: Option<User>,
    album_backlink: Option<AlbumBacklink>,
    artwork: Option<Artwork>,
    permalink: Option<String>,
    release_date: Option<String>,
    duration: Option<u64>,
    license: Option<String>,
    is_delete: Option<bool>,
    is_unlisted: Option<bool>,
    is_scheduled_release: Option<bool>,
    is_available: Option<bool>,
    is_streamable: Option<bool>,
    is_stream_gated: Option<bool>,
    access: Option<Access>,
    stream_conditions: Option<serde_json::Value>,
    allowed_api_keys: Option<Vec<String>>,
    access_authorities: Option<Vec<String>>,
}

impl RawTrack {
    fn hidden(&self) -> bool {
        self.is_delete == Some(true)
            || self.is_unlisted == Some(true)
            || self.is_scheduled_release == Some(true)
    }

    fn availability(&self) -> PlaybackAvailability {
        if self.hidden() || self.is_available != Some(true) || self.is_streamable == Some(false) {
            return PlaybackAvailability::Unavailable;
        }
        // Audius defaults to the OML for public API access. Other license strings need
        // review; the anonymous POC does not attempt to unlock any access gates.
        let public = self.is_delete == Some(false)
            && self.is_unlisted == Some(false)
            && self.is_scheduled_release == Some(false)
            && self.is_stream_gated == Some(false)
            && self.access.as_ref().is_some_and(|access| access.stream)
            && self.stream_conditions.is_none()
            && self.allowed_api_keys.as_ref().is_none_or(Vec::is_empty)
            && self.access_authorities.as_ref().is_none_or(Vec::is_empty)
            && matches!(self.license.as_deref(), None | Some("All rights reserved"));
        if public {
            PlaybackAvailability::DirectEligible
        } else {
            PlaybackAvailability::Restricted
        }
    }

    fn normalize(self) -> Track {
        let availability = self.availability();
        Track {
            id: source_id(self.id),
            title: self.title,
            artist: self.user.map(Artist::from),
            album: self.album_backlink.map(|album| Album {
                id: Some(source_id(album.playlist_id)),
                title: album.playlist_name,
                artist: None,
                release_date: None,
            }),
            artwork: self
                .artwork
                .and_then(|art| approved_asset(&art.small?))
                .map(|url| url.to_string()),
            release_date: self.release_date.filter(|date| !date.is_empty()),
            duration_ms: self.duration.and_then(|seconds| seconds.checked_mul(1000)),
            attribution_url: self
                .permalink
                .filter(|path| path.starts_with('/') && !path.starts_with("//"))
                .and_then(|path| https_url(&format!("https://audius.co{path}")))
                .filter(|url| url.host_str() == Some("audius.co"))
                .map(|url| url.to_string()),
            license: self.license,
            availability,
        }
    }
}

fn visible_tracks(tracks: Vec<RawTrack>) -> Vec<Track> {
    let mut seen = std::collections::HashSet::new();
    tracks
        .into_iter()
        .filter(|track| !track.hidden() && seen.insert(track.id.clone()))
        .map(RawTrack::normalize)
        .collect()
}

fn source_id(value: String) -> SourceId {
    SourceId {
        provider: ProviderId::Audius,
        value,
    }
}

#[derive(Deserialize)]
struct User {
    id: String,
    name: String,
}

impl From<User> for Artist {
    fn from(user: User) -> Self {
        Self {
            id: Some(source_id(user.id)),
            name: user.name,
        }
    }
}

#[derive(Deserialize)]
struct AlbumBacklink {
    #[serde(deserialize_with = "string_or_number")]
    playlist_id: String,
    playlist_name: String,
}

fn string_or_number<'de, D: Deserializer<'de>>(deserializer: D) -> Result<String, D::Error> {
    #[derive(Deserialize)]
    #[serde(untagged)]
    enum Id {
        Text(String),
        Number(u64),
    }
    Ok(match Id::deserialize(deserializer)? {
        Id::Text(value) => value,
        Id::Number(value) => value.to_string(),
    })
}

#[derive(Deserialize)]
struct Artwork {
    #[serde(rename = "150x150")]
    small: Option<String>,
}

#[derive(Deserialize)]
struct Playlist {
    id: String,
    playlist_name: String,
    is_album: bool,
    user: Option<User>,
    release_date: Option<String>,
    is_private: Option<bool>,
    is_delete: Option<bool>,
    is_scheduled_release: Option<bool>,
}

impl Playlist {
    fn album(self) -> Option<Album> {
        (self.is_album
            && self.is_private != Some(true)
            && self.is_delete != Some(true)
            && self.is_scheduled_release != Some(true))
        .then(|| Album {
            id: Some(source_id(self.id)),
            title: self.playlist_name,
            artist: self.user.map(Artist::from),
            release_date: self.release_date,
        })
    }
}

#[derive(Deserialize)]
struct Access {
    stream: bool,
}

#[derive(Deserialize)]
struct AccessInfo {
    access: Access,
    is_stream_gated: Option<bool>,
    stream_conditions: Option<serde_json::Value>,
}

pub(super) fn approved_asset(value: &str) -> Option<Url> {
    let url = https_url(value)?;
    let host = url.host_str()?;
    // The POC intentionally omits assets from other decentralized node domains.
    (host == "creatornode.audius.co"
        || host.ends_with(".mainnet.audiusindex.org")
        || host == "v.monophonic.digital")
        .then_some(url)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_optional_fields_and_applies_anonymous_playback_policy() {
        let raw = r#"{"id":"X1","title":"Fixture","user":{"id":"U1","name":"Fixture artist"},
            "album_backlink":{"playlist_id":123,"playlist_name":"Fixture album"},
            "is_delete":false,"is_available":true,"is_unlisted":false,"is_scheduled_release":false,
            "is_stream_gated":false,"access":{"stream":true}}"#;
        let track: RawTrack = serde_json::from_str(raw).unwrap();
        let track = track.normalize();
        assert_eq!(track.availability, PlaybackAvailability::DirectEligible);
        assert_eq!(track.id.provider, ProviderId::Audius);
        assert_eq!(track.album.unwrap().id.unwrap().value, "123");
        assert_eq!(track.artwork, None);
        assert_eq!(track.release_date, None);
        assert_eq!(track.duration_ms, None);
        for restriction in [
            r#""is_stream_gated":true"#,
            r#""allowed_api_keys":["fixture"]"#,
            r#""access_authorities":["fixture"]"#,
            r#""license":"Alternative""#,
            r#""stream_conditions":{"purchase":true}"#,
        ] {
            let modified = if restriction.starts_with(r#""is_stream_gated""#) {
                raw.replace(r#""is_stream_gated":false"#, restriction)
            } else {
                format!("{},{restriction}}}", raw.strip_suffix('}').unwrap())
            };
            let track: RawTrack = serde_json::from_str(&modified).unwrap();
            assert_eq!(track.availability(), PlaybackAvailability::Restricted);
        }
        let track: RawTrack =
            serde_json::from_str(r#"{"id":"X2","title":"Missing policy","is_available":true}"#)
                .unwrap();
        assert_eq!(track.availability(), PlaybackAvailability::Restricted);
        assert!(approved_asset("http://creatornode.audius.co/file").is_none());
        assert!(approved_asset("https://creatornode.audius.co.example.invalid/file").is_none());
    }
}
