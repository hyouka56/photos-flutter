use image::ImageFormat;
use jni::objects::{JByteArray, JObject};
use jni::sys::{jbyteArray, jint};
use jni::JNIEnv;
use std::io::Cursor;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr;

#[no_mangle]
pub extern "system" fn Java_com_hyouka_photos_NativeImageProcessor_nativeCreateThumbnail(
    mut env: JNIEnv<'_>, _receiver: JObject<'_>, encoded: JByteArray<'_>, max_dimension: jint,
) -> jbyteArray {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let bytes = env.convert_byte_array(&encoded).ok()?;
        let decoded = image::load_from_memory(&bytes).ok()?;
        let edge = max_dimension.clamp(128, 4096) as u32;
        let thumbnail = decoded.thumbnail(edge, edge);
        let mut output = Cursor::new(Vec::new());
        thumbnail.write_to(&mut output, ImageFormat::Png).ok()?;
        Some(output.into_inner())
    }));
    match result {
        Ok(Some(bytes)) => env.byte_array_from_slice(&bytes).map(|a| a.into_raw()).unwrap_or(ptr::null_mut()),
        _ => ptr::null_mut(),
    }
}
