//! Spoof configuration for MiPushZygisk.
//!
//! Three HyperOS device profiles are supported and selected globally through
//! `/data/adb/mipush_zygisk/device.conf` (`device=foldable|tablet|phone`):
//!   phone    = Redmi K30 5G (picasso), HyperOS 1.0
//!   tablet   = Xiaomi Pad 8 (yupei / 25097RP43C), HyperOS 4.0.12.0.XPZCNXM, Android 17
//!   foldable = Xiaomi MIX Fold 4 (goku / 24072PX77C), HyperOS 3.0.309.0.WNVCNXM, Android 16
//! The default profile is foldable.
//! Package entries in apps.db control whether a process is hooked; the device
//! profile only controls which identity properties are injected.

pub const XMSF_PACKAGE_NAME: &str = "com.xiaomi.xmsf";

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum DeviceProfile {
    Phone,
    Tablet,
    Foldable,
}

impl DeviceProfile {
    pub const DEFAULT: DeviceProfile = DeviceProfile::Foldable;

    pub fn code(self) -> u8 {
        match self {
            DeviceProfile::Phone => 1,
            DeviceProfile::Tablet => 2,
            DeviceProfile::Foldable => 3,
        }
    }

    pub fn parse(value: &str) -> Option<DeviceProfile> {
        let v = value.trim().to_ascii_lowercase();
        match v.as_str() {
            "phone" | "mobile" | "k30" | "redmi_k30_5g" => Some(DeviceProfile::Phone),
            "tablet" | "pad" | "pad_8" | "xiaomi_pad_8" => Some(DeviceProfile::Tablet),
            "foldable" | "fold" | "mix_fold_4" | "xiaomi_mix_fold_4" => Some(DeviceProfile::Foldable),
            _ => None,
        }
    }

    pub fn name(self) -> &'static str {
        match self {
            DeviceProfile::Phone => "phone",
            DeviceProfile::Tablet => "tablet",
            DeviceProfile::Foldable => "foldable",
        }
    }

    pub fn from_code(code: u8) -> Option<DeviceProfile> {
        match code {
            1 => Some(DeviceProfile::Phone),
            2 => Some(DeviceProfile::Tablet),
            3 => Some(DeviceProfile::Foldable),
            _ => None,
        }
    }
}

pub fn profile_name(code: u8) -> &'static str {
    DeviceProfile::from_code(code).map(DeviceProfile::name).unwrap_or("none")
}

