//! Local interoperability probes, independent of music data and foreign bindings.

use std::{future::Future, sync::OnceLock, time::Duration};
use thiserror::Error;
use tokio::runtime::{Builder, Runtime};
use tokio_util::{sync::CancellationToken, task::AbortOnDropHandle};

const MAX_DEMO_VALUE: i32 = 100;
const MAX_DELAY_MS: u32 = 5_000;
const WORKER_THREADS: u32 = 2;
static RUNTIME: OnceLock<Result<Runtime, CoreError>> = OnceLock::new();

#[derive(Clone, Copy, Debug, Eq, Error, PartialEq)]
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

pub struct CoreInfo {
    pub version: &'static str,
    pub bridge_revision: u32,
    pub worker_threads: u32,
}

pub struct Core {
    runtime: &'static Runtime,
    lifetime: CancellationToken,
}

impl Core {
    pub fn open() -> Result<Self, CoreError> {
        let runtime = RUNTIME
            .get_or_init(|| {
                Builder::new_multi_thread()
                    .worker_threads(WORKER_THREADS as usize)
                    .thread_name("desir-core")
                    .enable_time()
                    .enable_io()
                    .build()
                    .map_err(|_| CoreError::RuntimeUnavailable)
            })
            .as_ref()
            .map_err(|error| *error)?;

        Ok(Self {
            runtime,
            lifetime: CancellationToken::new(),
        })
    }

    pub fn info(&self) -> Result<CoreInfo, CoreError> {
        self.ensure_open()?;
        Ok(CoreInfo {
            version: crate::VERSION,
            bridge_revision: 1,
            worker_threads: WORKER_THREADS,
        })
    }

    /// Converts a diagnostic percentage to basis points.
    pub fn demo_basis_points(&self, value: i32) -> Result<u32, CoreError> {
        self.ensure_open()?;
        demo_basis_points(value)
    }

    pub fn new_demo_request(&self) -> Result<DemoRequest, CoreError> {
        Ok(DemoRequest {
            task: self.session_task()?,
        })
    }

    pub(crate) fn session_task(&self) -> Result<SessionTask, CoreError> {
        self.ensure_open()?;
        Ok(SessionTask {
            runtime: self.runtime,
            cancellation: self.lifetime.child_token(),
        })
    }

    pub fn shutdown(&self) {
        self.lifetime.cancel();
    }

    fn ensure_open(&self) -> Result<(), CoreError> {
        if self.lifetime.is_cancelled() {
            return Err(CoreError::Closed);
        }
        Ok(())
    }
}

impl Drop for Core {
    fn drop(&mut self) {
        self.shutdown();
    }
}

pub struct DemoRequest {
    task: SessionTask,
}

pub(crate) struct SessionTask {
    runtime: &'static Runtime,
    cancellation: CancellationToken,
}

impl DemoRequest {
    pub async fn run(&self, value: i32, delay_ms: u32) -> Result<u32, CoreError> {
        if delay_ms > MAX_DELAY_MS {
            return Err(CoreError::InvalidDelay {
                maximum_ms: MAX_DELAY_MS,
            });
        }
        self.task
            .run(async move {
                tokio::time::sleep(Duration::from_millis(delay_ms.into())).await;
                demo_basis_points(value)
            })
            .await
    }

    pub fn cancel(&self) {
        self.task.cancel();
    }
}

impl SessionTask {
    pub(crate) async fn run<T, E>(
        &self,
        future: impl Future<Output = Result<T, E>> + Send + 'static,
    ) -> Result<T, E>
    where
        T: Send + 'static,
        E: From<CoreError> + Send + 'static,
    {
        let cancellation = self.cancellation.clone();
        self.spawn(async move {
            tokio::select! {
                biased;
                _ = cancellation.cancelled() => Err(CoreError::Cancelled.into()),
                result = future => result,
            }
        })
        .await
        .map_err(|_| CoreError::TaskFailed)?
    }

    pub(crate) fn cancel(&self) {
        self.cancellation.cancel();
    }

    // Dropping a foreign-polled future must not detach its Tokio task.
    fn spawn<T: Send + 'static>(
        &self,
        future: impl Future<Output = T> + Send + 'static,
    ) -> AbortOnDropHandle<T> {
        AbortOnDropHandle::new(self.runtime.spawn(future))
    }
}

fn demo_basis_points(value: i32) -> Result<u32, CoreError> {
    if !(0..=MAX_DEMO_VALUE).contains(&value) {
        return Err(CoreError::InvalidDemoValue {
            maximum: MAX_DEMO_VALUE,
        });
    }
    Ok(value as u32 * 100)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{future::pending, sync::Arc};

    #[test]
    fn initializes_and_reuses_runtime_without_sharing_session_lifetimes() {
        let first = Core::open().unwrap();
        let second = Core::open().unwrap();
        assert!(std::ptr::eq(first.runtime, second.runtime));
        assert_eq!(first.info().unwrap().version, crate::VERSION);
        first.shutdown();
        first.shutdown();
        assert!(matches!(first.info(), Err(CoreError::Closed)));
        assert!(matches!(first.new_demo_request(), Err(CoreError::Closed)));
        assert_eq!(second.demo_basis_points(100), Ok(10_000));
        assert_eq!(second.demo_basis_points(0), Ok(0));
        assert_eq!(
            second.demo_basis_points(-1),
            Err(CoreError::InvalidDemoValue { maximum: 100 })
        );
    }

    #[tokio::test]
    async fn delivers_value_and_typed_errors_after_async_dispatch() {
        let core = Core::open().unwrap();
        let request = core.new_demo_request().unwrap();
        assert_eq!(request.run(37, 1).await, Ok(3_700));
        assert_eq!(
            request.run(101, 1).await,
            Err(CoreError::InvalidDemoValue { maximum: 100 })
        );
        assert_eq!(
            request.run(17, 5_001).await,
            Err(CoreError::InvalidDelay { maximum_ms: 5_000 })
        );
    }

    #[tokio::test]
    async fn cancels_running_session_requests_and_keeps_other_sessions_usable() {
        let core = Core::open().unwrap();
        let request = Arc::new(core.new_demo_request().unwrap());
        let copy = request.clone();
        let job = tokio::spawn(async move { copy.run(2, 5_000).await });
        tokio::task::yield_now().await;
        drop(core);
        assert_eq!(
            tokio::time::timeout(Duration::from_secs(1), job)
                .await
                .unwrap()
                .unwrap(),
            Err(CoreError::Cancelled)
        );
        let other = Core::open().unwrap();
        let cancelled = other.new_demo_request().unwrap();
        cancelled.cancel();
        assert_eq!(cancelled.run(1, 0).await, Err(CoreError::Cancelled));
        assert_eq!(other.new_demo_request().unwrap().run(1, 0).await, Ok(100));
    }

    #[tokio::test]
    async fn dropping_task_handle_releases_running_future() {
        let core = Core::open().unwrap();
        let request = core.new_demo_request().unwrap();
        let (started, running) = tokio::sync::oneshot::channel();
        let (held, released) = tokio::sync::oneshot::channel::<()>();
        let task = request.task.spawn(async move {
            let _held_until_drop = held;
            started.send(()).unwrap();
            pending::<()>().await;
        });
        running.await.unwrap();
        drop(task);
        assert!(
            tokio::time::timeout(Duration::from_secs(1), released)
                .await
                .unwrap()
                .is_err()
        );
    }
}
