use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::Path;

fn safe_jstring(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

/// Returns the RUSK Rust engine version. All entry points trap panics via `catch_unwind`
/// so an unwinding panic can never cross the JNI boundary.
#[no_mangle]
pub extern "system" fn Java_com_example_core_RustCoreBridge_nativeVersion<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        format!("rusk-core/{}", env!("CARGO_PKG_VERSION"))
    }));
    match result {
        Ok(ver) => safe_jstring(&mut env, &ver),
        Err(_) => safe_jstring(&mut env, ""),
    }
}

/// Computes SHA-256 of a local file in Rust using a bounded 64 KiB streaming buffer.
#[no_mangle]
pub extern "system" fn Java_com_example_core_RustCoreBridge_nativeFileSha256<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    path: JString<'a>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let path_str: String = env.get_string(&path).map_err(|e| e.to_string())?.into();
        rusk_storage::file_sha256(Path::new(&path_str)).map_err(|e| e.to_string())
    }));
    match result {
        Ok(Ok(hex)) => safe_jstring(&mut env, &hex),
        _ => std::ptr::null_mut(),
    }
}

/// Lists a local directory in paginated JSON without crossing JNI once per entry.
#[no_mangle]
pub extern "system" fn Java_com_example_core_RustCoreBridge_nativeListDirectory<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    path: JString<'a>,
    show_hidden: bool,
    offset: i32,
    limit: i32,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let path_str: String = env.get_string(&path).map_err(|e| e.to_string())?.into();
        let entries = rusk_storage::list_directory(
            Path::new(&path_str),
            show_hidden,
            offset.max(0) as usize,
            limit.clamp(1, 5000) as usize,
        )
        .map_err(|e| e.to_string())?;
        serde_json::to_string(&entries).map_err(|e| e.to_string())
    }));
    match result {
        Ok(Ok(json)) => safe_jstring(&mut env, &json),
        _ => std::ptr::null_mut(),
    }
}

/// Computes a fast partial fingerprint (size + head/tail 64 KiB) for duplicate filtering.
#[no_mangle]
pub extern "system" fn Java_com_example_core_RustCoreBridge_nativePartialFingerprint<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    path: JString<'a>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let path_str: String = env.get_string(&path).map_err(|e| e.to_string())?.into();
        rusk_storage::partial_fingerprint(Path::new(&path_str)).map_err(|e| e.to_string())
    }));
    match result {
        Ok(Ok(hex)) => safe_jstring(&mut env, &hex),
        _ => std::ptr::null_mut(),
    }
}