#[derive(Clone, Copy)]
pub struct SpoofProps<'a> {
    pub system_properties: &'a [(&'a str, &'a str)],
    pub build_properties: &'a [(&'a str, &'a str)],
    pub build_version_properties: &'a [(&'a str, &'a str)],
}
pub const PHONE_SPOOF_PROPS: SpoofProps<'static> = SpoofProps {
    system_properties: &[
        ("ro.build.hw_emui_api_level", ""),
        ("ro.build.version.emui", ""),
        ("ro.vendor.build.emui", ""),
        ("ro.huawei.build.display.id", ""),
        ("ro.build.flyme.version", ""),
        ("ro.flyme.version.id", ""),
        ("ro.build.meizu.rom", ""),
        ("ro.build.version.opporom", ""),
        ("ro.build.version.oplusrom", ""),
        ("ro.coloros.version", ""),
        ("ro.vivo.os.name", ""),
        ("ro.vivo.os.version", ""),
        ("ro.funtouch.version", ""),
        ("ro.oneplus.version", ""),
        ("ro.oxygen.version", ""),
        ("ro.samsung.smd.version", ""),
        ("ro.build.scafe.version", ""),
        ("persist.sys.oppo.region", ""),
        ("ro.oppo.regionmark", ""),
        ("ro.hw.country", ""),
        ("ro.csc.countryiso_code", ""),
        ("gsm.vivo.countrycode", ""),
        ("persist.sys.oem.region", ""),
        ("ro.product.brand", "Xiaomi"),
        ("ro.product.manufacturer", "Xiaomi"),
        ("ro.product.model", "Redmi K30 5G"),
        ("ro.product.device", "picasso"),
        ("ro.product.name", "picasso"),
        ("ro.product.board", "picasso"),
        ("ro.product.marketname", "Redmi K30 5G"),
        ("ro.product.model_for_attestation", "Redmi K30 5G"),
        ("ro.product.device_for_attestation", "picasso"),
        ("ro.product.name_for_attestation", "picasso"),
        ("ro.product.vendor.model", "Redmi K30 5G"),
        ("ro.product.odm.model", "Redmi K30 5G"),
        ("ro.product.cpu.abi", "arm64-v8a"),
        ("ro.product.cpu.abi2", "armeabi-v7a"),
        ("ro.product.cpu.abilist", "arm64-v8a,armeabi-v7a,armeabi"),
        ("ro.product.cpu.abilist32", "armeabi-v7a,armeabi"),
        ("ro.product.cpu.abilist64", "arm64-v8a"),
        ("ro.miui.version.code_time", "1726704000"),
        ("ro.mi.os.version.code", "1"),
        ("ro.mi.os.version.name", "OS1.0"),
        ("ro.mi.os.version.incremental", "OS1.0.5.0.TKXCNXM"),
        ("ro.miui.cust_device", "picasso"),
        ("ro.miui.cust_variant", "cn"),
        ("ro.product.mod_device", "picasso"),
        ("ro.miui.notch", "1"),
        ("ro.build.display.id", "TKQ1.221114.001"),
        ("ro.build.id", "TKQ1.221114.001"),
        ("ro.build.version.incremental", "OS1.0.5.0.TKXCNXM"),
        ("ro.build.version.release", "13"),
        ("ro.build.version.security_patch", "2024-01-01"),
        ("ro.build.description", "picasso-user 13 TKQ1.221114.001 OS1.0.5.0.TKXCNXM release-keys"),
        ("ro.build.product", "picasso"),
        ("ro.product.system.manufacturer", "Xiaomi"),
        ("ro.product.vendor.brand", "Xiaomi"),
        ("ro.product.vendor.manufacturer", "Xiaomi"),
        ("ro.build.fingerprint", "Xiaomi/picasso/picasso:13/TKQ1.221114.001/OS1.0.5.0.TKXCNXM:user/release-keys"),
        ("ro.miui.ui.version.name", "V816"),
        ("ro.miui.ui.version.code", "816"),
        ("ro.miui.build.region", "cn"),
        ("ro.miui.internal.storage", "/sdcard/"),
        ("ro.miui.has_gmscore", "1"),
        ("ro.miui.has_security_keyboard", "1"),
        ("ro.fota.oem", "Xiaomi"),
        ("ro.rom.zone", "1"),
        ("ro.mi.development", "false"),
        ("ro.build.type", "user"),
        ("ro.build.user", "builder"),
        ("ro.build.host", "miui-build"),
        ("ro.build.tags", "release-keys"),
        ("ro.product.property_source_order", "odm,vendor,product,system_ext,system"),
        ("ro.miui.region", "CN"),
        ("ro.vendor.miui.region", "CN"),
        ("ro.product.locale", "zh-CN"),
        ("ro.product.locale.region", "CN"),
        ("ro.product.locale.language", "zh"),
        ("ro.product.country.region", "CN"),
        ("persist.sys.country", "CN"),
        ("persist.sys.miconnect.running", "1"),
        ("persist.sys.millet.handshake", "true"),
        ("persist.sys.brightmillet.enable", "true"),
        ("ro.miui.enable_cloud_verify", "true"),
        ("ro.vendor.radio.build_region", "cn"),
        ("ro.vendor.radio.build_profile", "miui"),
        ("sys.boot_completed", "1"),
    ],
    build_properties: &[
        ("BOARD", "picasso"),
        ("BRAND", "Xiaomi"),
        ("MANUFACTURER", "Xiaomi"),
        ("MODEL", "Redmi K30 5G"),
        ("DEVICE", "picasso"),
        ("PRODUCT", "picasso"),
        ("DISPLAY", "TKQ1.221114.001"),
        ("CPU_ABI", "arm64-v8a"),
        ("CPU_ABI2", "armeabi-v7a"),
        ("FINGERPRINT", "Xiaomi/picasso/picasso:13/TKQ1.221114.001/OS1.0.5.0.TKXCNXM:user/release-keys"),
        ("HOST", "miui-build"),
        ("ID", "TKQ1.221114.001"),
        ("TAGS", "release-keys"),
        ("TYPE", "user"),
        ("USER", "builder"),
    ],
    build_version_properties: &[
        ("INCREMENTAL", "OS1.0.5.0.TKXCNXM"),
        ("RELEASE", "13"),
        ("SECURITY_PATCH", "2024-01-01"),
    ],
};

