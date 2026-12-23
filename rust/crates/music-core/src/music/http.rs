use super::MusicError;
use reqwest::{Client, StatusCode, Url, header};
use serde::de::DeserializeOwned;
use std::{
    sync::Arc,
    time::{Duration, SystemTime},
};
use tokio::{
    sync::{Mutex, Semaphore},
    time::Instant,
};

const MAX_BODY: usize = 1024 * 1024;
const MAX_RETRY_WAIT: Duration = Duration::from_secs(3);

pub(super) struct Timeouts {
    pub connect: Duration,
    pub request: Duration,
}

impl Default for Timeouts {
    fn default() -> Self {
        Self {
            connect: Duration::from_secs(4),
            request: Duration::from_secs(10),
        }
    }
}

pub(super) struct Pace {
    interval: Duration,
    next: Mutex<Instant>,
}

impl Pace {
    pub fn new(interval: Duration) -> Self {
        Self {
            interval,
            next: Mutex::new(Instant::now()),
        }
    }

    async fn wait(&self) -> Result<(), MusicError> {
        let mut next = self.next.lock().await;
        let remaining = next.saturating_duration_since(Instant::now());
        if remaining > MAX_RETRY_WAIT + self.interval {
            return Err(MusicError::RateLimited {
                retry_after_seconds: Some(remaining.as_secs().saturating_add(1)),
            });
        }
        tokio::time::sleep_until(*next).await;
        *next = Instant::now() + self.interval;
        Ok(())
    }

    async fn defer(&self, wait: Duration) {
        let mut next = self.next.lock().await;
        if let Some(until) = Instant::now().checked_add(wait.min(Duration::from_secs(86_400))) {
            *next = (*next).max(until);
        }
    }
}

#[derive(Clone)]
pub(super) struct Http {
    client: Client,
    slots: Arc<Semaphore>,
    images: Arc<Pace>,
}

impl Http {
    pub fn new(timeouts: Timeouts) -> Result<Self, MusicError> {
        let client = Client::builder()
            .https_only(true)
            .redirect(reqwest::redirect::Policy::none())
            .retry(reqwest::retry::never())
            .connect_timeout(timeouts.connect)
            .timeout(timeouts.request)
            .user_agent("Desir/0.1.0")
            .build()
            .map_err(|_| MusicError::Runtime)?;
        Ok(Self::with_client(client))
    }

    fn with_client(client: Client) -> Self {
        Self {
            client,
            slots: Arc::new(Semaphore::new(3)),
            images: Arc::new(Pace::new(Duration::from_millis(250))),
        }
    }

    pub async fn json<T: DeserializeOwned>(&self, url: Url, pace: &Pace) -> Result<T, MusicError> {
        let body = self.get(url, pace, false).await?;
        serde_json::from_slice(&body).map_err(|_| MusicError::InvalidResponse)
    }

    pub async fn image(&self, url: Url) -> Result<Vec<u8>, MusicError> {
        self.get(url, &self.images, true).await
    }

    async fn get(&self, url: Url, pace: &Pace, image: bool) -> Result<Vec<u8>, MusicError> {
        const ATTEMPTS: u32 = 3;
        let _slot = self
            .slots
            .acquire()
            .await
            .map_err(|_| MusicError::Runtime)?;
        for attempt in 0..ATTEMPTS {
            pace.wait().await?;
            let failure = match self.get_once(url.clone(), image).await {
                Ok(body) => return Ok(body),
                Err(failure) => failure,
            };
            let retry = match failure {
                MusicError::RateLimited {
                    retry_after_seconds,
                } => {
                    let wait = retry_after_seconds
                        .map(Duration::from_secs)
                        .unwrap_or_else(|| backoff(attempt));
                    pace.defer(wait).await;
                    wait <= MAX_RETRY_WAIT
                }
                MusicError::Http {
                    status: 500 | 502 | 503 | 504,
                } => {
                    if attempt + 1 < ATTEMPTS {
                        tokio::time::sleep(backoff(attempt)).await;
                    }
                    true
                }
                _ => false,
            };
            if !retry || attempt + 1 == ATTEMPTS {
                return Err(failure);
            }
        }
        Err(MusicError::Runtime)
    }

    async fn get_once(&self, url: Url, image: bool) -> Result<Vec<u8>, MusicError> {
        let mut response = self
            .client
            .get(url)
            .header(
                header::ACCEPT,
                if image {
                    "image/jpeg,image/png,image/webp"
                } else {
                    "application/json"
                },
            )
            .send()
            .await
            .map_err(transport_error)?;
        match response.status() {
            StatusCode::OK => {}
            StatusCode::NOT_FOUND => return Err(MusicError::NotFound),
            StatusCode::UNAUTHORIZED | StatusCode::FORBIDDEN => {
                return Err(MusicError::AccessDenied);
            }
            StatusCode::TOO_MANY_REQUESTS => {
                return Err(MusicError::RateLimited {
                    retry_after_seconds: response
                        .headers()
                        .get(header::RETRY_AFTER)
                        .and_then(|header| header.to_str().ok())
                        .and_then(|value| retry_after(value, SystemTime::now())),
                });
            }
            status => {
                return Err(MusicError::Http {
                    status: status.as_u16(),
                });
            }
        }
        if response
            .content_length()
            .is_some_and(|len| len > MAX_BODY as u64)
        {
            return Err(MusicError::InvalidResponse);
        }
        if image {
            let kind = response
                .headers()
                .get(header::CONTENT_TYPE)
                .and_then(|value| value.to_str().ok())
                .and_then(|value| value.split(';').next());
            if !matches!(kind, Some("image/jpeg" | "image/png" | "image/webp")) {
                return Err(MusicError::InvalidResponse);
            }
        }
        let mut body = Vec::new();
        while let Some(chunk) = response.chunk().await.map_err(transport_error)? {
            if chunk.len() > MAX_BODY - body.len() {
                return Err(MusicError::InvalidResponse);
            }
            body.extend_from_slice(&chunk);
        }
        Ok(body)
    }
}

