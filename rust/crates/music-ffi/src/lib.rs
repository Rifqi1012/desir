//! UniFFI façade for the portable music core.

mod catalog;

use std::sync::Arc;
use thiserror::Error;

uniffi::setup_scaffolding!();

/// Version of the music core linked into this library.
#[uniffi::export]
pub fn core_version() -> String {
    music_core::VERSION.to_owned()
}

#[derive(uniffi::Record)]
pub struct CoreInfo {
    pub version: String,
    pub bridge_revision: u32,
    pub worker_threads: u32,
}

#[derive(Debug, Error, uniffi::Error)]
pub enum CoreError {
    #[error("Demo value must be in 0..={maximum}.")]
    InvalidDemoValue { maximum: i32 },
    #[error("Demo delay must be at most {maximum_ms} ms.")]
    InvalidDelay { maximum_ms: u32 },
    #[error("The core session is closed.")]
    Closed,
    #[error("The asynchronous operation was cancelled.")]
    Cancelled,
    #[error("The native runtime could not be initialized.")]
    RuntimeUnavailable,
    #[error("The asynchronous runtime could not complete the operation.")]
    TaskFailed,
}

impl From<music_core::CoreError> for CoreError {
    fn from(error: music_core::CoreError) -> Self {
        use music_core::CoreError as NativeError;
        match error {
            NativeError::InvalidDemoValue { maximum } => Self::InvalidDemoValue { maximum },
            NativeError::InvalidDelay { maximum_ms } => Self::InvalidDelay { maximum_ms },
            NativeError::Closed => Self::Closed,
            NativeError::Cancelled => Self::Cancelled,
            NativeError::RuntimeUnavailable => Self::RuntimeUnavailable,
            NativeError::TaskFailed => Self::TaskFailed,
        }
    }
}

#[derive(uniffi::Object)]
pub struct CoreSession {
    core: music_core::Core,
}

#[uniffi::export]
impl CoreSession {
    #[uniffi::constructor]
    pub fn open() -> Result<Arc<Self>, CoreError> {
        Ok(Arc::new(Self {
            core: music_core::Core::open()?,
        }))
    }

    pub fn info(&self) -> Result<CoreInfo, CoreError> {
        let info = self.core.info()?;
        Ok(CoreInfo {
            version: info.version.to_owned(),
            bridge_revision: info.bridge_revision,
            worker_threads: info.worker_threads,
        })
    }

    pub fn demo_basis_points(&self, value: i32) -> Result<u32, CoreError> {
        Ok(self.core.demo_basis_points(value)?)
    }

    pub fn new_demo_request(&self) -> Result<Arc<DemoRequest>, CoreError> {
        Ok(Arc::new(DemoRequest {
            request: self.core.new_demo_request()?,
        }))
    }

    pub fn new_catalog_request(&self) -> Result<Arc<catalog::MusicRequest>, catalog::MusicError> {
        Ok(Arc::new(catalog::MusicRequest {
            request: music_core::music::CatalogRequest::new(&self.core)?,
        }))
    }

    pub fn shutdown(&self) {
        self.core.shutdown();
    }
}

/// Diagnostic request; never carries provider or playback data.
#[derive(uniffi::Object)]
pub struct DemoRequest {
    request: music_core::DemoRequest,
}

#[uniffi::export]
impl DemoRequest {
    pub async fn run(&self, value: i32, delay_ms: u32) -> Result<u32, CoreError> {
        Ok(self.request.run(value, delay_ms).await?)
    }

    pub fn cancel(&self) {
        self.request.cancel();
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn reports_linked_core_version() {
        assert_eq!(super::core_version(), env!("CARGO_PKG_VERSION"));
    }
}