pub const TABLET_SPOOF_PROPS: SpoofProps<'static> = SpoofProps {
    system_properties: &[
        ("ro.build.hw_emui_api_level", ""),
        ("ro.build.version.emui", ""),
        ("ro.vendor.build.emui", ""),
        ("ro.huawei.build.display.id", ""),
        ("ro.build.flyme.version", ""),
        ("ro.flyme.version.id", ""),
        ("ro.build.meizu.rom", ""),
        ("ro.build.version.opporom", ""),
        ("ro.build.version.oplusrom", ""),
        ("ro.coloros.version", ""),
        ("ro.vivo.os.name", ""),
        ("ro.vivo.os.version", ""),
        ("ro.funtouch.version", ""),
        ("ro.oneplus.version", ""),
        ("ro.oxygen.version", ""),
        ("ro.samsung.smd.version", ""),
        ("ro.build.scafe.version", ""),
        ("persist.sys.oppo.region", ""),
        ("ro.oppo.regionmark", ""),
        ("ro.hw.country", ""),
        ("ro.csc.countryiso_code", ""),
        ("gsm.vivo.countrycode", ""),
        ("persist.sys.oem.region", ""),
        ("ro.product.brand", "Xiaomi"),
        ("ro.product.manufacturer", "Xiaomi"),
        ("ro.product.model", "25097RP43C"),
        ("ro.product.device", "yupei"),
        ("ro.product.name", "yupei"),
        ("ro.product.board", "yupei"),
        ("ro.product.marketname", "Xiaomi Pad 8"),
        ("ro.product.model_for_attestation", "25097RP43C"),
        ("ro.product.device_for_attestation", "yupei"),
        ("ro.product.name_for_attestation", "yupei"),
        ("ro.product.vendor.model", "25097RP43C"),
        ("ro.product.odm.model", "25097RP43C"),
        ("ro.product.cpu.abi", "arm64-v8a"),
        ("ro.product.cpu.abi2", "armeabi-v7a"),
        ("ro.product.cpu.abilist", "arm64-v8a,armeabi-v7a,armeabi"),
        ("ro.product.cpu.abilist32", "armeabi-v7a,armeabi"),
        ("ro.product.cpu.abilist64", "arm64-v8a"),
        ("ro.miui.version.code_time", "1726704000"),
        ("ro.mi.os.version.code", "4"),
        ("ro.mi.os.version.name", "OS4.0"),
        ("ro.mi.os.version.incremental", "OS4.0.12.0.XPZCNXM"),
        ("ro.miui.cust_device", "yupei"),
        ("ro.miui.cust_variant", "cn"),
        ("ro.product.mod_device", "yupei"),
        ("ro.miui.notch", "0"),
        ("ro.build.display.id", "CP2A.260605.016"),
        ("ro.build.id", "CP2A.260605.016"),
        ("ro.build.version.incremental", "17OS4.0.261026.234932407.QCPDCN.S"),
        ("ro.build.version.release", "17"),
        ("ro.build.version.security_patch", "2026-10-01"),
        ("ro.build.description", "yupei-user 17 CP2A.260605.016 17OS4.0.261026.234932407.QCPDCN.S release-keys"),
        ("ro.build.product", "yupei"),
        ("ro.product.system.manufacturer", "Xiaomi"),
        ("ro.product.vendor.brand", "Xiaomi"),
        ("ro.product.vendor.manufacturer", "Xiaomi"),
        ("ro.build.fingerprint", "Xiaomi/yupei/yupei:17/CP2A.260605.016/17OS4.0.261026.234932407.QCPDCN.S:user/release-keys"),
        ("ro.miui.ui.version.name", "V816"),
        ("ro.miui.ui.version.code", "816"),
        ("ro.miui.build.region", "cn"),
        ("ro.miui.internal.storage", "/sdcard/"),
        ("ro.miui.has_gmscore", "1"),
        ("ro.miui.has_security_keyboard", "1"),
        ("ro.fota.oem", "Xiaomi"),
        ("ro.rom.zone", "1"),
        ("ro.mi.development", "false"),
        ("ro.build.type", "user"),
        ("ro.build.user", "builder"),
        ("ro.build.host", "miui-build"),
        ("ro.build.tags", "release-keys"),
        ("ro.product.property_source_order", "odm,vendor,product,system_ext,system"),
        ("ro.miui.region", "CN"),
        ("ro.vendor.miui.region", "CN"),
        ("ro.product.locale", "zh-CN"),
        ("ro.product.locale.region", "CN"),
        ("ro.product.locale.language", "zh"),
        ("ro.product.country.region", "CN"),
        ("persist.sys.country", "CN"),
        ("persist.sys.miconnect.running", "1"),
        ("persist.sys.millet.handshake", "true"),
        ("persist.sys.brightmillet.enable", "true"),
        ("ro.miui.enable_cloud_verify", "true"),
        ("ro.vendor.radio.build_region", "cn"),
        ("ro.vendor.radio.build_profile", "miui"),
        ("sys.boot_completed", "1"),
    ],
    build_properties: &[
        ("BOARD", "yupei"),
        ("BRAND", "Xiaomi"),
        ("MANUFACTURER", "Xiaomi"),
        ("MODEL", "25097RP43C"),
        ("DEVICE", "yupei"),
        ("PRODUCT", "yupei"),
        ("DISPLAY", "CP2A.260605.016"),
        ("CPU_ABI", "arm64-v8a"),
        ("CPU_ABI2", "armeabi-v7a"),
        ("FINGERPRINT", "Xiaomi/yupei/yupei:17/CP2A.260605.016/17OS4.0.261026.234932407.QCPDCN.S:user/release-keys"),
        ("HOST", "miui-build"),
        ("ID", "CP2A.260605.016"),
        ("TAGS", "release-keys"),
        ("TYPE", "user"),
        ("USER", "builder"),
    ],
    build_version_properties: &[
        ("INCREMENTAL", "17OS4.0.261026.234932407.QCPDCN.S"),
        ("RELEASE", "17"),
        ("SECURITY_PATCH", "2026-10-01"),
    ],
};

