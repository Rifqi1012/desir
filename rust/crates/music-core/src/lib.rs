//! Platform-independent business logic for Desir.

mod diagnostics;
pub mod music;

pub use diagnostics::{Core, CoreError, CoreInfo, DemoRequest};

/// Version of the compiled music core.
pub const VERSION: &str = env!("CARGO_PKG_VERSION");

#[cfg(test)]
mod tests {
    use super::VERSION;

    #[test]
    fn exports_workspace_version() {
        assert_eq!(
            VERSION.split('-').next(),
            Some(concat!(
                env!("CARGO_PKG_VERSION_MAJOR"),
                ".",
                env!("CARGO_PKG_VERSION_MINOR"),
                ".",
                env!("CARGO_PKG_VERSION_PATCH"),
            )),
        );
    }
}