fn transport_error(error: reqwest::Error) -> MusicError {
    if error.is_timeout() {
        MusicError::Timeout
    } else {
        MusicError::Network
    }
}

fn retry_after(value: &str, now: SystemTime) -> Option<u64> {
    value.trim().parse().ok().or_else(|| {
        let delay = httpdate::parse_http_date(value)
            .ok()?
            .duration_since(now)
            .unwrap_or_default();
        Some(
            delay
                .as_secs()
                .saturating_add(u64::from(delay.subsec_nanos() != 0)),
        )
    })
}

fn backoff(attempt: u32) -> Duration {
    Duration::from_millis(250 * 2_u64.pow(attempt))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{BufRead, BufReader, Write};
    use std::net::{TcpListener, TcpStream};

    fn request(socket: &mut TcpStream) {
        let mut reader = BufReader::new(socket);
        let mut line = String::new();
        while reader.read_line(&mut line).unwrap() > 0 && line != "\r\n" {
            line.clear();
        }
    }

    fn fixture(responses: &[&'static str]) -> (Url, std::thread::JoinHandle<()>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = Url::parse(&format!("http://{}", listener.local_addr().unwrap())).unwrap();
        let responses = responses.to_vec();
        let handle = std::thread::spawn(move || {
            for answer in responses {
                let (mut socket, _) = listener.accept().unwrap();
                request(&mut socket);
                socket.write_all(answer.as_bytes()).unwrap();
            }
        });
        (url, handle)
    }

    fn client() -> Http {
        Http::with_client(
            Client::builder()
                .no_proxy()
                .timeout(Duration::from_secs(2))
                .build()
                .unwrap(),
        )
    }

    #[tokio::test]
    async fn retries_bounded_transient_status_and_honors_retry_after() {
        let (url, server) = fixture(&[
            "HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\nContent-Length: 0\r\n\r\n",
            "HTTP/1.1 429 Too Many Requests\r\nConnection: close\r\nRetry-After: 0\r\nContent-Length: 0\r\n\r\n",
            "HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: 2\r\n\r\n42",
        ]);
        let start = Instant::now();
        assert_eq!(
            client().json::<u32>(url, &Pace::new(Duration::ZERO)).await,
            Ok(42)
        );
        assert!(start.elapsed() >= backoff(0));
        server.join().unwrap();

        let (url, server) = fixture(&[
            "HTTP/1.1 429 Too Many Requests\r\nRetry-After: 60\r\nContent-Length: 0\r\n\r\n",
        ]);
        let pace = Pace::new(Duration::ZERO);
        let http = client();
        assert_eq!(
            http.json::<u32>(url.clone(), &pace).await,
            Err(MusicError::RateLimited {
                retry_after_seconds: Some(60)
            })
        );
        assert!(matches!(
            http.json::<u32>(url, &pace).await,
            Err(MusicError::RateLimited { .. })
        ));
        server.join().unwrap();
        assert_eq!(
            retry_after("Thu, 01 Jan 1970 00:00:03 GMT", SystemTime::UNIX_EPOCH),
            Some(3)
        );
    }

    #[tokio::test]
    async fn response_limits_and_cancellation_are_enforced() {
        let (url, server) = fixture(&["HTTP/1.1 200 OK\r\nContent-Length: 1048577\r\n\r\n"]);
        assert_eq!(
            client().json::<u32>(url, &Pace::new(Duration::ZERO)).await,
            Err(MusicError::InvalidResponse)
        );
        server.join().unwrap();

        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = Url::parse(&format!("http://{}", listener.local_addr().unwrap())).unwrap();
        let core = crate::Core::open().unwrap();
        let task = Arc::new(core.session_task().unwrap());
        let worker = task.clone();
        let job = tokio::spawn(async move {
            worker
                .run(async move { client().json::<u32>(url, &Pace::new(Duration::ZERO)).await })
                .await
        });
        let (_socket, _) = tokio::time::timeout(Duration::from_secs(2), listener.accept())
            .await
            .unwrap()
            .unwrap();
        task.cancel();
        assert_eq!(
            tokio::time::timeout(Duration::from_secs(1), job)
                .await
                .unwrap()
                .unwrap(),
            Err(MusicError::Cancelled)
        );
    }

    #[tokio::test]
    async fn maps_access_redirect_and_connection_failures() {
        for (response, expected) in [
            (
                "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n",
                MusicError::AccessDenied,
            ),
            (
                "HTTP/1.1 302 Found\r\nLocation: https://example.invalid/\r\nContent-Length: 0\r\n\r\n",
                MusicError::Http { status: 302 },
            ),
        ] {
            let (url, server) = fixture(&[response]);
            let client = Client::builder()
                .no_proxy()
                .redirect(reqwest::redirect::Policy::none())
                .build()
                .unwrap();
            assert_eq!(
                Http::with_client(client)
                    .json::<u32>(url, &Pace::new(Duration::ZERO))
                    .await,
                Err(expected)
            );
            server.join().unwrap();
        }
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = Url::parse(&format!("http://{}", listener.local_addr().unwrap())).unwrap();
        drop(listener);
        assert_eq!(
            client().json::<u32>(url, &Pace::new(Duration::ZERO)).await,
            Err(MusicError::Network)
        );
    }
}