pub const FOLDABLE_SPOOF_PROPS: SpoofProps<'static> = SpoofProps {
    system_properties: &[
        ("ro.build.hw_emui_api_level", ""),
        ("ro.build.version.emui", ""),
        ("ro.vendor.build.emui", ""),
        ("ro.huawei.build.display.id", ""),
        ("ro.build.flyme.version", ""),
        ("ro.flyme.version.id", ""),
        ("ro.build.meizu.rom", ""),
        ("ro.build.version.opporom", ""),
        ("ro.build.version.oplusrom", ""),
        ("ro.coloros.version", ""),
        ("ro.vivo.os.name", ""),
        ("ro.vivo.os.version", ""),
        ("ro.funtouch.version", ""),
        ("ro.oneplus.version", ""),
        ("ro.oxygen.version", ""),
        ("ro.samsung.smd.version", ""),
        ("ro.build.scafe.version", ""),
        ("persist.sys.oppo.region", ""),
        ("ro.oppo.regionmark", ""),
        ("ro.hw.country", ""),
        ("ro.csc.countryiso_code", ""),
        ("gsm.vivo.countrycode", ""),
        ("persist.sys.oem.region", ""),
        ("ro.product.brand", "Xiaomi"),
        ("ro.product.manufacturer", "Xiaomi"),
        ("ro.product.model", "24072PX77C"),
        ("ro.product.device", "goku"),
        ("ro.product.name", "goku"),
        ("ro.product.board", "goku"),
        ("ro.product.marketname", "Xiaomi MIX Fold 4"),
        ("ro.product.model_for_attestation", "24072PX77C"),
        ("ro.product.device_for_attestation", "goku"),
        ("ro.product.name_for_attestation", "goku"),
        ("ro.product.vendor.model", "24072PX77C"),
        ("ro.product.odm.model", "24072PX77C"),
        ("ro.product.cpu.abi", "arm64-v8a"),
        ("ro.product.cpu.abi2", "armeabi-v7a"),
        ("ro.product.cpu.abilist", "arm64-v8a,armeabi-v7a,armeabi"),
        ("ro.product.cpu.abilist32", "armeabi-v7a,armeabi"),
        ("ro.product.cpu.abilist64", "arm64-v8a"),
        ("ro.miui.version.code_time", "1726704000"),
        ("ro.mi.os.version.code", "3"),
        ("ro.mi.os.version.name", "OS3.0"),
        ("ro.mi.os.version.incremental", "OS3.0.309.0.WNVCNXM"),
        ("ro.miui.cust_device", "goku"),
        ("ro.miui.cust_variant", "cn"),
        ("ro.product.mod_device", "goku"),
        ("ro.miui.notch", "1"),
        ("ro.build.display.id", "BP2A.250605.031.A3"),
        ("ro.build.id", "BP2A.250605.031.A3"),
        ("ro.build.version.incremental", "OS3.0.309.0.WNVCNXM"),
        ("ro.build.version.release", "16"),
        ("ro.build.version.security_patch", "2026-08-01"),
        ("ro.build.description", "goku-user 16 BP2A.250605.031.A3 OS3.0.309.0.WNVCNXM release-keys"),
        ("ro.build.product", "goku"),
        ("ro.product.system.manufacturer", "Xiaomi"),
        ("ro.product.vendor.brand", "Xiaomi"),
        ("ro.product.vendor.manufacturer", "Xiaomi"),
        ("ro.build.fingerprint", "Xiaomi/goku/goku:16/BP2A.250605.031.A3/OS3.0.309.0.WNVCNXM:user/release-keys"),
        ("ro.miui.ui.version.name", "V816"),
        ("ro.miui.ui.version.code", "816"),
        ("ro.miui.build.region", "cn"),
        ("ro.miui.internal.storage", "/sdcard/"),
        ("ro.miui.has_gmscore", "1"),
        ("ro.miui.has_security_keyboard", "1"),
        ("ro.fota.oem", "Xiaomi"),
        ("ro.rom.zone", "1"),
        ("ro.mi.development", "false"),
        ("ro.build.type", "user"),
        ("ro.build.user", "builder"),
        ("ro.build.host", "miui-build"),
        ("ro.build.tags", "release-keys"),
        ("ro.product.property_source_order", "odm,vendor,product,system_ext,system"),
        ("ro.miui.region", "CN"),
        ("ro.vendor.miui.region", "CN"),
        ("ro.product.locale", "zh-CN"),
        ("ro.product.locale.region", "CN"),
        ("ro.product.locale.language", "zh"),
        ("ro.product.country.region", "CN"),
        ("persist.sys.country", "CN"),
        ("persist.sys.miconnect.running", "1"),
        ("persist.sys.millet.handshake", "true"),
        ("persist.sys.brightmillet.enable", "true"),
        ("ro.miui.enable_cloud_verify", "true"),
        ("ro.vendor.radio.build_region", "cn"),
        ("ro.vendor.radio.build_profile", "miui"),
        ("sys.boot_completed", "1"),
    ],
    build_properties: &[
        ("BOARD", "goku"),
        ("BRAND", "Xiaomi"),
        ("MANUFACTURER", "Xiaomi"),
        ("MODEL", "24072PX77C"),
        ("DEVICE", "goku"),
        ("PRODUCT", "goku"),
        ("DISPLAY", "BP2A.250605.031.A3"),
        ("CPU_ABI", "arm64-v8a"),
        ("CPU_ABI2", "armeabi-v7a"),
        ("FINGERPRINT", "Xiaomi/goku/goku:16/BP2A.250605.031.A3/OS3.0.309.0.WNVCNXM:user/release-keys"),
        ("HOST", "miui-build"),
        ("ID", "BP2A.250605.031.A3"),
        ("TAGS", "release-keys"),
        ("TYPE", "user"),
        ("USER", "builder"),
    ],
    build_version_properties: &[
        ("INCREMENTAL", "OS3.0.309.0.WNVCNXM"),
        ("RELEASE", "16"),
        ("SECURITY_PATCH", "2026-08-01"),
    ],
};

