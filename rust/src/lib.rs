//! Dragon Files native engine: fast copy, archive extract/list, progress counters.
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jlong, jstring, JNI_TRUE, JNI_FALSE};
use jni::JNIEnv;
use std::fs::{self, File};
use std::io::{self, BufReader, BufWriter, Read, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};

static DONE_BYTES: AtomicU64 = AtomicU64::new(0);
static TOTAL_BYTES: AtomicU64 = AtomicU64::new(0);
static CANCEL: AtomicBool = AtomicBool::new(false);

fn to_string(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|s| s.into()).unwrap_or_default()
}

fn new_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

/// Counts bytes as they pass through, so the UI can show live speed.
struct Counting<R: Read>(R);
impl<R: Read> Read for Counting<R> {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        if CANCEL.load(Ordering::Relaxed) {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        let n = self.0.read(buf)?;
        DONE_BYTES.fetch_add(n as u64, Ordering::Relaxed);
        Ok(n)
    }
}

fn copy_one(src: &Path, dst: &Path) -> io::Result<()> {
    if let Some(p) = dst.parent() { fs::create_dir_all(p)?; }
    let input = BufReader::with_capacity(1 << 20, File::open(src)?);
    let output = BufWriter::with_capacity(1 << 20, File::create(dst)?);
    let mut reader = Counting(input);
    let mut writer = output;
    io::copy(&mut reader, &mut writer)?;
    writer.flush()
}

fn dir_size(p: &Path) -> u64 {
    walkdir::WalkDir::new(p).into_iter().filter_map(|e| e.ok())
        .filter(|e| e.file_type().is_file())
        .map(|e| e.metadata().map(|m| m.len()).unwrap_or(0)).sum()
}

/// Copy files and folders; progress readable via dragon_progress().
fn copy_paths(sources: &[PathBuf], dest_dir: &Path) -> io::Result<()> {
    let total: u64 = sources.iter().map(|s| if s.is_dir() { dir_size(s) } else { s.metadata().map(|m| m.len()).unwrap_or(0) }).sum();
    TOTAL_BYTES.store(total, Ordering::Relaxed);
    DONE_BYTES.store(0, Ordering::Relaxed);
    CANCEL.store(false, Ordering::Relaxed);
    for src in sources {
        let name = src.file_name().unwrap_or_default();
        let target = dest_dir.join(name);
        if src.is_dir() {
            for e in walkdir::WalkDir::new(src).into_iter().filter_map(|e| e.ok()) {
                let rel = e.path().strip_prefix(src).unwrap_or(e.path());
                let out = target.join(rel);
                if e.file_type().is_dir() { fs::create_dir_all(&out)?; }
                else { copy_one(e.path(), &out)?; }
            }
        } else {
            copy_one(src, &target)?;
        }
    }
    Ok(())
}

/// Extract zip, tar(.gz), 7z, or rar into dest. Returns entry count or error.
fn extract(archive: &Path, dest: &Path) -> Result<usize, String> {
    let name = archive.to_string_lossy().to_lowercase();
    let size = archive.metadata().map(|m| m.len()).unwrap_or(0);
    TOTAL_BYTES.store(size, Ordering::Relaxed);
    DONE_BYTES.store(0, Ordering::Relaxed);
    CANCEL.store(false, Ordering::Relaxed);
    fs::create_dir_all(dest).map_err(|e| e.to_string())?;
    if name.ends_with(".zip") {
        let f = BufReader::with_capacity(1 << 20, File::open(archive).map_err(|e| e.to_string())?);
        let mut z = zip::ZipArchive::new(f).map_err(|e| e.to_string())?;
        let n = z.len();
        for i in 0..n {
            let mut entry = z.by_index(i).map_err(|e| e.to_string())?;
            let out = match entry.enclosed_name() { Some(p) => dest.join(p), None => continue };
            if entry.is_dir() { fs::create_dir_all(&out).map_err(|e| e.to_string())?; continue; }
            if let Some(p) = out.parent() { fs::create_dir_all(p).map_err(|e| e.to_string())?; }
            let mut w = BufWriter::new(File::create(&out).map_err(|e| e.to_string())?);
            let copied = io::copy(&mut entry, &mut w).map_err(|e| e.to_string())?;
            DONE_BYTES.fetch_add(copied, Ordering::Relaxed);
        }
        Ok(n)
    } else if name.ends_with(".7z") {
        sevenz_rust::decompress_file(archive, dest).map_err(|e| e.to_string())?;
        DONE_BYTES.store(size, Ordering::Relaxed);
        Ok(walkdir::WalkDir::new(dest).into_iter().count())
    } else if name.ends_with(".tar") || name.ends_with(".tar.gz") || name.ends_with(".tgz") {
        let f = Counting(BufReader::with_capacity(1 << 20, File::open(archive).map_err(|e| e.to_string())?));
        let reader: Box<dyn Read> = if name.ends_with(".tar") { Box::new(f) } else { Box::new(flate2::read::GzDecoder::new(f)) };
        let mut t = tar::Archive::new(reader);
        t.unpack(dest).map_err(|e| e.to_string())?;
        Ok(1)
    } else if name.ends_with(".rar") {
        let mut arch = unrar::Archive::new(archive).open_for_processing().map_err(|e| e.to_string())?;
        let mut count = 0usize;
        while let Some(header) = arch.read_header().map_err(|e| e.to_string())? {
            arch = if header.entry().is_file() {
                count += 1;
                header.extract_with_base(dest).map_err(|e| e.to_string())?
            } else {
                header.skip().map_err(|e| e.to_string())?
            };
        }
        DONE_BYTES.store(size, Ordering::Relaxed);
        Ok(count)
    } else {
        Err("Unsupported archive type".into())
    }
}

#[no_mangle]
pub extern "system" fn Java_com_dragon_files_NativeEngine_copyPaths(
    mut env: JNIEnv, _c: JClass, sources: JString, dest: JString,
) -> jboolean {
    let src_str = to_string(&mut env, &sources);
    let paths: Vec<PathBuf> = src_str.split('\n').filter(|s| !s.is_empty()).map(PathBuf::from).collect();
    let d = PathBuf::from(to_string(&mut env, &dest));
    match copy_paths(&paths, &d) { Ok(_) => JNI_TRUE, Err(_) => JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_dragon_files_NativeEngine_extractArchive(
    mut env: JNIEnv, _c: JClass, archive: JString, dest: JString,
) -> jstring {
    let a = PathBuf::from(to_string(&mut env, &archive));
    let d = PathBuf::from(to_string(&mut env, &dest));
    let msg = match extract(&a, &d) {
        Ok(n) => format!("OK:{}", n),
        Err(e) => format!("ERR:{}", e),
    };
    new_jstring(&mut env, &msg)
}

#[no_mangle]
pub extern "system" fn Java_com_dragon_files_NativeEngine_progress(
    _env: JNIEnv, _c: JClass,
) -> jlong {
    DONE_BYTES.load(Ordering::Relaxed) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_dragon_files_NativeEngine_total(
    _env: JNIEnv, _c: JClass,
) -> jlong {
    TOTAL_BYTES.load(Ordering::Relaxed) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_dragon_files_NativeEngine_cancel(
    _env: JNIEnv, _c: JClass,
) {
    CANCEL.store(true, Ordering::Relaxed);
}
