use crate::error::{SandboxError, SandboxResult, FORBIDDEN_BINARY, INVALID_REQUEST};
use std::collections::HashSet;
use std::fs;
use std::path::Path;

pub fn is_elf(path: &Path) -> bool {
    let meta = match fs::metadata(path) {
        Ok(meta) => meta,
        Err(_) => return false,
    };
    if !meta.is_file() || meta.len() < 4 {
        return false;
    }
    let mut header = [0u8; 4];
    use std::io::Read as _;
    let mut file = match fs::File::open(path) {
        Ok(file) => file,
        Err(_) => return false,
    };
    if file.read_exact(&mut header).is_err() {
        return false;
    }
    header[0] == 0x7F && header[1] == b'E' && header[2] == b'L' && header[3] == b'F'
}

pub fn scan_directory(root: &Path, whitelist_so: &HashSet<String>) -> Vec<String> {
    let mut violations = Vec::new();
    if !root.exists() {
        return violations;
    }
    walk(root, root, whitelist_so, &mut violations);
    violations
}

fn walk(root: &Path, dir: &Path, whitelist_so: &HashSet<String>, violations: &mut Vec<String>) {
    let entries = match fs::read_dir(dir) {
        Ok(entries) => entries,
        Err(_) => return,
    };
    let mut paths: Vec<_> = entries.flatten().map(|e| e.path()).collect();
    paths.sort();
    for path in paths {
        if path.is_dir() {
            walk(root, &path, whitelist_so, violations);
            continue;
        }
        if is_elf(&path) {
            violations.push(format!("ELF:{}", relative(root, &path)));
        }
        if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
            if name.ends_with(".so") && !whitelist_so.contains(name) {
                violations.push(format!("SO:{}", relative(root, &path)));
            }
        }
    }
}

fn relative(root: &Path, path: &Path) -> String {
    path.strip_prefix(root)
        .unwrap_or(path)
        .to_string_lossy()
        .replace('\\', "/")
}

pub fn assert_safe(root: &Path, whitelist_so: &HashSet<String>) -> SandboxResult<()> {
    let violations = scan_directory(root, whitelist_so);
    if violations.is_empty() {
        return Ok(());
    }
    Err(SandboxError::new(
        FORBIDDEN_BINARY,
        format!("forbidden binary in sandbox: {}", violations.join(",")),
    ))
}

pub fn reject_linux_binary_launch(command_line: &str) -> SandboxResult<()> {
    let lower = command_line.to_lowercase();
    const TOKENS: [&str; 4] = ["proot", "qemu", "termux", "dsh-go"];
    if TOKENS.iter().any(|token| lower.contains(token)) || lower.contains(" dsh") {
        return Err(SandboxError::new(
            crate::error::LINUX_BINARY,
            "proot/qemu/termux launch of DSH Linux binary is forbidden",
        ));
    }
    Ok(())
}

pub fn reject_unknown_method(method: &str, allowed: &[&str]) -> SandboxResult<()> {
    if !allowed.contains(&method) {
        return Err(SandboxError::new(
            INVALID_REQUEST,
            format!("method not allowed: {method}"),
        ));
    }
    Ok(())
}