struct PackageProps<'a> {
    package_name: &'a str,
    system_properties: &'a [(&'a str, &'a str)],
    build_properties: &'a [(&'a str, &'a str)],
    build_version_properties: &'a [(&'a str, &'a str)],
}

const PACKAGE_PROPS: &[PackageProps] = &[PackageProps {
    package_name: XMSF_PACKAGE_NAME,
    system_properties: &[("mipush.zygisk.enabled", "true")],
    build_properties: &[],
    build_version_properties: &[],
}];

pub fn get_properties_for_package(pkg: &str, profile_code: u8) -> SpoofProps<'static> {
    if let Some(entry) = PACKAGE_PROPS.iter().find(|p| p.package_name == pkg) {
        return SpoofProps {
            system_properties: entry.system_properties,
            build_properties: entry.build_properties,
            build_version_properties: entry.build_version_properties,
        };
    }
    match DeviceProfile::from_code(profile_code).unwrap_or(DeviceProfile::DEFAULT) {
        DeviceProfile::Phone => PHONE_SPOOF_PROPS,
        DeviceProfile::Tablet => TABLET_SPOOF_PROPS,
        DeviceProfile::Foldable => FOLDABLE_SPOOF_PROPS,
    }
}

pub fn is_managed_package(package_name: &str) -> bool {
    let package_name = package_name.trim();
    if package_name == "android" || !is_android_package_name(package_name) {
        return false;
    }
    let denied_prefixes = [
        "android.",
        "com.android.",
        "com.google.android.",
        "com.mi.",
        "com.miui.",
        "com.milink.",
        "com.mipay.",
        "com.xiaomi.",
        "miui.",
    ];
    !denied_prefixes
        .iter()
        .any(|prefix| package_name.starts_with(prefix))
}

