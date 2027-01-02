use std::{
    io::{self, BufRead, BufReader, Write},
    os::unix::net::UnixStream,
    sync::Once,
};

use android_logger::Config;
use log::{debug, error, LevelFilter};

pub const DB_PATH: &str = "/data/adb/mipush_zygisk/apps.db";
pub const DEVICE_CONFIG_PATH: &str = "/data/adb/mipush_zygisk/device.conf";

pub fn companion_handler(stream: &mut UnixStream) {
    static LOG_INIT: Once = Once::new();
    LOG_INIT.call_once(|| {
        android_logger::init_once(
            Config::default()
                .with_max_level(LevelFilter::Debug)
                .with_tag("MiPushZygiskServer"),
        );
    });

    if let Err(err) = handle_query(stream) {
        error!("companion query failed: {err}");
        let _ = stream.write_all(&[0u8]);
    }
}

fn handle_query(stream: &mut UnixStream) -> io::Result<()> {
    let mut reader = BufReader::new(&mut *stream);

    let mut package_name = String::new();
    reader.read_line(&mut package_name)?;
    let package_name = package_name.trim_end();

    let mut process_name = String::new();
    reader.read_line(&mut process_name)?;
    let process_name = process_name.trim_end();

    let should_hook = check_config(package_name, process_name)?;
    // Wire protocol: one byte. 0 = do not hook, 1 = phone, 2 = tablet, 3 = foldable.
    let profile_code = if should_hook {
        read_device_profile_code()
    } else {
        0
    };
    debug!(
        "query pkg={package_name} process={process_name} should_hook={should_hook} profile={profile_code}"
    );

    stream.write_all(&[profile_code])?;
    stream.flush()?;

    Ok(())
}

/// Reads `device=foldable|tablet|phone` from `/data/adb/mipush_zygisk/device.conf`.
/// Missing or invalid configuration falls back to the default profile.
fn read_device_profile_code() -> u8 {
    let content = match std::fs::read_to_string(DEVICE_CONFIG_PATH) {
        Ok(content) => content,
        Err(err) => {
            debug!("read device.conf failed: {err}; using default profile");
            return crate::config::DeviceProfile::DEFAULT.code();
        }
    };
    for raw_line in content.lines() {
        let line = raw_line.split('#').next().unwrap_or("").trim();
        if line.is_empty() {
            continue;
        }
        let Some((key, value)) = line.split_once('=') else {
            continue;
        };
        let key = key.trim();
        if key.eq_ignore_ascii_case("device")
            || key.eq_ignore_ascii_case("profile")
            || key.eq_ignore_ascii_case("model")
        {
            if let Some(profile) = crate::config::DeviceProfile::parse(value) {
                return profile.code();
            }
        }
    }
    crate::config::DeviceProfile::DEFAULT.code()
}

fn check_config(package_name: &str, process_name: &str) -> io::Result<bool> {
    // 优先读取 SQLite 数据库（应用导出的唯一数据源）。
    match check_database(package_name) {
        Ok(Some(hit)) => return Ok(hit),
        Ok(None) => {}
        Err(err) => debug!("read database failed: {err}"),
    }

    Ok(false)
}

/// 返回 Ok(None) 表示数据库不可用（不存在/没有表），当前没有回退配置。
fn check_database(package_name: &str) -> Result<Option<bool>, Box<dyn std::error::Error>> {
    if !std::path::Path::new(DB_PATH).exists() {
        return Ok(None);
    }

    let connection = rusqlite::Connection::open_with_flags(
        DB_PATH,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY,
    )?;

    let mut statement = match connection
        .prepare("SELECT 1 FROM packages WHERE package = ?1 AND enabled = 1")
    {
        Ok(statement) => statement,
        Err(_) => return Ok(None),
    };

    if !crate::config::is_managed_package(package_name) {
        return Ok(Some(false));
    }

    let mut rows = statement.query([package_name])?;
    Ok(Some(rows.next()?.is_some()))
}

#[allow(dead_code)]
fn matches_line(line: &str, package_name: &str, process_name: &str) -> bool {
    if !crate::config::is_managed_package(package_name) {
        return false;
    }

    let line = line.trim();
    if line.is_empty() || line.starts_with('#') {
        return false;
    }

    match line.split_once('|') {
        Some((package, process)) => {
            let package = package.trim();
            let process = process.trim();
            package == package_name
                && crate::config::is_managed_package(package)
                && (process.is_empty()
                    || (process == process_name
                        && crate::config::is_valid_process_name(package, process)))
        }
        None => line == package_name && crate::config::is_managed_package(line),
    }
}

#[cfg(test)]
mod tests {
    use super::matches_line;

    #[test]
    fn package_only_matches_all_processes() {
        assert!(matches_line(
            "com.example.app",
            "com.example.app",
            "com.example.app"
        ));
        assert!(matches_line(
            "com.example.app",
            "com.example.app",
            "com.example.app:push"
        ));
    }

    #[test]
    fn process_specific_line_matches_only_that_process() {
        assert!(matches_line(
            "com.example.app|com.example.app:push",
            "com.example.app",
            "com.example.app:push",
        ));
        assert!(!matches_line(
            "com.example.app|com.example.app:push",
            "com.example.app",
            "com.example.app",
        ));
    }

    #[test]
    fn system_and_xiaomi_family_lines_never_match() {
        assert!(!matches_line(
            "com.xiaomi.smarthome",
            "com.xiaomi.smarthome",
            "com.xiaomi.smarthome"
        ));
        assert!(!matches_line(
            "com.android.settings",
            "com.android.settings",
            "com.android.settings"
        ));
    }
}
