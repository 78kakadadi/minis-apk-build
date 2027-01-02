use crate::error::{SandboxError, SandboxResult, INVALID_REQUEST};
use std::fs;
use std::path::{Component, Path, PathBuf};

pub struct SandboxFsGuard {
    root: PathBuf,
}

impl SandboxFsGuard {
    pub fn new(root: &Path) -> Self {
        let absolute = fs::canonicalize(root).unwrap_or_else(|_| root.to_path_buf());
        Self {
            root: normalize(&absolute),
        }
    }

    pub fn root(&self) -> &Path {
        &self.root
    }

    pub fn resolve(&self, relative_path: &str) -> SandboxResult<PathBuf> {
        if relative_path.trim().is_empty()
            || relative_path.starts_with('/')
            || relative_path.contains('\0')
        {
            return Err(SandboxError::new(INVALID_REQUEST, "invalid sandbox path"));
        }
        let candidate = normalize(&self.root.join(relative_path));
        if !candidate.starts_with(&self.root) {
            return Err(SandboxError::new(INVALID_REQUEST, "path escapes sandbox"));
        }
        Ok(candidate)
    }

    pub fn write_text(&self, relative_path: &str, text: &str) -> SandboxResult<u64> {
        let target = self.resolve(relative_path)?;
        if let Some(parent) = target.parent() {
            fs::create_dir_all(parent).map_err(io_error)?;
        }
        fs::write(&target, text).map_err(io_error)?;
        Ok(fs::metadata(&target).map(|m| m.len()).unwrap_or(0))
    }

    pub fn read_text(&self, relative_path: &str) -> SandboxResult<String> {
        let target = self.resolve(relative_path)?;
        fs::read_to_string(&target).map_err(io_error)
    }

    pub fn usage_bytes(&self) -> u64 {
        sum_tree(&self.root)
    }
}

fn io_error(error: std::io::Error) -> SandboxError {
    SandboxError::new(INVALID_REQUEST, format!("sandbox io: {error}"))
}

fn normalize(path: &Path) -> PathBuf {
    let mut out = PathBuf::new();
    for component in path.components() {
        match component {
            Component::Prefix(prefix) => out.push(prefix.as_os_str()),
            Component::RootDir => out.push(Component::RootDir.as_os_str()),
            Component::CurDir => {}
            Component::ParentDir => {
                if !out.pop() {
                    out.push("..");
                }
            }
            Component::Normal(part) => out.push(part),
        }
    }
    out
}

fn sum_tree(dir: &Path) -> u64 {
    let mut total = 0u64;
    if let Ok(entries) = fs::read_dir(dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if let Ok(meta) = fs::metadata(&path) {
                if meta.is_dir() {
                    total += sum_tree(&path);
                } else {
                    total += meta.len();
                }
            }
        }
    }
    total
}
