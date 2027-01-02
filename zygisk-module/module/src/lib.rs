use android_logger::Config;
use jni::JNIEnv;
use log::{debug, error, info, LevelFilter};
use std::io::{Read, Write};
use std::os::unix::net::UnixStream;
use zygisk_api::{
    api::{v4::ZygiskOption, ZygiskApi, V4},
    raw::ZygiskRaw,
    register_companion, register_module, ZygiskModule,
};

mod config;
use config::XMSF_PACKAGE_NAME;
mod hook;
mod server;

#[derive(Default)]
struct MiPushZygiskModule;

impl ZygiskModule for MiPushZygiskModule {
    type Api = V4;

    fn pre_app_specialize<'a>(
        &self,
        mut api: ZygiskApi<'a, V4>,
        mut env: JNIEnv<'a>,
        args: &'a mut <V4 as ZygiskRaw<'_>>::AppSpecializeArgs,
    ) {
        android_logger::init_once(
            Config::default()
                .with_max_level(LevelFilter::Debug)
                .with_tag("MiPushZygisk"),
        );

        let process_name = jstring_to_string(&mut env, args.nice_name);
        let app_data_dir = jstring_to_string(&mut env, args.app_data_dir);
        if process_name.is_empty() || app_data_dir.is_empty() {
            api.set_option(ZygiskOption::DlCloseModuleLibrary);
            return;
        }

        let package_name = parse_package_name(&app_data_dir);
        debug!("pre_app_specialize pkg={package_name} process={process_name}");

        pre_specialize(api, env, package_name, &process_name);
    }

    fn pre_server_specialize<'a>(
        &self,
        mut api: ZygiskApi<'a, V4>,
        _env: JNIEnv<'a>,
        _args: &'a mut <V4 as ZygiskRaw<'_>>::ServerSpecializeArgs,
    ) {
        api.set_option(ZygiskOption::DlCloseModuleLibrary);
    }
}

fn jstring_to_string(env: &mut JNIEnv<'_>, jstr: &jni::objects::JString<'_>) -> String {
    env.get_string(jstr).map(Into::into).unwrap_or_default()
}

fn parse_package_name(app_data_dir: &str) -> &str {
    app_data_dir
        .rsplit('/')
        .find(|part| !part.is_empty())
        .unwrap_or("")
}

fn pre_specialize(
    mut api: ZygiskApi<'_, V4>,
    mut env: JNIEnv<'_>,
    package_name: &str,
    process_name: &str,
) {
    // The framework itself only gets the mipush.zygisk.enabled marker (handled by
    // get_properties_for_package); never apply a phone/tablet identity to it.
    let profile_code = if package_name == XMSF_PACKAGE_NAME {
        config::DeviceProfile::DEFAULT.code()
    } else {
        query_profile(&mut api, package_name, process_name)
    };

    if profile_code != 0 {
        info!(
            "spoof Xiaomi props for pkg={package_name} process={process_name} profile={}",
            config::profile_name(profile_code)
        );

        let props = config::get_properties_for_package(package_name, profile_code);

        if !props.build_properties.is_empty() || !props.build_version_properties.is_empty() {
            hook::hook_build(
                &mut env,
                props.build_properties,
                props.build_version_properties,
            );
        }

        if !props.system_properties.is_empty() {
            hook::hook_system_properties(&mut api, env, props.system_properties);
        }
    } else {
        api.set_option(ZygiskOption::DlCloseModuleLibrary);
    }
}

/// Returns the device profile selected in device.conf for this hooked package:
/// 0 = do not hook, 1 = phone, 2 = tablet, 3 = foldable.
fn query_profile(api: &mut ZygiskApi<'_, V4>, package_name: &str, process_name: &str) -> u8 {
    let result = api.with_companion(|stream| send_query(stream, package_name, process_name));
    match result {
        Ok(profile) => profile,
        Err(err) => {
            error!("companion unavailable: {err:?}");
            0
        }
    }
}

fn send_query(stream: &mut UnixStream, package_name: &str, process_name: &str) -> u8 {
    let payload = format!("{package_name}\n{process_name}\n");
    if let Err(err) = stream.write_all(payload.as_bytes()) {
        error!("send companion query failed: {err}");
        return 0;
    }

    let mut response = [0u8; 1];
    match stream.read_exact(&mut response) {
        Ok(_) => response[0],
        Err(err) => {
            error!("read companion response failed: {err}");
            0
        }
    }
}

register_module!(MiPushZygiskModule);
register_companion!(server::companion_handler);