pub fn is_valid_process_name(package_name: &str, process_name: &str) -> bool {
    let process_name = process_name.trim();
    if process_name == package_name {
        return true;
    }
    process_name
        .strip_prefix(package_name)
        .and_then(|suffix| suffix.strip_prefix(':'))
        .is_some_and(is_process_suffix)
}

fn is_android_package_name(value: &str) -> bool {
    let mut parts = value.split('.');
    let Some(first) = parts.next() else {
        return false;
    };
    if !is_package_head(first) {
        return false;
    }
    let mut has_suffix = false;
    for part in parts {
        has_suffix = true;
        if part.is_empty() || !part.bytes().all(is_package_char) {
            return false;
        }
    }
    has_suffix
}

fn is_package_head(value: &str) -> bool {
    let mut bytes = value.bytes();
    matches!(bytes.next(), Some(b'a'..=b'z' | b'A'..=b'Z')) && bytes.all(is_package_char)
}

fn is_package_char(value: u8) -> bool {
    matches!(value, b'a'..=b'z' | b'A'..=b'Z' | b'0'..=b'9' | b'_')
}

fn is_process_suffix(value: &str) -> bool {
    !value.is_empty()
        && value
            .bytes()
            .all(|byte| is_package_char(byte) || matches!(byte, b'.' | b'-'))
}

#[cfg(test)]
mod tests {
    use super::{is_managed_package, is_valid_process_name, DeviceProfile};

    #[test]
    fn rejects_system_and_xiaomi_family_packages() {
        assert!(!is_managed_package("android"));
        assert!(!is_managed_package("com.android.settings"));
        assert!(!is_managed_package("com.miui.securitycenter"));
        assert!(!is_managed_package("com.xiaomi.smarthome"));
        assert!(!is_managed_package("com.mipay.wallet"));
        assert!(is_managed_package("com.example.app"));
    }

    #[test]
    fn validates_process_names_for_package() {
        assert!(is_valid_process_name("com.example.app", "com.example.app"));
        assert!(is_valid_process_name(
            "com.example.app",
            "com.example.app:push"
        ));
        assert!(!is_valid_process_name(
            "com.example.app",
            "com.other.app:push"
        ));
    }

    #[test]
    fn parses_device_profiles() {
        assert_eq!(DeviceProfile::parse("foldable"), Some(DeviceProfile::Foldable));
        assert_eq!(DeviceProfile::parse("tablet"), Some(DeviceProfile::Tablet));
        assert_eq!(DeviceProfile::parse("phone"), Some(DeviceProfile::Phone));
        assert_eq!(DeviceProfile::parse("unknown"), None);
        assert_eq!(DeviceProfile::Foldable.code(), 3);
    }
}
